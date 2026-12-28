package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import java.io.File
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Every list of what is due asks `SettledItems` for every song and item, so it must stay cheap
 * (review of phase 2, finding 5: 5.5 s for 5000 songs and 7 items when it read the whole row).
 */
@RunWith(RobolectricTestRunner::class)
class SettledItemsSpeedTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun fiveThousandSongsAndSevenItemsAreAskedInWellUnderTheTimeOfReadingEveryRow() {
        val context: Context = RuntimeEnvironment.getApplication()
        val db = QueueDatabase(context, null)
        val index = SongIndex(db)
        // A song with long lyrics, as the owner's real ones: the whole row is what makes a read
        // slow.
        val lines =
            (1..120).map {
                ng.tshia.tiggidytaggidy.core.TimedLine(
                    (it * 1000).toUInt(),
                    "a line of a song, number $it",
                )
            }
        val songs =
            (1..5000).map {
                TestRows.complete(it)
                    .copy(syncedLines = lines, plainText = lines.joinToString("\n") { l -> l.text })
            }
        songs.forEach(index::put)
        val settled =
            SettledItems(Suggestions(db, File(folder.root, "s")), Declined(db), index::get)
        val items =
            listOf(
                SuggestionItem.NAME,
                SuggestionItem.ALBUM,
                SuggestionItem.YEAR,
                SuggestionItem.TRACK,
                SuggestionItem.COVER,
                SuggestionItem.GENRE,
                SuggestionItem.BPM,
            )
        // The fastest of three: a busy CI machine makes one round slow, slow code makes every one.
        val ms =
            (1..3).minOf {
                val started = System.nanoTime()
                for (song in songs) for (item in items) settled.isThere(song.uri, song.stamp, item)
                (System.nanoTime() - started) / 1_000_000
            }
        File(System.getProperty("java.io.tmpdir"), "settled-speed.txt").writeText("$ms ms\n")
        db.close()
        assertTrue("took $ms ms", ms < 1_500)
    }
}
