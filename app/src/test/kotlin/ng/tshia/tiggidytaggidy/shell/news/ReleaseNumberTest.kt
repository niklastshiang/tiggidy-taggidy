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
        assertEquals(10001, ReleaseNumber(10, 1).versionCode)
        assertEquals(11000, ReleaseNumber(11, 0).versionCode)
        assertEquals(12034, ReleaseNumber(12, 34).versionCode)
    }

    @Test
    fun aMinorNumberIsAtMost999AndNoneExistsBeforeRelease10() {
        assertEquals(10999, ReleaseNumber(10, 999).versionCode)
        assertThrows(IllegalArgumentException::class.java) { ReleaseNumber(10, 1000) }
        assertThrows(IllegalArgumentException::class.java) { ReleaseNumber(9, 1) }
        assertThrows(IllegalArgumentException::class.java) { ReleaseNumber(11, -1) }
    }

    @Test
    fun theOrderIsTheMajorAndThenTheMinorNumber() {
        assertTrue(ReleaseNumber(10, 1) > ReleaseNumber(10, 0))
        assertTrue(ReleaseNumber(11, 0) > ReleaseNumber(10, 999))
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
