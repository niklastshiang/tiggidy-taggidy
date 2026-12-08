package ng.tshia.tiggidytaggidy.shell.owner

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The note the list's line is made of. */
@RunWith(RobolectricTestRunner::class)
class OwnersWritesTest {
    @Test
    fun whatTheOwnerAskedForIsWrittenOneAfterTheOther() = runBlocking {
        val calls = mutableListOf<String>()
        val gate = CompletableDeferred<Unit>()
        val cleanUp = launch {
            OwnersWrites.inTurn {
                calls += "clean-up begins"
                gate.await()
                calls += "clean-up ends"
            }
        }
        val leaving = launch { OwnersWrites.inTurn { calls += "the BPM" } }
        yield()
        gate.complete(Unit)
        joinAll(cleanUp, leaving)
        assertEquals(listOf("clean-up begins", "clean-up ends", "the BPM"), calls)
    }

    @Test
    fun aNoteGoesWhenItsSongIsTakenBackAndOnlyThen() {
        val note = OwnersNote(TestRows.uri(1), "Gravity", OwnersResult(listOf(ChangedPart.COVER)))
        OwnersWrites.tell(note)
        OwnersWrites.takenBack(TestRows.uri(2))
        assertEquals(note, OwnersWrites.last.value)
        OwnersWrites.takenBack(TestRows.uri(1))
        assertNull(OwnersWrites.last.value)
        OwnersWrites.takenBack(TestRows.uri(1))
        assertNull(OwnersWrites.last.value)
    }
}
