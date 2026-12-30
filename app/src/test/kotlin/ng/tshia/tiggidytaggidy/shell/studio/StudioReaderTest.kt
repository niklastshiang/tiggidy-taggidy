package ng.tshia.tiggidytaggidy.shell.studio

import android.net.Uri
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.pipeline.AligningKind
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
import ng.tshia.tiggidytaggidy.pipeline.EndedSong
import ng.tshia.tiggidytaggidy.pipeline.Outcome
import ng.tshia.tiggidytaggidy.pipeline.SongInHand
import ng.tshia.tiggidytaggidy.pipeline.StepState
import ng.tshia.tiggidytaggidy.pipeline.WorkStep
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.log.LogStep
import ng.tshia.tiggidytaggidy.shell.parts.CardBody
import ng.tshia.tiggidytaggidy.shell.status.StatusCardState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the view behind the status card reads (SPEC-studio-view 3 to 6), from fake sources. */
@RunWith(RobolectricTestRunner::class)
class StudioReaderTest {
    private var hand: SongInHand? = null
    private var ended = listOf<EndedSong>()
    private var service: AligningNow? = null
    private val rows = (1..9).associate { TestRows.uri(it) to TestRows.complete(it) }.toMutableMap()
    private var queue = listOf<Song>()
    private var queued = 0
    private var toTime = listOf<Song>()
    private var timesRead = 0
    private var changes = listOf<LogStep>()
    private var suggested = setOf<Uri>()
    private var network: StatusCardState.WaitingForNetwork? = null

    private val reader =
        StudioReader(
            StudioSources(
                atWork = { hand },
                ended = { ended },
                service = { service },
                row = { rows[it] },
                queue = { limit -> queue.take(limit) },
                queued = { queued },
                toTime = {
                    timesRead++
                    toTime.asSequence()
                },
                changes = { limit -> changes.take(limit) },
                newestChange = { uri -> changes.firstOrNull { it.uri == uri } },
                suggested = { it.uri in suggested },
                network = { network },
            ),
        )

    private fun song(id: Int) = Song(TestRows.uri(id), "Music/", "file$id.mp3", "", 1, 1)

    private fun named(id: Int) =
        StudioSong(TestRows.uri(id), "Title $id", "Artist $id", "thumb$id.webp")

    private fun change(id: Int, at: Long, body: CardBody = CardBody.NothingVisible) =
        LogStep(at, TestRows.uri(id), at, body)

    private fun List<StudioEnded>.uris(): List<Uri> = map { it.song.uri }

    @Test
    fun nothingInHandIsAnEmptyWork() {
        assertEquals(StudioWork(), reader.work())
    }

    @Test
    fun theJobsSongHasItsStepsAndTheNextTwoWithoutItself() {
        val steps = mapOf(WorkStep.LYRICS to StepState.RUNNING)
        hand = SongInHand(song(1), 0, steps)
        queue = (1..5).map(::song)
        queued = 5
        assertEquals(
            StudioWork(SongNow(named(1), steps), listOf(named(2), named(3)), more = 2),
            reader.work(),
        )
    }

    @Test
    fun theLastSongOfARunHasNoneBehindIt() {
        hand = SongInHand(song(1), 0)
        // The run took it out of the queue already.
        assertEquals(StudioWork(SongNow(named(1))), reader.work())
    }

    @Test
    fun aSongTheIndexDoesNotKnowIsNamedByItsFile() {
        rows.clear()
        hand = SongInHand(song(1), 0)
        assertEquals(StudioSong(TestRows.uri(1), "file1.mp3"), reader.work().current?.song)
    }

    @Test
    fun aSongWithoutATitleIsNamedByItsFileAndHasNoEmptyArtist() {
        rows[TestRows.uri(1)] = TestRows.complete(1).copy(title = " ", artist = "")
        hand = SongInHand(song(1), 0)
        assertEquals(
            StudioSong(TestRows.uri(1), "file1.flac", null, "thumb1.webp"),
            reader.work().current?.song,
        )
    }

    @Test
    fun theJobsSongComesBeforeTheServices() {
        service = AligningNow("Service", 1, 4, 0, 0, TestRows.uri(2).toString())
        hand = SongInHand(song(1), 0)
        assertEquals(named(1), reader.work().current?.song)
    }

    @Test
    fun theServiceHasTheSongsStillToTimeBehindItReadOnceForEachSong() {
        service = AligningNow("Service", 1, 5, 0, 0, TestRows.uri(2).toString())
        toTime = listOf(2, 3, 4, 5, 6).map(::song)
        val first = reader.work()
        assertEquals("Service", first.current?.song?.title)
        assertEquals("Artist 2", first.current?.song?.artist)
        assertEquals(emptyMap<WorkStep, StepState>(), first.current?.steps)
        assertEquals(listOf(named(3), named(4)), first.next)
        assertEquals(2, first.more)
        reader.work()
        assertEquals("the list holds every text", 1, timesRead)
        service = AligningNow("Service", 2, 5, 0, 0, TestRows.uri(3).toString())
        reader.work()
        assertEquals(2, timesRead)
    }

