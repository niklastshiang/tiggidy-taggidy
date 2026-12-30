package ng.tshia.tiggidytaggidy.shell.news

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Release numbers with a major and a minor part (ADR 0014). */
class ReleaseNumberTest {
    @Test
    fun theVersionCodeFollowsTheRule() {
        assertEquals(8, ReleaseNumber(7, 0).versionCode)
        assertEquals(11, ReleaseNumber(10, 0).versionCode)
        assertEquals(12, ReleaseNumber(11, 0).versionCode)
        assertEquals(12000, ReleaseNumber(12, 0).versionCode)
        assertEquals(12001, ReleaseNumber(12, 1).versionCode)
        assertEquals(13000, ReleaseNumber(13, 0).versionCode)
        assertEquals(12034, ReleaseNumber(12, 34).versionCode)
    }

    @Test
    fun aMinorNumberIsAtMost999AndNoneExistsBeforeRelease12() {
        assertEquals(12999, ReleaseNumber(12, 999).versionCode)
        assertThrows(IllegalArgumentException::class.java) { ReleaseNumber(12, 1000) }
        assertThrows(IllegalArgumentException::class.java) { ReleaseNumber(10, 1) }
        assertThrows(IllegalArgumentException::class.java) { ReleaseNumber(11, 1) }
        assertThrows(IllegalArgumentException::class.java) { ReleaseNumber(13, -1) }
    }

    @Test
    fun theOrderIsTheMajorAndThenTheMinorNumber() {
        assertTrue(ReleaseNumber(12, 1) > ReleaseNumber(12, 0))
        assertTrue(ReleaseNumber(13, 0) > ReleaseNumber(12, 999))
        assertTrue(ReleaseNumber(12, 10) > ReleaseNumber(12, 9))
    }

    @Test
    fun itIsWrittenAndReadAsTwoNumbers() {
        assertEquals("10.0", ReleaseNumber(10, 0).toString())
        assertEquals(ReleaseNumber(12, 34), ReleaseNumber.parse("12.34"))
        for (text in listOf("9", "9.1.0", "9.01", "09.0", "v11.0", "11.", ".1")) {
            assertThrows(text, IllegalArgumentException::class.java) { ReleaseNumber.parse(text) }
        }
    }
}
