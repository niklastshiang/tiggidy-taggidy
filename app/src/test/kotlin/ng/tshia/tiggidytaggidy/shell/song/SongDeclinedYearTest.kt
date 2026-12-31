package ng.tshia.tiggidytaggidy.shell.song

import android.app.Application
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.ControllerScopeRule
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Edition
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.DeclinedNo
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LrcFile
import ng.tshia.tiggidytaggidy.library.LrcPlacement
import ng.tshia.tiggidytaggidy.library.MediaFiles
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.shell.BarNumbers
import ng.tshia.tiggidytaggidy.shell.BarView
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.Standing
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.barNumbers
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.owner.Accepted
import ng.tshia.tiggidytaggidy.shell.owner.WayBack
import ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches
import ng.tshia.tiggidytaggidy.shell.shownOn
import ng.tshia.tiggidytaggidy.shell.standingOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * A no for an item that is MET (a year the file has, which MusicBrainz knows otherwise: a
 * *differs*) has a way back as well (SPEC-standings 8, Release 8 finding P1). The phone had it: the
 * year suggestion "2012 → 2009" declined with "Decline all" in the mode "Ask first", the note
 * pointed to "Declined by you", and the song view had no such card. Everything here is the real
 * thing: the index row, the identity that MusicBrainz gave, the real controller path of the
 * buttons, the real card of the suggestions, the real noes and queue.
 */
