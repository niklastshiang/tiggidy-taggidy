package ng.tshia.tiggidytaggidy.shell.wrapup

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapFixtures.song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Did you know?" on its three pages (SPEC-did-you-know 1, 3, 8, 9). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-mdpi")
class WrapUpFactsShownTest {
    @get:Rule val compose = createComposeRule()

    private var on: WrapPage? = null

    private fun show(page: WrapPage, songs: List<WrapSong>, moves: Boolean = false) {
        val day = LocalDate.parse("2027-01-20")
        val up = wrapUp(wrapSpanOn(day), day, ZoneOffset.UTC, WrapFacts(songs))
        assertTrue("$page is there", page in up.pages)
        compose.setContent {
            WrapUpStory(
                up,
                emptyList(),
                WrapWords(Locale.US, hours24 = true, dayPattern = "MMMM d"),
                WrapUpPace(moves = moves),
                WrapUpTaps(onPage = { on = it }),
                moodWord = { it },
                first = up.pages.indexOf(page),
            )
        }
    }

    private fun songs(genre: String = "Polka", bpm: Int = 124, years: List<Int> = listOf(1984)) =
        List(6) {
            song("2027-01-10T10:00:00", genre = genre, bpm = bpm, year = years[it % years.size])
        }

    /** What a screen reader hears in one go where [part] stands. */
    private fun said(part: String): String =
        compose
            .onNodeWithText(part, substring = true)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString(" ") { it.text }

    @Test
    fun theSoundPageTellsAboutAGenreAndIsHeardAsOne() {
        show(WrapPage.SOUND, songs(genre = "Deep House"))
        val said = said("Did you know?")
        assertTrue(said, said.startsWith("Did you know? House is named after a club"))
    }

    @Test
    fun aGenreWithoutAFactLeavesThePageAsItIs() {
        show(WrapPage.SOUND, songs(genre = "Polka"))
        compose.onNodeWithText("Did you know?", substring = true).assertDoesNotExist()
    }

    @Test
    fun thePulseTellsAboutItsTempo() {
        show(WrapPage.PULSE, songs(bpm = 110))
        assertTrue("chest compressions" in said("Did you know?"))
    }

    @Test
    fun theDecadesTellAboutTheStrongestOne() {
        show(WrapPage.DECADES, songs(years = listOf(1984, 1985, 2024)))
        assertTrue("Billy Joel" in said("Did you know?"))
    }

    private fun pageAfter(ms: Long, genre: String): WrapPage? {
        compose.mainClock.autoAdvance = false
        show(WrapPage.SOUND, songs(genre), moves = true)
        compose.mainClock.advanceTimeBy(ms)
        return on
    }

    @Test
    fun aPageWithAFactStaysTwelveSeconds() {
        assertEquals(WrapPage.SOUND, pageAfter(11_000, "House"))
        compose.mainClock.advanceTimeBy(1_500)
        assertEquals(WrapPage.PULSE, on)
    }

    @Test
    fun aPageWithoutOneStaysEight() {
        assertEquals(WrapPage.PULSE, pageAfter(9_000, "Polka"))
    }
}
