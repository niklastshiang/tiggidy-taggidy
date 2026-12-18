package ng.tshia.tiggidytaggidy.shell.owner

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/**
 * The real wiring of the grant notice (CLAUDE.md, "Triggers"): the end of a run is the one call
 * that posts, and the call the pass and the app's opening and leaving make only takes it away. The
 * notice's own test (`GrantNoticeTest`) holds the rules with a fake closure; this one holds that
 * the production functions are the ones that follow them.
 */
@RunWith(RobolectricTestRunner::class)
class GrantNoticeWiringTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val context = RuntimeEnvironment.getApplication()
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    @Before
    fun aSongWaitsForTheGrantAndTheAppIsInTheBackground() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val song =
            Song(
                Uri.parse("content://media/external/audio/media/1"),
                "M/",
                "a.mp3",
                "audio/mpeg",
                1,
                1,
            )
        val queue = SongQueue(QueueDatabase.shared(context))
        queue.enqueue("external_primary", listOf(song), 1)
        queue.markWaiting(song)
        assertEquals(false, AppOpen.isOpen)
    }

    private fun posted() = shadowOf(manager).activeNotifications.count { it.id == 8 }

    @Test
    fun theCallOfThePassAndOfTheAppsOpeningAndLeavingNeverPostsHoweverManySongsWait() {
        grantNoticeRefresh(context)
        assertEquals(0, posted())
    }

    @Test
    fun theEndOfARunPostsOnceAndAFurtherEndWithinTheDayPostsNothingNew() {
        grantNoticeRunEnded(context)
        assertEquals(1, posted())
        manager.cancel(8)
        grantNoticeRunEnded(context)
        assertEquals(0, posted())
    }

    @Test
    fun thePassTakingTheGrantsTakesAPostedNoticeAwayWhenNothingWaitsAnymore() {
        grantNoticeRunEnded(context)
        assertEquals(1, posted())
        SongQueue(QueueDatabase.shared(context))
            .returnWaiting(
                SongQueue(QueueDatabase.shared(context)).waitingUris(),
            )
        grantNoticeRefresh(context)
        assertEquals(0, posted())
    }
}
