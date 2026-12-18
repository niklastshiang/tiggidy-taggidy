package ng.tshia.tiggidytaggidy.library

import android.content.Context
import android.net.Uri
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The queue state of SPEC-write-grants 3 is one more value of the text column `songs.state`: the
 * database keeps its version (17) and needs no step. This test holds that to account: a database of
 * the current version with a row in every state that existed before (queued, done, skipped, and a
 * set-aside one) is closed and opened again by the new code, reads every row as it was, and the new
 * state can be set, kept over another opening, and left again.
 */
@RunWith(RobolectricTestRunner::class)
class QueueWaitingMigrationTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "waiting-migration-${System.nanoTime()}.db"

    @After
    fun cleanUp() {
        context.deleteDatabase(name)
    }

    private fun uri(id: Int) = Uri.parse("content://media/external/audio/media/$id")

    private fun row(db: QueueDatabase, id: Int, state: String, setAside: Int = 0) {
        db.writableDatabase.execSQL(
            "INSERT INTO songs (uri, volume, relative_path, display_name, mime_type, duration_ms, " +
                "generation_added, origin, state, set_aside) VALUES ('${uri(id)}', 'external_primary', " +
                "'Music/', 'a$id.mp3', 'audio/mpeg', 1, $id, 'NEW', '$state', $setAside)",
        )
    }

    private fun song(id: Int) = Song(uri(id), "Music/", "a$id.mp3", "audio/mpeg", 1, id.toLong())

    @Test
    fun aDatabaseWithRowsInEveryOldStateOpensAgainAndTakesTheNewState() {
        QueueDatabase(context, name).use { db ->
            assertEquals(17, db.readableDatabase.version)
            row(db, 1, "QUEUED")
            row(db, 2, "DONE")
            row(db, 3, "SKIPPED")
            row(db, 4, "QUEUED", setAside = 1)
        }
        QueueDatabase(context, name).use { db ->
            assertEquals(17, db.readableDatabase.version)
            val queue = SongQueue(db)
            assertEquals(QueueState.QUEUED, queue.state(song(1)))
            assertEquals(QueueState.DONE, queue.state(song(2)))
            assertEquals(QueueState.SKIPPED, queue.state(song(3)))
            assertEquals(QueueState.QUEUED, queue.state(song(4)))
            // The set-aside one is still left out of `next`, the new state is too.
            queue.markWaiting(song(1))
            assertEquals(emptyList<Song>(), queue.next(10))
            assertEquals(4, queue.all().size)
        }
        QueueDatabase(context, name).use { db ->
            val queue = SongQueue(db)
            assertEquals(QueueState.WAITING_FOR_GRANT, queue.state(song(1)))
            assertEquals(setOf(uri(1)), queue.waitingUris())
            assertEquals(1, queue.returnWaiting(listOf(uri(1))))
            assertEquals(QueueState.QUEUED, queue.state(song(1)))
            assertEquals(QueueState.DONE, queue.state(song(2)))
            assertEquals(QueueState.SKIPPED, queue.state(song(3)))
            assertEquals(listOf(song(1)), queue.next(10))
            assertEquals(1, queue.returnSetAside())
            assertEquals(listOf(song(1), song(4)), queue.next(10))
        }
    }
}
