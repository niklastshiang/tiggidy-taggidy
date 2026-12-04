package ng.tshia.tiggidytaggidy.shell.list

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The date formats of the list and the song view. Working one out was more than half of the time
 * the song view took to come up (measured on the Pixel 6, 2026-12-04): each is made once.
 */
@RunWith(RobolectricTestRunner::class)
class DateFormatTest {
    @Test
    fun aFormatIsWorkedOutOncePerSkeletonAndLanguage() {
        assertSame(formatter("dMMM", Locale.GERMANY), formatter("dMMM", Locale.GERMANY))
        assertNotSame(formatter("dMMM", Locale.GERMANY), formatter("dMMM", Locale.UK))
        assertNotSame(formatter("dMMM", Locale.GERMANY), formatter("yMMMd", Locale.GERMANY))
    }

    @Test
    fun theKeptFormatWritesTheDateOfItsOwnLanguage() {
        val day = LocalDate.of(2026, 12, 9)
        val english = day.format(formatter("dMMM", Locale.UK))
        val german = day.format(formatter("dMMM", Locale.GERMANY))
        assertEquals(english, day.format(formatter("dMMM", Locale.UK)))
        assertEquals(german, day.format(formatter("dMMM", Locale.GERMANY)))
        assert("Dec" in english) { english }
        assert("Dez" in german) { german }
    }
}
