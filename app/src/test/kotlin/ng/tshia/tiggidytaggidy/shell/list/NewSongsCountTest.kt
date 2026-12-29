package ng.tshia.tiggidytaggidy.shell.list

import android.content.Context
import android.net.Uri
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
import ng.tshia.tiggidytaggidy.shell.settings.FoldStore
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The number on Songs along the owner's visits (SPEC-new-songs-badge 1, 2). */
@RunWith(RobolectricTestRunner::class)
class NewSongsCountTest {
    private var songs = listOf(1, 2, 3)
    private val unseen = mutableSetOf<Uri>()
    private val marked = mutableListOf<Set<Uri>>()
    private var fails = false

    /** The answer a build gets that read before the songs were marked; null: the true one. */
    private var stale: Set<Uri>? = null
    private val runs = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val controller by lazy {
        val prefs =
            RuntimeEnvironment.getApplication()
                .getSharedPreferences("new-songs", Context.MODE_PRIVATE)
        ListController(
            scope = CoroutineScope(Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
            sources =
                ListSources(
                    songs = { songs.map { TestRows.complete(it) } },
                    queued = { emptySet() },
                    settings = { SettingsSnapshot() },
                    steps = { emptyList() },
                    unseen = { stale ?: unseen.toSet() },
                ),
            builder = ListStateBuilder({ _, _ -> Memory.New }),
            fold = FoldStore(prefs),
            aligning = MutableStateFlow(null),
            scan = { ScanResult.DONE },
            cancelAlignment = {},
            synchroniseNow = {},
            recordRefusal = {},
            runs = runs,
            markSeen = {
                if (fails) throw IOException("the disk is full")
                marked += it
                unseen -= it
            },
        )
    }

    private fun arrive(vararg ids: Int) {
        songs = (songs + ids.toList()).distinct()
        unseen += ids.map(TestRows::uri)
        runs.tryEmit(Unit)
    }

    private fun count() = controller.state.value!!.arrived.size

    @Test
    fun theNumberStaysWhileTheOwnerLooksAndIsGoneWhenHeLeaves() {
        unseen += TestRows.uri(2)
        assertEquals(1, count())
        assertEquals(emptyList<Set<Uri>>(), marked)
        controller.watchSongs(true)
        assertEquals(listOf(setOf(TestRows.uri(2))), marked)
        assertEquals(1, count())
        // More builds in the same visit change nothing, a song that arrives is added.
        controller.reload()
        assertEquals(1, count())
        arrive(4)
        assertEquals(2, count())
        controller.watchSongs(false)
        assertEquals(0, count())
        controller.watchSongs(true)
        assertEquals(0, count())
    }

    @Test
    fun songsThatArriveElsewhereAreCountedUntilTheOwnerLooks() {
        assertEquals(0, count())
        arrive(4)
        arrive(5)
        assertEquals(2, count())
        assertEquals(emptyList<Set<Uri>>(), marked)
        controller.watchSongs(true)
        controller.watchSongs(false)
        assertEquals(0, count())
        arrive(6)
        assertEquals(1, count())
    }

    @Test
    fun theTapOnAnotherPlaceDoesNotCountAsALook() {
        unseen += TestRows.uri(2)
        controller.lookThrough()
        // What the shell does on the way from Suggestions to the log.
        controller.showSongs()
        assertEquals(1, count())
        assertEquals(emptyList<Set<Uri>>(), marked)
    }

    @Test
    fun aSongIsCountedOnceItIsInTheListAndNoMoreOnceItIsGone() {
        unseen += TestRows.uri(9)
        assertEquals(0, count())
        arrive(9)
        assertEquals(1, count())
        controller.watchSongs(true)
        songs = songs - 9
        controller.reload()
        assertEquals(0, count())
    }

    @Test
    fun aBuildThatReadBeforeTheLookDoesNotBringTheNumberBack() {
        unseen += TestRows.uri(2)
        assertEquals(1, count())
        stale = unseen.toSet()
        controller.watchSongs(true)
        controller.watchSongs(false)
        controller.reload()
        assertEquals(0, count())
        // The next build reads the truth; the same song coming anew counts again.
        stale = null
        controller.reload()
        arrive(2)
        assertEquals(1, count())
    }

    @Test
    fun aMarkThatCannotBeKeptIsTriedAgainAtTheNextLook() {
        unseen += TestRows.uri(2)
        fails = true
        controller.watchSongs(true)
        controller.watchSongs(false)
        controller.reload()
        assertEquals(0, count())
        fails = false
        controller.watchSongs(true)
        assertEquals(listOf(setOf(TestRows.uri(2))), marked)
    }
}
