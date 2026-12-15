package ng.tshia.tiggidytaggidy.shell.owner

import android.content.Context
import android.net.Uri
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.cover.CoverArchive
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.pipeline.ownersItemsEnd
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * What the owner changes himself ends a waiting suggestion for that item, and for that item only
 * (SPEC-suggestions 5 and 6): "Accept all" must not overwrite his choice later.
 */
@RunWith(RobolectricTestRunner::class)
class OwnersChangeEndsSuggestionTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions by lazy { Suggestions(db, File(folder.root, "s")) }
    private val uri = Uri.parse("content://media/external/audio/media/7")
    private val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1L, 1L)
    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val after = FileStamp(1_100, 1_700_000_100, 43)
    private var answer = WriteResult.WRITTEN

    @After fun tearDown() = db.close()

    private val owners by lazy {
        OwnersWrite(
            object : CoverArchive {
                override fun front(groupId: String, releaseId: String) = FrontResult.NoneThere

                override fun small(groupId: String) = FrontResult.NoneThere
            },
            current = { null },
            keepBefore = { _, _ -> },
            remember = { _, _, _ -> },
            rememberTempo = { _, _, _ -> },
            write = { answer to after },
            follow = memoriesFollow(db),
            ended = ownersItemsEnd(db),
        )
    }

    private fun wait(vararg items: SuggestionItem) = items.forEach {
        suggestions.put(
            Suggestion(uri, stamp, it, SuggestionKind.FILLS, null, "x", null, true),
            if (it == SuggestionItem.COVER) byteArrayOf(1) else null,
        )
    }

    private fun items(at: FileStamp) = suggestions.of(uri, at).map { it.item }.toSet()

    private fun keep(choice: OwnersChoice) = runBlocking { owners.keep(song, stamp, choice) }

    @Test
    fun aCoverTheOwnerSwipedEndsTheCoverSuggestionAndMovesTheOthers() {
        wait(SuggestionItem.COVER, SuggestionItem.GENRE)
        keep(OwnersChoice(Candidate.BeforeApp(byteArrayOf(2))))
        assertEquals(setOf(SuggestionItem.GENRE), items(after))
        assertEquals(emptySet<SuggestionItem>(), items(stamp))
    }

    @Test
    fun halfOrDoubleBpmEndsTheBpmSuggestionAndMovesTheOthers() {
        wait(SuggestionItem.BPM, SuggestionItem.GENRE)
        keep(OwnersChoice(bpm = 64u))
        assertEquals(setOf(SuggestionItem.GENRE), items(after))
    }

    @Test
    fun aNameTheOwnerTookEndsTheNameSuggestionAndMovesTheOthers() {
        wait(SuggestionItem.NAME, SuggestionItem.BPM)
        keep(OwnersChoice(names = NewNames("T", "A")))
        assertEquals(setOf(SuggestionItem.BPM), items(after))
    }

    @Test
    fun theExplicitMarkIsNoItemAndEndsNothing() {
        wait(SuggestionItem.GENRE, SuggestionItem.COVER)
        keep(OwnersChoice(explicit = true))
        assertEquals(setOf(SuggestionItem.GENRE, SuggestionItem.COVER), items(after))
    }

    @Test
    fun aWriteThatFailedEndsNothingForTheOwnersChoiceIsNotInTheFile() {
        answer = WriteResult.FAILED
        wait(SuggestionItem.BPM, SuggestionItem.GENRE)
        keep(OwnersChoice(bpm = 64u))
        assertEquals(setOf(SuggestionItem.BPM, SuggestionItem.GENRE), items(after))
    }
}
