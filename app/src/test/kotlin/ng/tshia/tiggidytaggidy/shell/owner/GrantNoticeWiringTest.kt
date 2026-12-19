package ng.tshia.tiggidytaggidy.shell.owner

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.NoGrantApplication
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.library.FakeFileProvider
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The real wiring of the grant notice (CLAUDE.md, "Triggers"): the end of a run is the one call
 * that posts, and the call the pass and the app's opening and leaving make only takes it away. The
 * notice's own test (`GrantNoticeTest`) holds the rules with a fake closure; this one holds that
 * the production functions are the ones that follow them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = NoGrantApplication::class)
class GrantNoticeWiringTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val context = RuntimeEnvironment.getApplication()
    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    /** The media store, which holds the one song's row (the count asks it, SPEC-write-grants). */
    private lateinit var media: FakeFileProvider

    @Before
    fun aSongWaitsForTheGrantAndTheAppIsInTheBackground() {
        media = Robolectric.setupContentProvider(FakeFileProvider::class.java, "media")
        media.idRows = listOf(1L)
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
    fun aSongThatIsGoneFromTheMediaStoreIsNeverAnnounced() {
        media.idRows = emptyList()
        grantNoticeRunEnded(context)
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

    @Test
    fun leavingTheAppWhileSongsStillWaitPostsOnceAndAFurtherLeavingWithinTheDayPostsNothingNew() {
        NoticeWork.left(context)
        NoticeWork.idle()
        assertEquals(1, posted())
        manager.cancel(8)
        NoticeWork.left(context)
        NoticeWork.idle()
        assertEquals(0, posted())
    }

    @Test
    fun leavingTheAppAndComingBackBeforeTheCallRunsPostsNothing() {
        AppOpen.started()
        try {
            NoticeWork.left(context)
            NoticeWork.idle()
            assertEquals(0, posted())
        } finally {
            AppOpen.stopped()
        }
    }

    @Test
    fun leavingTheAppWithNoSongWaitingAnymorePostsNothing() {
        val queue = SongQueue(QueueDatabase.shared(context))
        queue.returnWaiting(queue.waitingUris())
        NoticeWork.left(context)
        NoticeWork.idle()
        assertEquals(0, posted())
    }

    @Test
    fun theAppOpeningStillNeverPosts() {
        NoticeWork.seen(context)
        NoticeWork.idle()
        assertEquals(0, posted())
    }
}
