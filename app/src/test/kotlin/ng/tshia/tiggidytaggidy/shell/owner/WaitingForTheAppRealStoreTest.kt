package ng.tshia.tiggidytaggidy.shell.owner

import android.content.Context
import java.io.File
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.pipeline.PipelineMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * [waitingForTheApp] over the real stores (SPEC-write-grants, "R5 and R6", second review): the
 * stored suggestions the sweep would write count as songs waiting for the app, in the automatic
 * mode only; a difference, a song that failed, one the owner took back count for nothing.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = ng.tshia.tiggidytaggidy.NoGrantApplication::class)
class WaitingForTheAppRealStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions = Suggestions(db, File(context.filesDir, "suggestions"))
    private val memory = PipelineMemory(db)
    private val stamp = TestRows.stamp

    init {
        // The media store holds the five songs of the test.
        org.robolectric.Robolectric.setupContentProvider(
                ng.tshia.tiggidytaggidy.library.FakeFileProvider::class.java,
                "media",
            )
            .idRows = (1L..5L).toList()
    }

    @After fun tearDown() = db.close()

    private fun song(id: Int) = Song(TestRows.uri(id), "Music/", "s$id.mp3", "audio/mpeg", 1, 1)

    private fun indexed(id: Int) {
        SongIndex(db).put(TestRows.complete(id))
        SongQueue(db).enqueue("v", listOf(song(id)), 1)
    }

    private fun suggest(id: Int, item: SuggestionItem, kind: SuggestionKind) {
        suggestions.put(
            Suggestion(TestRows.uri(id), stamp, item, kind, null, "x", null, true),
            null,
        )
    }

    private fun waiting() = waitingForTheApp(context, db)

    private fun stored() {
        // 1: a fill, counted. 2: only a difference. 3: failed. 4: taken back. 5: two rows.
        for (id in 1..5) indexed(id)
        suggest(1, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        suggest(2, SuggestionItem.YEAR, SuggestionKind.DIFFERS)
        suggest(3, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        memory.remember(TestRows.uri(3), stamp, Memory.Failed)
        suggest(4, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        memory.rememberTakenBack(TestRows.uri(4), stamp)
        suggest(5, SuggestionItem.ALBUM, SuggestionKind.FILLS)
        suggest(5, SuggestionItem.YEAR, SuggestionKind.DIFFERS)
        suggest(5, SuggestionItem.GENRE, SuggestionKind.FILLS)
    }

    @Test
    fun inTheAutomaticModeTheSweepableSongsWaitAndTheOthersDoNot() {
        settingsStore(context).writeMode = WriteMode.AUTOMATIC
        stored()
        assertEquals(setOf(TestRows.uri(1), TestRows.uri(5)), waiting().uris())
        assertEquals(2, waiting().count())
        assertEquals(setOf(TestRows.uri(1), TestRows.uri(5)), waiting().runWaiting())
    }

    @Test
    fun inTheManualModeNothingWaitsForTheSweep() {
        settingsStore(context).writeMode = WriteMode.MANUAL
        stored()
        assertEquals(emptySet<android.net.Uri>(), waiting().uris())
        assertEquals(emptySet<android.net.Uri>(), waiting().runWaiting())
    }

    @Test
    fun aSwitchFromManualToAutomaticRaisesTheCountByTheSweepableSongsWithoutAGrant() {
        stored()
        settingsStore(context).writeMode = WriteMode.MANUAL
        val before = waiting().count()
        settingsStore(context).writeMode = WriteMode.AUTOMATIC
        assertEquals(before + 2, waiting().count())
    }
}
