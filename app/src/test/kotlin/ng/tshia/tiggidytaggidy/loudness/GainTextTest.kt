package ng.tshia.tiggidytaggidy.loudness

import java.util.Locale
import ng.tshia.tiggidytaggidy.core.TrackGain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** How a loudness is said and kept as a suggestion (SPEC-more-tags 12). */
class GainTextTest {
    @Test
    fun aGainIsSaidWithItsSignAndOneDecimalOfTheLanguage() {
        assertEquals("−6.5 dB", gainText(-654, Locale.ENGLISH))
        assertEquals("−6,5 dB", gainText(-654, Locale.GERMAN))
        assertEquals("+1.2 dB", gainText(120, Locale.ENGLISH))
        assertEquals("0.0 dB", gainText(0, Locale.ENGLISH))
    }

    @Test
    fun aGainTooSmallToBeSaidHasNoSign() {
        assertEquals("0.0 dB", gainText(-4, Locale.ENGLISH))
        assertEquals("0.0 dB", gainText(4, Locale.ENGLISH))
    }

    @Test
    fun aSuggestionKeepsTheGainAndThePeak() {
        val gain = TrackGain(-654, 988_553u)
        assertEquals("-654 988553", gain.asSuggested())
        assertEquals(gain, suggestedGain(gain.asSuggested()))
        for (text in listOf("", "-654", "-654 x", "x 1", "-654 -1", "1 2 3")) {
            assertNull(text, suggestedGain(text))
        }
    }
}
