package ng.tshia.tiggidytaggidy.shell.owner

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
