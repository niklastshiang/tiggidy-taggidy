package ng.tshia.tiggidytaggidy.shell.wrapup

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import ng.tshia.tiggidytaggidy.library.WrapKind
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapFixtures.song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pages soon after an update, with very little to say (SPEC-wrap-up 17). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-mdpi")
class WrapUpLittleTest {
    @get:Rule val compose = createComposeRule()

    private fun show(page: WrapPage, facts: WrapFacts) {
        val day = LocalDate.parse("2027-01-20")
        val up = wrapUp(wrapSpanOn(day), day, ZoneOffset.UTC, facts)
        compose.setContent {
            WrapUpStory(
                up,
                up.tour.map { TourStop(it, "Catcher $it") },
                WrapWords(Locale.US, hours24 = true, dayPattern = "MMMM d"),
                WrapUpPace(moves = false),
                WrapUpTaps(),
                moodWord = { it },
                first = up.pages.indexOf(page),
            )
        }
        compose.waitForIdle()
    }

    private fun studio(vararg work: Pair<WrapKind, Int>) =
        show(WrapPage.STUDIO, WrapFacts(emptyList(), mapOf(*work)))

    private fun wide(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().size.width

    @Test
    fun aSmallNumberFillsTheRing() {
        studio(WrapKind.TAGS to 3)
        val number = compose.onNodeWithContentDescription("3 improvements")
        // It was 52 high in a hole of 194.
        val high = number.fetchSemanticsNode().size.height
        assertTrue("$high", high >= 80)
    }

    /** The word is a line below the number, where the hole is narrower than in its middle. */
    private fun theWordStaysClearOfTheRing() {
        studio(WrapKind.TAGS to 3, WrapKind.COVER to 1)
        val ring = compose.onNodeWithTag(WRAP_UP_RING_TAG).fetchSemanticsNode()
        val word = compose.onNodeWithTag(WRAP_UP_WORD_TAG).fetchSemanticsNode()
        val r = ring.size.width / 2f
        val middle = ring.positionInRoot + Offset(r, r)
        val from = word.positionInRoot - middle
        val far = maxOf(abs(from.x), abs(from.x + word.size.width))
        val low = from.y + word.size.height
        val hole = r - 34 * ring.size.width / 300f
        assertTrue("$from ${word.size} in $hole", hypot(far, low) <= hole - 4)
    }

    @Test fun theEnglishWordStaysClearOfTheRing() = theWordStaysClearOfTheRing()

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-mdpi")
    fun theGermanWordStaysClearOfTheRing() = theWordStaysClearOfTheRing()

    @Test
    @Config(qualifiers = "fr-w412dp-h915dp-mdpi")
    fun theFrenchWordStaysClearOfTheRing() = theWordStaysClearOfTheRing()

    @Test
    fun aSingleKindIsNamedWithoutTheNumberThatIsInTheRing() {
        studio(WrapKind.COVER to 3)
        assertEquals(listOf("Cover"), textsWith("Cover"))
    }

    @Test
    fun aSingleKindStandsInTheMiddle() {
        studio(WrapKind.COVER to 3)
        val name = compose.onNodeWithText("Cover").fetchSemanticsNode()
        assertEquals(206f, name.positionInRoot.x + name.size.width / 2f, 2f)
    }

    @Test
    fun severalKindsHaveTheirNumberBeforeTheirName() {
        studio(WrapKind.COVER to 3, WrapKind.BPM to 1)
        assertEquals(listOf("3", "Cover"), textsWith("Cover"))
        assertEquals(listOf("1", "BPM"), textsWith("BPM"))
    }

    private fun textsWith(text: String) =
        compose
            .onNodeWithText(text)
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.Text)
            ?.map { it.text }

    @Test
    fun theSongsOfOneMonthAreRecords() {
        show(WrapPage.NEW_SONGS, WrapFacts(List(5) { song("2027-01-10T10:00:00") }))
        compose.onNodeWithTag(WRAP_UP_RECORDS_TAG).assertExists()
    }

    @Test
    fun theSongsOfTwoMonthsAreAWave() {
        val days = listOf("2026-12-10", "2027-01-10")
        show(WrapPage.NEW_SONGS, WrapFacts(days.map { song("${it}T10:00:00") }))
        compose.onNodeWithTag(WRAP_UP_RECORDS_TAG).assertDoesNotExist()
    }

    @Test
    fun actsWithTheSameNumberOfSongsHaveTheSameSize() {
        val acts = listOf("Nordlauf", "Nordlauf", "Kiosk", "Kiosk", "Mara")
        show(WrapPage.ACTS, WrapFacts(acts.map { song("2027-01-10T10:00:00", artist = it) }))
        assertEquals(wide("Nordlauf"), wide("Kiosk"))
        assertTrue(wide("Mara") < wide("Kiosk"))
    }

    @Test
    fun genresWithTheSameShareHaveTheSameSize() {
        val genres = listOf("Soul", "Soul", "House", "House", "Techno")
        show(WrapPage.SOUND, WrapFacts(genres.map { song("2027-01-10T10:00:00", genre = it) }))
        assertEquals(wide("House"), wide("Soul"))
        assertTrue(wide("Techno") < wide("Soul"))
    }

    @Test
    fun aSingleGenreStandsInTheMiddle() {
        show(WrapPage.SOUND, WrapFacts(List(5) { song("2027-01-10T10:00:00", genre = "Soul") }))
        val circle = compose.onNodeWithText("Soul").fetchSemanticsNode()
        assertEquals(206f, circle.positionInRoot.x + circle.size.width / 2f, 12f)
    }

    private fun tour(releases: Int) =
        show(
            WrapPage.TOUR,
            WrapFacts(
                listOf(song("2027-01-02T10:00:00")),
                releases =
                    (1..releases).map {
                        ReleaseNumber(14 + it, 0) to LocalDate.parse("2027-01-10")
                    },
            ),
        )

    private fun highOfTheFirstRelease() =
        compose.onNodeWithText("Catcher 15.0").fetchSemanticsNode().size.height

    @Test
    fun aSingleReleaseIsAPoster() {
        tour(1)
        val high = highOfTheFirstRelease()
        assertTrue("$high", high >= 100)
    }

    @Test
    fun threeReleasesAreALine() {
        tour(3)
        assertTrue(highOfTheFirstRelease() < 80)
    }
}
