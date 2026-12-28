package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import java.io.File
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The owner's noes for every kind of item (SPEC-suggestions 9, library-31): the same value is not
 * suggested again while the file says what it said, another value may be, and a no ends when that
 * very item changes in the file and not when something else does.
 */
@RunWith(RobolectricTestRunner::class)
class NoesTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val declined = Declined(db)
    private val stamp = FileStamp(10, 20, 30)
    private val uri: android.net.Uri = TestRows.uri(1)
    private val song: Song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)

    /** What the file says: everything, so that every item has something to say. */
    private var row: IndexedSong? = TestRows.complete(1).copy(stamp = stamp)
    private val plans by lazy { SuggestionPlans(suggestions, declined) { row } }

    @After fun tearDown() = db.close()

    private val picture = byteArrayOf(1, 2, 3, 4)
    private val otherPicture = byteArrayOf(5, 6, 7, 8)

    private fun sha256(bytes: ByteArray) =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(it)
        }

    /** A plan with one item of the kind [item], the value of which is told by [n] (1 or 2). */
    private fun plan(item: SuggestionItem, n: Int): SongResult {
        fun result(
            names: NewNames? = null,
            basic: BasicTags? = null,
            cover: ByteArray? = null,
            lyrics: List<TimedLine>? = null,
            bpm: UInt? = null,
            genres: List<String>? = null,
            moods: List<String>? = null,
            trackGain: TrackGain? = null,
        ) =
            SongResult(
                song,
                stamp,
                { error("no edit runs here") },
                lrc = lyrics?.let { "[00:01.00]line $n" },
                lyrics = lyrics,
                basic = basic,
                cover = cover,
                bpm = bpm,
                names = names,
                genres = genres,
                moods = moods,
                trackGain = trackGain,
            )
        return when (item) {
            SuggestionItem.NAME -> result(names = NewNames("Title $n", null))
            SuggestionItem.ALBUM -> result(basic = BasicTags(null, null, "Album $n", null, null))
            SuggestionItem.YEAR ->
                result(basic = BasicTags(null, null, null, (2000 + n).toUShort(), null))
            SuggestionItem.TRACK ->
                result(basic = BasicTags(null, null, null, null, n.toUInt() + 5u))
            SuggestionItem.COVER -> result(cover = if (n == 1) picture else otherPicture)
            SuggestionItem.LYRICS -> result(lyrics = listOf(TimedLine(1_000u, "line $n")))
            SuggestionItem.GENRE -> result(genres = listOf("Genre $n"))
            SuggestionItem.MOOD -> result(moods = listOf("mood $n"))
            SuggestionItem.BPM -> result(bpm = 100u + n.toUInt())
            SuggestionItem.ALBUM_ARTIST ->
                result(basic = BasicTags(null, null, null, null, null, "Band $n", null))
            SuggestionItem.DISC ->
                result(basic = BasicTags(null, null, null, null, null, null, n.toUInt()))
            SuggestionItem.LOUDNESS -> result(trackGain = TrackGain(-650 - n, 988_553u))
        }
    }

    private fun kept(item: SuggestionItem) = suggestions.has(uri, stamp, item)

    @Test
    fun forEveryKindOfItemADeclinedValueIsNotKeptAgainWhileTheFileSaysTheSameAndAnotherValueIs() {
        for (item in SuggestionItem.entries) {
            val label = "$item"
            plans.store(plan(item, 1))
            val first = suggestions.of(uri, stamp).single { it.item == item }
            // A cover is declined by its picture's checksum, whatever its file is called.
            val value = if (item == SuggestionItem.COVER) sha256(picture) else first.after
            val said = SuggestionPlans.said(checkNotNull(row), item) ?: ""
            declined.decline(uri, item, value, said)
            suggestions.remove(uri, stamp, item)

            plans.store(plan(item, 1))
            assertFalse("$label: the same value is not suggested again", kept(item))
            plans.store(plan(item, 2))
            assertTrue("$label: another value may be", kept(item))
            suggestions.remove(uri, stamp, item)
            assertEquals(label, emptyList<Any>(), suggestions.all(uri).filter { it.item == item })
        }
    }

    @Test
    fun forEveryKindOfItemTheNoIsOverWhenThatItemChangesInTheFileAndNotWhenSomethingElseDoes() {
        val settled = SettledItems(suggestions, declined, { row })
        val changes: Map<SuggestionItem, (IndexedSong) -> IndexedSong> =
            mapOf(
                SuggestionItem.NAME to { r -> r.copy(title = "Somebody's title") },
                SuggestionItem.ALBUM to { r -> r.copy(album = "Somebody's album") },
                SuggestionItem.YEAR to { r -> r.copy(year = 1987u) },
                SuggestionItem.TRACK to { r -> r.copy(trackNumber = 9u) },
                SuggestionItem.COVER to { r -> r.copy(cover = CoverInfo(800u, 800u, "image/png")) },
                SuggestionItem.LYRICS to
                    { r ->
                        r.copy(lyrics = LyricsStatus.NONE, syncedLines = null)
                    },
                SuggestionItem.GENRE to { r -> r.copy(genre = "Somebody's genre") },
                SuggestionItem.MOOD to { r -> r.copy(mood = "somebody's mood") },
                SuggestionItem.BPM to { r -> r.copy(bpm = 77u) },
                SuggestionItem.ALBUM_ARTIST to { r -> r.copy(albumArtist = "Somebody") },
                SuggestionItem.DISC to { r -> r.copy(discNumber = 9u) },
                SuggestionItem.LOUDNESS to { r -> r.copy(trackGain = 77) },
            )
        assertEquals(SuggestionItem.entries.toSet(), changes.keys)
        val before = checkNotNull(row)
        for (item in SuggestionItem.entries) {
            val label = "$item"
            declined.forget(uri)
            declined.decline(uri, item, "some value", SuggestionPlans.said(before, item) ?: "")
            row = before
            assertTrue("$label: holds", settled.isThere(uri, stamp, item))
            // Other parts of the file change (the other items, the length, the file's facts), and
            // the stamp with them: the no still holds.
            for ((other, change) in changes) {
                if (other == item) continue
                row = change(before).copy(durationMs = 1uL, albumArtist = "Somebody")
                assertTrue("$label: not ended by $other", settled.isThere(uri, stamp, item))
            }
            row = before.copy(stamp = FileStamp(1, 2, 3), durationMs = 5uL)
            assertTrue(
                "$label: not ended by another stamp whose row is for another file",
                settled.isThere(uri, stamp, item),
            )
            // That very item changes: the no is over.
            row = changes.getValue(item)(before)
            assertFalse("$label: ended by its own change", settled.isThere(uri, stamp, item))
        }
    }
}
