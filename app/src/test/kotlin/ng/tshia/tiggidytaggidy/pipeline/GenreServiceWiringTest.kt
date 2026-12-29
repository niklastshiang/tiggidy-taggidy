package ng.tshia.tiggidytaggidy.pipeline

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.PowerManager
import java.io.File
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.JournalKind
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.RunJournal
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** The service's genre work with the real wiring (pipeline-24): which songs, when it starts. */
@RunWith(RobolectricTestRunner::class)
class GenreServiceWiringTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase.shared(context)
    private val row = TestRows.bare(1)
    private val song = Song(row.uri, "Download/", "file1.mp3", "audio/mpeg", 215_000, 1)

    // sendStickyBroadcast is deprecated, and warnings are errors; Robolectric still supports it.
    private fun plug(plugged: Boolean) {
        val status =
            Intent(Intent.ACTION_BATTERY_CHANGED)
                .putExtra(BatteryManager.EXTRA_PLUGGED, if (plugged) 1 else 0)
        Context::class
            .java
            .getMethod("sendStickyBroadcast", Intent::class.java)
            .invoke(context, status)
    }

    private fun maest(present: Boolean) {
        val file = File(File(context.filesDir, "models").apply { mkdirs() }, MAEST)
        if (present) file.writeBytes(byteArrayOf(1)) else file.delete()
    }

    @Before
    fun setUp() {
        shadowOf(context.getSystemService(PowerManager::class.java))
            .setIgnoringBatteryOptimizations(context.packageName, true)
        SongQueue(db).enqueue("external_primary", listOf(song), 1L)
        SongIndex(db).put(row)
        IdentityMemory(db).remember(row.uri, row.stamp, Recalled.NotFound(1u, 20_000))
        plug(true)
        maest(true)
        // Lyrics are off: the service has nothing to align and no lyrics' models.
        settingsStore(context).setOnBar(BarItem.SYNCED_LYRICS, false)
    }

    // The shared database outlives a test: the song leaves it with the test.
    @After
    fun forgetTheSong() {
        GenreMoodMemory(db).forget(row.uri)
        PipelineMemory(db).forget(row.uri)
        IdentityMemory(db).forget(row.uri)
        SongIndex(db).delete(row.uri)
        SongQueue(db).remove(song)
    }

    private fun step() = alignmentStep(context, PipelineMemory(db))

    @Test
    fun theServiceStartsForASongToHearAloneWithoutLyricsOrTheirModels() {
        assertTrue(step().run())
        assertNotNull(shadowOf(context).nextStartedService)
    }

    @Test
    fun aSongThatAlsoWaitsForItsTimingIsHeardWhileTheLyricsModelsAreMissing() {
        // As after the update to release 10, until the new model's file has arrived.
        settingsStore(context).setOnBar(BarItem.SYNCED_LYRICS, true)
        PipelineMemory(db).remember(row.uri, row.stamp, Memory.Waiting("la la"))
        assertTrue(step().run())
        assertNotNull(shadowOf(context).nextStartedService)
        // Without the genre's model there is nothing the service could do.
        maest(false)
        assertFalse(step().run())
    }

    @Test
    fun theServicesWorkLeftIsASongToHearWhateverThePlugAndPostsNoNotice() {
        // pipeline-30: the same count the step after a run uses, without its battery notice.
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(context.getSystemService(PowerManager::class.java))
            .setIgnoringBatteryOptimizations(context.packageName, false)
        assertTrue(serviceWorkLeft(context, PipelineMemory(db)))
        plug(false)
        assertTrue(serviceWorkLeft(context, PipelineMemory(db)))
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        assertEquals(0, shadowOf(manager).allNotifications.size)
        maest(false)
        assertFalse(serviceWorkLeft(context, PipelineMemory(db)))
    }

    @Test
    fun aRefusedStartOfTheServiceLeavesARowInTheJournalWithTheCountsOfTheSongsLeft() {
        val step =
            alignmentStep(context, PipelineMemory(db)) { _, _ ->
                throw IllegalStateException("ForegroundServiceStartNotAllowedException")
            }
        assertFalse(step.run(manual = true))
        val row = RunJournal(db).last(1).single()
        assertEquals(JournalKind.SERVICE, row.kind)
        assertEquals(AlignmentService.REFUSED, row.outcome)
        assertTrue(row.manual)
        assertNull(row.stop)
        assertEquals(1, row.left.genreMood)
        assertTrue(row.ended >= row.started && row.started > 0)
    }

    @Test
    fun theHearingNamesTheSongsRowAndTheFilesStamp() {
        val pending = genreHearing(context, db).pending(includeBacklog = true)
        assertEquals(listOf(SongToHear(song, row.stamp, row.origin)), pending)
    }

    @Test
    fun theHeadIsCheckedAgainAgainstTheRowAndTheMemory() {
        val hearing = genreHearing(context, db)
        val next = hearing.pending(true).single()
        assertTrue(hearing.stillToHear(next))
        // Heard meanwhile: its genre is found, so the song is no longer to be heard.
        GenreMoodMemory(db)
            .remember(
                row.uri,
                row.stamp,
                genre = Field.found(listOf("Hardstyle"), GenreSource.HEARD),
            )
        assertFalse(hearing.stillToHear(next))
    }

    @Test
    fun aSongWhoseFileChangedOrWhoseRowIsGoneIsNoLongerToBeHeard() {
        val hearing = genreHearing(context, db)
        val next = hearing.pending(true).single()
        assertFalse(hearing.stillToHear(next.copy(stamp = FileStamp(1, 2, 3))))
        SongIndex(db).delete(row.uri)
        assertFalse(hearing.stillToHear(next))
    }

    @Test
    fun nothingStartsUnpluggedAManualRunToo() {
        plug(false)
        assertFalse(step().run())
        assertFalse(step().run(manual = true))
        assertNull(shadowOf(context).nextStartedService)
    }

    @Test
    fun nothingStartsWithoutTheMaestFileAndNothingIsHeard() {
        maest(false)
        assertFalse(step().run())
        assertEquals(emptyList<SongToHear>(), genreHearing(context, db).pending(true))
    }

    @Test
    fun nothingStartsWhenNoSongIsToBeHeard() {
        GenreMoodMemory(db)
            .remember(
                row.uri,
                row.stamp,
                genre = Field.found(listOf("Hardstyle"), GenreSource.HEARD),
            )
        assertFalse(step().run())
        assertEquals(FieldState.Found, GenreMoodMemory(db).recall(row.uri, row.stamp).genre.state)
    }

    @Test
    fun withoutTheBatterySettingTheNoticeCountsTheSongToHear() {
        shadowOf(context.getSystemService(PowerManager::class.java))
            .setIgnoringBatteryOptimizations(context.packageName, false)
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(step().run())
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        val notice = shadowOf(manager).allNotifications.single()
        assertEquals(
            "Battery setting needed to work on 1 song",
            notice.extras.getCharSequence("android.title").toString(),
        )
    }

    @Test
    fun aSongThatWaitsForBothIsCountedOnce() {
        shadowOf(context.getSystemService(PowerManager::class.java))
            .setIgnoringBatteryOptimizations(context.packageName, false)
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        settingsStore(context).setOnBar(BarItem.SYNCED_LYRICS, true)
        PipelineMemory(db)
            .remember(row.uri, row.stamp, ng.tshia.tiggidytaggidy.core.Memory.Waiting("text"))
        step().run()
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        val notice = shadowOf(manager).allNotifications.single()
        assertEquals(
            "Battery setting needed to time 1 song",
            notice.extras.getCharSequence("android.title").toString(),
        )
    }

    private companion object {
        const val MAEST = "discogs-maest-30s-pw-73e-ts-quantized.onnx"
    }
}
