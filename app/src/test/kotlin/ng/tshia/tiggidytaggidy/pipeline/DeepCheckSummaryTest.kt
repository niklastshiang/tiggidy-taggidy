package ng.tshia.tiggidytaggidy.pipeline

import ng.tshia.tiggidytaggidy.core.DeepCheck
import org.junit.Assert.assertEquals
import org.junit.Test

/** The one-line summary of a deep check for the timing log. */
class DeepCheckSummaryTest {
    @Test
    fun `a cutoff is named in Hz`() {
        assertEquals(
            "cutoff 16100 Hz, 0 damaged, readable",
            summary(DeepCheck.Checked(16_100u, 0u, false)),
        )
    }

    @Test
    fun `no cutoff, damage and an unreadable file are named`() {
        assertEquals(
            "cutoff none, 3 damaged, unreadable",
            summary(DeepCheck.Checked(null, 3u, true)),
        )
    }

    @Test
    fun `a check that did not run says so`() {
        assertEquals("not checked", summary(DeepCheck.NotChecked))
    }
}
