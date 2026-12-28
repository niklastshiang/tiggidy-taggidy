package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.yield
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LeftOutSong
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.library.TakenBack
import ng.tshia.tiggidytaggidy.pipeline.AligningKind
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SongControllerTest {
    private var row: IndexedSong? = TestRows.bare(1)
    private var entry: Song? = Song(TestRows.uri(1), "Music/", "file1.flac", "audio/flac", 1L, 1L)
    private var queued = false
    private var lyricsSettled = false
    private var coverBytes: ByteArray? = byteArrayOf(1)
    private var memory: Memory = Memory.Failed
    private val covers = mutableListOf<Song>()
    private val decoded = mutableListOf<Int>()
    private val retried = mutableListOf<Pair<Song, FileStamp>>()
    private var startedAs: StartedOver = StartedOver.Done()
    private var startFails: Exception? = null
    private val leftOut = mutableListOf<LeftOutSong>()
    private val takenBack = mutableListOf<Song>()
    private var takeBackAnswer = TakenBack(TakeBackResult.TAKEN_BACK, writtenAt = 5L)
    private val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).asImageBitmap()
    private var decodes: ImageBitmap? = bitmap

    private val runs = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val aligning = MutableStateFlow<AligningNow?>(null)

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private var whileTakingBack: suspend () -> Unit = {}

    private val controller by lazy {
        SongController(
            scope = scope,
            io = Dispatchers.Unconfined,
            uri = TestRows.uri(1),
            sources =
                SongSources(
                    row = { row },
                    entry = { entry },
                    queued = { queued },
                    settings = { SettingsSnapshot() },
                    lyricsSettled = { lyricsSettled },
                ),
            builder = SongStateBuilder { _: Uri, _: FileStamp -> memory },
            covers =
                object : CoverSource {
                    override suspend fun cover(song: Song): ByteArray? {
                        covers += song
                        return coverBytes
                    }
                },
            decode = { _, width ->
                decoded += width
                decodes
            },
            starter = { song, stamp ->
                retried += song to stamp
                startFails?.let { throw it }
                startedAs
            },
            runs = runs,
            takeBack = {
                whileTakingBack()
                takenBack += it
                takeBackAnswer
            },
            aligning = aligning,
            leaveOut = { leftOut += it },
        )
    }

    @Test
    fun itKnowsWhenItsSongIsTheOneBeingAligned() {
        assertFalse(controller.beingAligned.value)
        aligning.value = AligningNow("Other", 1, 2, 0, 0, TestRows.uri(2).toString())
        assertFalse(controller.beingAligned.value)
        aligning.value = AligningNow("Song", 2, 2, 0, 0, TestRows.uri(1).toString())
        assertTrue(controller.beingAligned.value)
        aligning.value = null
        assertFalse(controller.beingAligned.value)
    }

    @Test
    fun aSongThatIsHeardForItsGenreIsNotBeingAligned() {
        // The hearing has a kind (SPEC-status 13); the song's lyrics card says "aligning" for the
        // timing only.
        aligning.value =
            AligningNow("Song", 1, 1, 0, 0, TestRows.uri(1).toString(), AligningKind.HEARING)
        assertFalse(controller.beingAligned.value)
    }

    @Test
    fun takingBackCarriesItOutSaysWhatBecameOfItAndBuildsAgain() {
        controller.show(1080)
        assertNull(controller.undoResult.value)
        row = TestRows.bare(1).copy(title = "Before")
        takeBackAnswer = TakenBack(TakeBackResult.CHANGED_OUTSIDE)
        controller.takeBack(1080)
        assertEquals(listOf(entry), takenBack)
        assertEquals(TakeBackResult.CHANGED_OUTSIDE, controller.undoResult.value)
        assertNull(controller.undoneStepAt.value)
        assertEquals("Before", controller.state.value!!.heading)
    }

    @Test
    fun aTakeBackKeepsTheTimeOfTheStepItTookBack() {
        controller.show(1080)
        controller.takeBack(1080)
        assertEquals(TakeBackResult.TAKEN_BACK, controller.undoResult.value)
        assertEquals(5L, controller.undoneStepAt.value)
    }

    @Test
    fun leavingTheViewDoesNotStopATakeBackThatBegan() {
        controller.show(1080)
        whileTakingBack = {
            scope.cancel()
            yield()
        }
        controller.takeBack(1080)
        assertEquals(listOf(entry), takenBack)
    }

    @Test
    fun theStateIsNullUntilTheScreenIsShown() {
        assertNull(controller.state.value)
        assertNull(controller.cover.value)
    }

    @Test
    fun showingTheScreenBuildsTheStateAndLoadsTheCoverOnceAtTheScreensWidth() {
        row = TestRows.complete(1)
        controller.show(1080)
        assertEquals("Title 1", controller.state.value!!.heading)
        assertEquals(bitmap, controller.cover.value)
        assertEquals(listOf(1080), decoded)
        controller.show(1080)
        assertEquals(1, covers.size)
    }

    @Test
    fun aCoverTakenBackIsNoLongerShown() {
        row = TestRows.complete(1)
        controller.show(1080)
        assertEquals(bitmap, controller.cover.value)
        row = TestRows.bare(1).copy(stamp = FileStamp(9, 9, 9))
        controller.takeBack(1080)
        assertNull(controller.cover.value)
    }

    @Test
    fun aFileThatChangedShowsItsNewCover() {
        row = TestRows.complete(1)
        controller.show(1080)
        val other = Bitmap.createBitmap(3, 3, Bitmap.Config.ARGB_8888).asImageBitmap()
        decodes = other
        runs.tryEmit(Unit)
        assertEquals(bitmap, controller.cover.value)
        row = TestRows.complete(1).copy(stamp = FileStamp(9, 9, 9))
        runs.tryEmit(Unit)
        assertEquals(other, controller.cover.value)
        assertEquals(2, covers.size)
    }

    @Test
    fun aSongWithoutACoverLoadsNone() {
        controller.show(1080)
        assertNotNull(controller.state.value)
        assertEquals(emptyList<Song>(), covers)
        assertNull(controller.cover.value)
    }

    @Test
    fun aCoverThatCannotBeReadOrDecodedLeavesTheTile() {
        row = TestRows.complete(1)
        coverBytes = null
        controller.show(1080)
        assertNull(controller.cover.value)
        assertEquals(emptyList<Int>(), decoded)
    }

    @Test
    fun aSongTheQueueNoLongerHoldsHasNoCover() {
        row = TestRows.complete(1)
        entry = null
        controller.show(1080)
        assertNull(controller.state.value)
        assertNull(controller.cover.value)
    }

    @Test
    fun aFinishedRunBuildsTheOpenSongAgain() {
        controller.show(1080)
        val before = controller.state.value!!
        row = TestRows.complete(1)
        runs.tryEmit(Unit)
        assertEquals("Title 1", controller.state.value!!.heading)
        assertTrue(controller.state.value != before)
    }

    @Test
    fun aRunThatEndsBeforeTheScreenWasShownBuildsNothing() {
        runs.tryEmit(Unit)
        assertNull(controller.state.value)
    }

    @Test
    fun aSongThatIsNotInTheIndexHasNoState() {
        row = null
        controller.show(1080)
        assertNull(controller.state.value)
    }

    @Test
    fun startOverGoesForTheStampOfTheViewAndThenBuildsAgain() {
        controller.show(1080)
        assertTrue(controller.state.value!!.rememberedMisses)
        memory = Memory.New
        queued = true
        controller.startOver(1080)
        assertEquals(listOf(entry to row!!.stamp), retried)
        assertEquals(StartedOver.Done(), controller.startOverNote.value)
        assertFalse(controller.startingOver.value)
        assertTrue(!controller.state.value!!.rememberedMisses)
    }

    @Test
    fun everyEndOfStartOverIsToldAndTheViewIsBuiltAgainAfterEach() {
        controller.show(1080)
        for (end in
            listOf(
                StartedOver.Busy,
                StartedOver.Changed,
                StartedOver.Gone,
                StartedOver.NoRoom,
                StartedOver.Failed,
                StartedOver.Done(waitsForCharger = true),
            )) {
            startedAs = end
            controller.startOver(1080)
            assertEquals(end, controller.startOverNote.value)
            assertTrue("built again after $end", controller.state.value!!.rememberedMisses)
        }
    }

    @Test
    fun anUnexpectedErrorOfStartOverEndsFailedAndNeverGone() {
        // Review fix F8: "Gone" says the file is gone; an error nobody expected is another thing.
        controller.show(1080)
        startFails = IllegalStateException("not expected")
        controller.startOver(1080)
        assertEquals(StartedOver.Failed, controller.startOverNote.value)
        assertFalse(controller.startingOver.value)
        assertTrue("built again", controller.state.value!!.rememberedMisses)
        startFails = null
        controller.startOver(1080)
        assertEquals("the next tap works", StartedOver.Done(), controller.startOverNote.value)
    }

    @Test
    fun startOverBeforeTheViewWasBuiltDoesNothing() {
        controller.startOver(1080)
        assertEquals(emptyList<Pair<Song, FileStamp>>(), retried)
        assertNull(controller.startOverNote.value)
    }

    @Test
    fun aQueuedSongWhoseLyricsWaitAsASuggestionOrWereDeclinedIsNotQueuedForLyrics() {
        memory = Memory.New
        queued = true
        controller.show(1080)
        assertEquals(
            ng.tshia.tiggidytaggidy.shell.LyricsLine.Queued,
            controller.state.value!!.lyrics.line,
        )
        // The lyrics are settled (a suggestion waits, or a no holds): the song waits for other
        // things, and nothing is looked up or aligned for the lyrics.
        lyricsSettled = true
        controller.show(1080)
        assertNull(controller.state.value!!.lyrics.line)
    }

    @Test
    fun startOverOfASongTheQueueDoesNotHoldDoesNothingAndSaysGone() {
        controller.show(1080)
        entry = null
        controller.startOver(1080)
        assertEquals(emptyList<Pair<Song, FileStamp>>(), retried)
        assertEquals(StartedOver.Gone, controller.startOverNote.value)
    }

    @Test
    fun leavingTheSongOutHappensOnceAndOnlyWithAStateToName() {
        assertTrue(controller.canLeaveOut)
        controller.leaveOut()
        assertEquals(emptyList<LeftOutSong>(), leftOut)
        row = TestRows.complete(1)
        controller.show(1080)
        controller.leaveOut()
        controller.leaveOut()
        assertEquals(listOf(LeftOutSong(TestRows.uri(1), "Title 1", "Artist 1")), leftOut)
    }
}