    @Test
    fun theServicesLastSongHasNoneBehindItWhateverTheListSays() {
        service = AligningNow("Service", 5, 5, 0, 0, TestRows.uri(2).toString())
        toTime = listOf(3, 4).map(::song)
        val work = reader.work()
        assertEquals(emptyList<StudioSong>(), work.next)
        assertEquals(0, work.more)
    }

    @Test
    fun whileTheGenreIsHeardOnlyTheNumberOfSongsIsSaid() {
        service = AligningNow("S", 1, 5, 0, 0, TestRows.uri(2).toString(), AligningKind.HEARING)
        toTime = listOf(3, 4).map(::song)
        val work = reader.work()
        assertEquals(emptyList<StudioSong>(), work.next)
        assertEquals(4, work.more)
        assertEquals(0, timesRead)
    }

    @Test
    fun aServiceThatNamesNoSongShowsOnlyTheNumber() {
        service = AligningNow("S", 1, 3, 0, 0, uri = null)
        assertNull(reader.work().current)
        assertEquals(2, reader.work().more)
    }

    @Test
    fun theEndedSongsSayWhatBecameOfThem() {
        val body = CardBody.Items(emptyList())
        changes = listOf(change(1, 250, body), change(9, 50))
        ended =
            listOf(
                EndedSong(song(3), 280, 300, Outcome.SUGGESTED),
                EndedSong(song(2), 260, 280, Outcome.UNCHANGED),
                EndedSong(song(1), 200, 260, Outcome.WRITTEN),
            )
        val recent = reader.recent()
        assertTrue(recent.justNow)
        assertEquals(
            listOf(
                StudioEnded(named(3), StudioResult.Suggested),
                StudioEnded(named(2), StudioResult.Unchanged),
                StudioEnded(named(1), StudioResult.Changed(body)),
            ),
            recent.songs,
        )
    }

    @Test
    fun aRunThatFindsNothingNewDoesNotHideTheSuggestionsOfAnEarlierOne() {
        suggested = setOf(TestRows.uri(1), TestRows.uri(3))
        ended =
            listOf(
                EndedSong(song(3), 280, 300, Outcome.WRITTEN),
                EndedSong(song(2), 260, 280, Outcome.UNCHANGED),
                EndedSong(song(1), 200, 260, Outcome.UNCHANGED),
            )
        assertEquals(
            listOf(
                StudioResult.Changed(CardBody.NoDetails),
                StudioResult.Unchanged,
                StudioResult.Suggested,
            ),
            reader.recent().songs.map { it.result },
        )
    }

    @Test
    fun anOlderChangeOfAWrittenSongIsNotTakenForThisOne() {
        changes = listOf(change(1, 150, CardBody.Items(emptyList())))
        ended = listOf(EndedSong(song(1), 200, 260, Outcome.WRITTEN))
        assertEquals(
            listOf(StudioResult.Changed(CardBody.NoDetails)),
            reader.recent().songs.map { it.result },
        )
    }

    @Test
    fun aChangeTheServiceMadeAfterTheJobIsTheNewerOneAndTheSongStandsOnce() {
        changes = listOf(change(1, 400), change(1, 250))
        ended =
            listOf(
                EndedSong(song(2), 260, 280, Outcome.UNCHANGED),
                EndedSong(song(1), 200, 260, Outcome.WRITTEN),
            )
        val songs = reader.recent().songs
        assertEquals(listOf(1, 2).map(TestRows::uri), songs.uris())
        assertEquals(StudioResult.Changed(CardBody.NothingVisible), songs.first().result)
    }

    @Test
    fun inAFreshProcessTheLastChangesStandThereAndAreNotCalledJustFinished() {
        changes = listOf(5, 5, 4, 3, 2).mapIndexed { index, id -> change(id, 900L - index) }
        val recent = reader.recent()
        assertFalse(recent.justNow)
        assertEquals(listOf(5, 4, 3).map(TestRows::uri), recent.songs.uris())
    }

    @Test
    fun aSongThatIsGoneIsNotAmongTheLastOnes() {
        changes = listOf(change(5, 900))
        ended = listOf(EndedSong(song(1), 200, 260, Outcome.UNCHANGED))
        rows.remove(TestRows.uri(1))
        rows.remove(TestRows.uri(5))
        assertEquals(emptyList<StudioEnded>(), reader.recent().songs)
    }

    @Test
    fun whatWaitsForANetworkIsHandedOn() {
        assertNull(reader.recent().network)
        network = StatusCardState.WaitingForNetwork(3)
        assertEquals(network, reader.recent().network)
    }
}
