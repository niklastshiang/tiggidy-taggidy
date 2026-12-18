package ng.tshia.tiggidytaggidy.shell.owner

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.pipeline.suggestionStore
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * The end of a run of "Accept all" (app-shell-77): it keeps the number of the notification true or
 * takes it away, and it announces nothing, whatever new suggestions wait. The run is the real one,
 * `acceptAllRunner`, over the process's own stores.
 */
@RunWith(RobolectricTestRunner::class)
class AcceptAllNoticeTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val context: Application = RuntimeEnvironment.getApplication()
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val db = QueueDatabase.shared(context)
    private val suggestions = suggestionStore(context, db)

    @Before
    fun setUp() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        settingsStore(context).storeWriteMode(WriteMode.MANUAL)
        (1..3).forEach {
            SongIndex(db).put(TestRows.complete(it))
            SongQueue(db)
                .enqueue(
                    "v",
                    listOf(Song(TestRows.uri(it), "Music/", "s$it.mp3", "audio/mpeg", 1, 1)),
                    1,
                )
        }
    }

    @After
    fun tearDown() {
        (1..3).forEach { suggestions.forget(TestRows.uri(it)) }
        File(context.filesDir, "accept-all").deleteRecursively()
    }

    private fun suggest(id: Int) {
        suggestions.put(
            Suggestion(
                TestRows.uri(id),
                TestRows.stamp,
                SuggestionItem.ALBUM,
                SuggestionKind.FILLS,
                null,
                "x",
                null,
                true,
            ),
        )
    }

    private fun titles() =
        shadowOf(manager).allNotifications.map {
            it.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        }

    @Test
    fun theEndOfARunKeepsTheNumberTrueAndTakesTheNotificationAwayWhenNothingWaits() {
        suggest(1)
        suggest(2)
        PlatformSuggestionNotifier(context).announce(2)
        suggestions.removeAll(TestRows.uri(1), TestRows.stamp)
        runBlocking { acceptAllRunner(context).run() }
        assertEquals(listOf("1 song has suggestions"), titles())
        suggestions.removeAll(TestRows.uri(2), TestRows.stamp)
        runBlocking { acceptAllRunner(context).run() }
        assertEquals(emptyList<String>(), titles())
    }

    @Test
    fun itAnnouncesNothingForSuggestionsThatWereNeverAnnounced() {
        suggest(1)
        runBlocking { acceptAllRunner(context).run() }
        assertEquals(emptyList<String>(), titles())
        // The same run, with a notification already up for another song: only its number moves.
        PlatformSuggestionNotifier(context).announce(1)
        suggest(2)
        runBlocking { acceptAllRunner(context).run() }
        assertEquals(listOf("2 songs have suggestions"), titles())
    }
}