@RunWith(RobolectricTestRunner::class)
class SongDeclinedYearTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()
    @get:Rule(order = 1) val controllers = ControllerScopeRule()

    private val app: Application = RuntimeEnvironment.getApplication()

    /** A song of 2012; MusicBrainz knows its album and track number as the file has them. */
    private val row =
        TestRows.complete(1)
            .copy(album = "Album", year = 2012u.toUShort(), trackNumber = 7u, genre = null)

    private val entry = Song(row.uri, "Music/", row.displayName, "audio/flac", 180_000L, 1L)

    private fun files(stamp: FileStamp) =
        object : MediaFiles {
            override fun stamp(uri: Uri): FileStamp? = stamp

            override fun canSee() = true

            override fun openRead(uri: Uri): ParcelFileDescriptor {
                val file = File(app.cacheDir, "year.flac").apply { writeBytes(byteArrayOf(1)) }
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }

            override fun requestWriteAccess(uris: List<Uri>) = Unit

            override fun hasWriteGrant(uris: List<Uri>): Set<Uri> = uris.toSet()

            override fun openWrite(uri: Uri): ParcelFileDescriptor? = null

            override fun findLrc(placement: LrcPlacement): LrcFile? = null

            override fun createLrc(placement: LrcPlacement, text: String): Uri? = null

            override fun updateLrc(uri: Uri, text: String) = Unit

            override fun readLrc(uri: Uri): String? = null
        }

    private fun controller() =
        songController(
            app,
            row.uri,
            controllers.scope,
            Dispatchers.Unconfined,
            files(row.stamp),
            pluggedIn = { true },
        )

    /** The views are built on the controller's own scope: wait until [what] holds. */
    private fun eventually(what: () -> Boolean) {
        val end = System.nanoTime() + 20_000_000_000L
        while (!what() && System.nanoTime() < end) Thread.sleep(20)
        assertTrue("it did not come to pass", what())
    }

    /**
     * "Suggest it after all" on [line]; the view publishes its state a moment before it holds the
     * file's stamp, and a tap before that is none, so the tap is repeated until it took effect.
     */
    private fun tapBack(controller: SongController, line: DeclinedItem) {
        eventually {
            if (controller.wayBackNote.value == null) controller.suggestAfterAll(line, 1080)
            controller.wayBackNote.value != null
        }
    }

    /** The tap runs on the controller's own scope: wait for its end (the card stops working). */
    private fun waitForTheTap(controller: SongController) {
        val end = System.nanoTime() + 20_000_000_000L
        while (controller.suggestions.value?.working == true && System.nanoTime() < end) {
            Thread.sleep(20)
        }
        assertTrue("the tap did not end", controller.suggestions.value?.working != true)
    }

    private fun fill(
        release: Release = Release("x", "g", "Album", 2009u, 7u),
        edition: Edition = Edition(2009u, 7u, false),
    ) {
        val db = QueueDatabase.shared(app)
        SongIndex(db).put(row)
        SongQueue(db).enqueue("external_primary", listOf(entry), 1L)
        // What MusicBrainz said when the song was looked up (by default: the same album and track,
        // and the year 2009).
        IdentityMemory(db)
            .remember(
                row.uri,
                row.stamp,
                Recalled.Found(
                    Identity(
                        "r",
                        "Title 1",
                        "Artist 1",
                        release,
                        Via.TEXT,
                        emptyList(),
                        editions = listOf(edition),
                    ),
                ),
            )
    }

    @Test
    fun aDeclinedYearOfASongThatHasOneHasACardAndAWayBack() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        fill()
        val db = QueueDatabase.shared(app)
        val controller = controller()
        controller.show(1080)
        val card = controller.suggestions.value!!
        assertEquals(listOf(SuggestionItem.YEAR), card.lines.map { it.item })
        assertEquals("2009", card.lines.single().key)
        assertTrue(controller.state.value!!.declined.isEmpty())

        // The tap of the button: "Decline all", through the real desk.
        controller.declineAll(1080)
        waitForTheTap(controller)
        assertTrue(
            "" + controller.suggestions.value,
            controller.suggestions.value!!.note is Accepted.AllDeclined,
        )
        assertEquals(listOf(SuggestionItem.YEAR), Declined(db).of(row.uri).map { it.item })

        // The song still meets the bar and the no is for a year that is there: the card lists it.
        eventually { controller.state.value!!.declined.isNotEmpty() }
        val state = controller.state.value!!
        assertEquals(listOf(SuggestionItem.YEAR), state.declined.map { it.item })
        assertEquals("2009", state.declined.single().value)
        assertEquals(MarkState.MET, state.marks.single { it.item == BarItem.YEAR }.state)
        assertTrue("the year is no gap", state.gaps.none { it == BarItem.YEAR })

        // The tap on "Suggest it after all": that no is gone, the song is queued, and the year is
        // suggested again at once, as the note says ...
        tapBack(controller, state.declined.single())
        assertEquals(
            WayBack.Done(SuggestionItem.YEAR, suggestionBack = true),
            controller.wayBackNote.value,
        )
        assertEquals(emptyList<Any>(), Declined(db).of(row.uri))
        assertTrue(entry.uri in SongQueue(db).queuedUris())
        // ... and the view shows it.
        controller.show(1080)
        eventually { controller.suggestions.value?.lines?.isNotEmpty() == true }
        assertEquals(
            listOf(SuggestionItem.YEAR),
            controller.suggestions.value!!.lines.map { it.item },
        )
        assertTrue(controller.state.value!!.declined.isEmpty())
    }

    @Test
    fun declineAllOfSeveralItemsGivesSeveralLinesAndTheWayBackTakesOnlyItsOwn() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        fill(Release("x", "g", "Album", 2009u, 3u), Edition(2009u, 3u, false))
        val db = QueueDatabase.shared(app)
        val controller = controller()
        controller.show(1080)
        eventually { controller.suggestions.value?.lines?.size == 2 }
        controller.declineAll(1080)
        waitForTheTap(controller)
        eventually { controller.state.value!!.declined.size == 2 }
        val lines = controller.state.value!!.declined
        assertEquals(listOf(SuggestionItem.YEAR, SuggestionItem.TRACK), lines.map { it.item })
        assertEquals(listOf("2009", "3"), lines.map { it.value })

        tapBack(controller, lines[0])
        assertEquals(listOf(SuggestionItem.TRACK), Declined(db).of(row.uri).map { it.item })
        eventually { controller.state.value!!.declined.size == 1 }
        assertEquals(
            listOf(SuggestionItem.TRACK),
            controller.state.value!!.declined.map { it.item },
        )
    }

    @Test
    fun twoNoesOfOneItemAreTwoLinesAndTheWayBackTakesOneOfThem() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        fill()
        val db = QueueDatabase.shared(app)
        // The owner declined 2010 once and 2009 another time, while the file said 2012.
        Declined(db).decline(row.uri, SuggestionItem.YEAR, "2010", "2012")
        Declined(db).decline(row.uri, SuggestionItem.YEAR, "2009", "2012")
        val controller = controller()
        controller.show(1080)
        eventually { controller.state.value?.declined?.size == 2 }
        val lines = controller.state.value!!.declined
        assertEquals(listOf("2009", "2010"), lines.map { it.value })

        tapBack(controller, lines[0])
        assertEquals(WayBack.Done(SuggestionItem.YEAR), controller.wayBackNote.value)
        assertEquals(listOf("2010"), Declined(db).of(row.uri).map { it.value })
        eventually { controller.state.value!!.declined.map { it.value } == listOf("2010") }
    }

    @Test
    fun aNoOnAnItemTheFileMeetsChangesNeitherTheStripNorTheRowNorTheNumbers() {
        val db = QueueDatabase.shared(app)
        SongIndex(db).put(row)
        val bar = listOf(BarItem.ALBUM, BarItem.YEAR, BarItem.TRACK_NUMBER)
        val view = BarView(bar.map { Mark(it, MarkState.MET) }, true)
        val without = standingOf(row, view, emptyList(), emptyList(), CoverSwitches(true, true))
        val no = DeclinedNo(row.uri, SuggestionItem.YEAR, "2012", "2009")
        val with = standingOf(row, view, emptyList(), listOf(no), CoverSwitches(true, true))
        assertEquals(without, with)
        assertTrue(with.items.all { it.standing == Standing.MET })
        assertEquals(0, with.items.count { it.standing == Standing.DECLINED })
        assertFalse(with.settledByNo)
        assertEquals(view, with.shownOn(view))
        assertEquals(BarNumbers(1, 1, 0, 0, 0), barNumbers(listOf(with)))
    }
}
