package ng.tshia.tiggidytaggidy.shell

import android.content.Context
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import java.io.File
import kotlin.math.abs
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The bar at the bottom (SPEC-settings-tiles 6 to 11). Native graphics, because the width of a name
 * decides whether it is shown. The pictures go to `app/build/pictures/app-shell-153/` for the eye.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h300dp-xhdpi")
class PlacesBarTest {
    @get:Rule val compose = createComposeRule()

    private var place by mutableStateOf(Place.SONGS)
    private var count by mutableStateOf(0)
    private var new by mutableStateOf(0)
    private val taps = mutableListOf<Place>()
    private var works = 0
    private var primary = 0

    private fun show(scale: Float = 1f, work: Boolean = true) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                TiggidyTheme(darkTheme = false) {
                    primary = MaterialTheme.colorScheme.primary.toArgb()
                    Box(Modifier.fillMaxSize()) {
                        PlacesBar(
                            place,
                            BarCounts(new, count),
                            onPlace = { taps += it },
                            onWork = if (work) ({ works++ }) else null,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun picture(name: String) {
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/pictures/app-shell-153").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun widthOf(name: String) =
        compose.onNodeWithContentDescription(name).getBoundsInRoot().width

    @Test
    fun everyPlaceIsNamedLargeEnoughAndReported() {
        show()
        for (name in listOf("Songs", "Suggestions", "Log", "Settings")) {
            compose
                .onNodeWithContentDescription(name)
                .assertHeightIsAtLeast(48.dp)
                .assertWidthIsAtLeast(48.dp)
                .performClick()
        }
        assertEquals(Place.entries.toList(), taps)
        compose.onNodeWithContentDescription("Work on songs now").performClick()
        assertEquals(1, works)
    }

    @Test
    fun onlyThePlaceShownIsSelectedAndThePillFollowsIt() {
        show()
        assertTrue(widthOf("Songs") > 80.dp)
        assertEquals(48f, widthOf("Settings").value, 1f)
        place = Place.SETTINGS
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Settings").assertIsSelected()
        compose.onNodeWithContentDescription("Songs").assertIsNotSelected()
        assertTrue(widthOf("Settings") > 80.dp)
        assertEquals(48f, widthOf("Songs").value, 1f)
    }

    @Test
    fun theBadgeCountsUpTo99AndAScreenReaderHearsTheTrueNumber() {
        val badges = mutableMapOf<Int, String?>()
        compose.setContent {
            for (number in listOf(0, 1, 99, 100, 1_000)) badges[number] = badgeText(number)
        }
        compose.waitForIdle()
        assertNull(badges.getValue(0))
        assertEquals(
            listOf("1", "99", "99+", "99+"),
            listOf(1, 99, 100, 1_000).map { badges.getValue(it) },
        )
    }

    @Test
    fun suggestionsSayHowManySongsWait() {
        show()
        val none = SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription)
        compose.onNodeWithContentDescription("Suggestions").assert(none)
        count = 120
        compose.waitForIdle()
        compose
            .onNodeWithContentDescription("Suggestions")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "120 songs"))
        compose.onNodeWithContentDescription("Songs").assert(none)
    }

    @Test
    fun songsSayHowManyAreNewWhetherShownOrNot() {
        show()
        val none = SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription)
        compose.onNodeWithContentDescription("Songs").assert(none)
        for (shown in listOf(Place.SONGS, Place.LOG)) {
            place = shown
            for ((number, words) in listOf(1 to "1 new song", 2 to "2 new songs")) {
                new = number
                compose.waitForIdle()
                compose
                    .onNodeWithContentDescription("Songs")
                    .assert(
                        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, words),
                    )
            }
        }
        compose.onNodeWithContentDescription("Suggestions").assert(none)
    }

    @Test
    fun thePillMakesRoomForTheNumberBesideTheName() {
        show()
        val without = widthOf("Songs")
        new = 1
        compose.waitForIdle()
        val one = widthOf("Songs")
        assertTrue("$one is wider than $without", one >= without + 18.dp)
        // The largest number has room beside the name on a phone, too.
        new = 100
        compose.waitForIdle()
        assertTrue(widthOf("Songs") > one)
        picture("new-songs-many")
    }

    private fun pill() = compose.onNodeWithTag(BAR_PILL_TAG).getBoundsInRoot()

    @Test
    fun onePillGlidesFromThePlaceLeftToThePlaceChosen() {
        show()
        val left = compose.onNodeWithContentDescription("Songs").getBoundsInRoot()
        assertEquals(left.left.value, pill().left.value, 1f)
        assertEquals(left.width.value, pill().width.value, 1f)
        compose.mainClock.autoAdvance = false
        place = Place.SETTINGS
        val seen = mutableListOf(pill().left)
        repeat(100) {
            compose.mainClock.advanceTimeByFrame()
            seen += pill().left
        }
        val chosen = compose.onNodeWithContentDescription("Settings").getBoundsInRoot()
        assertEquals(chosen.left.value, pill().left.value, 1f)
        assertEquals(chosen.width.value, pill().width.value, 1f)
        val between = seen.filter { it > left.left + 20.dp && it < chosen.left - 20.dp }
        assertTrue("it is seen on its way: $seen", between.size > 3)
    }

    private fun frames(count: Int, look: () -> Unit) =
        repeat(count) {
            compose.mainClock.advanceTimeByFrame()
            look()
        }

    @Test
    fun onAJumpThePlacesPassedStayClosedAndNothingPassesItsTarget() {
        show()
        compose.mainClock.autoAdvance = false
        for (to in listOf(Place.SETTINGS, Place.SONGS)) {
            val starts = mutableListOf(pill().left)
            val ends = mutableListOf(pill().right)
            val passed = mutableListOf<Dp>()
            place = to
            frames(100) {
                starts += pill().left
                ends += pill().right
                passed += listOf(widthOf("Suggestions"), widthOf("Log"))
            }
            assertTrue("$to: $passed", passed.all { abs(it.value - 48f) < 1f })
            for (edge in listOf(starts, ends)) {
                val low = minOf(edge.first(), edge.last()) - 1.dp
                val high = maxOf(edge.first(), edge.last()) + 1.dp
                assertTrue("$to: $edge", edge.all { it in low..high })
            }
            // The edge that shows the way is ahead: the pill is longer on the way than at rest.
            val widths = starts.zip(ends) { start, end -> end - start }
            val rest = maxOf(widths.first(), widths.last())
            assertTrue("$to: $widths", widths.max() > rest + 8.dp)
        }
    }

    @Test
    fun aTapInTheMiddleOfAMovementTurnsItWithoutAJump() {
        show()
        compose.mainClock.autoAdvance = false
        var last = pill()
        for (to in listOf(Place.SETTINGS, Place.SONGS, Place.LOG, Place.SUGGESTIONS)) {
            place = to
            frames(6) {
                val now = pill()
                val start = abs((now.left - last.left).value)
                val end = abs((now.right - last.right).value)
                assertTrue("$to: from $last to $now", maxOf(start, end) < 60f)
                last = now
            }
        }
        frames(100) {}
        val chosen = compose.onNodeWithContentDescription("Suggestions").getBoundsInRoot()
        assertEquals(chosen.left.value, pill().left.value, 1f)
        assertEquals(chosen.width.value, pill().width.value, 1f)
    }

    /** The bars of two screens, as the shell has them: only the songs' one has the button. */
    private fun showScreens() {
        compose.setContent {
            CompositionLocalProvider(LocalBarGlide provides remember { BarGlide() }) {
                TiggidyTheme(darkTheme = false) {
                    Box(Modifier.fillMaxSize()) {
                        key(place) {
                            val work = { works += 1 }.takeIf { place == Place.SONGS }
                            PlacesBar(place, BarCounts(), onPlace = {}, onWork = work)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun barWidth() = compose.onNodeWithTag(PLACES_BAR_TAG).getBoundsInRoot().width

    /** The bar's widths, picture by picture, while the screen goes to [to]. */
    private fun widthsOnTheWay(to: Place): List<Dp> {
        compose.mainClock.autoAdvance = false
        place = to
        val widths = mutableListOf<Dp>()
        repeat(100) {
            compose.mainClock.advanceTimeByFrame()
            widths += barWidth()
        }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        return widths
    }

    @Test
    fun theButtonBesideTheBarGoesAndComesSoftly() {
        showScreens()
        val beside = barWidth()
        val button = "Work on songs now"
        for ((to, end) in listOf(Place.LOG to beside + 72.dp, Place.SONGS to beside)) {
            val start = barWidth()
            val widths = widthsOnTheWay(to)
            assertEquals("no jump at the start", start.value, widths.first().value, 12f)
            val between = widths.filter { it > beside + 6.dp && it < beside + 66.dp }
            assertTrue("$to: the bar changes in steps: $widths", between.size > 3)
            assertEquals(end.value, barWidth().value, 1f)
        }
        compose.onNodeWithContentDescription(button).performClick()
        assertEquals(1, works)
    }

    @Test
    fun theButtonIsOnlyAPictureWhileItGoes() {
        showScreens()
        val beside = barWidth()
        val at = compose.onNodeWithContentDescription("Work on songs now").getBoundsInRoot()
        compose.mainClock.autoAdvance = false
        place = Place.LOG
        var frames = 0
        while (barWidth() < beside + 10.dp && frames++ < 60) compose.mainClock.advanceTimeByFrame()
        assertTrue("on its way: ${barWidth()}", barWidth() in beside + 10.dp..beside + 60.dp)
        compose.onNodeWithContentDescription("Work on songs now").assertDoesNotExist()
        compose.onRoot().performTouchInput {
            click(Offset(at.left.toPx() + 20.dp.toPx(), (at.top + 32.dp).toPx()))
        }
        assertEquals(0, works)
        picture("button-on-its-way")
    }

    @Test
    fun withAnimationsRemovedTheButtonIsGoneAtOnce() {
        val context: Context = RuntimeEnvironment.getApplication()
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        showScreens()
        val beside = barWidth()
        val widths = widthsOnTheWay(Place.LOG)
        assertTrue("$widths", widths.all { it == beside || it > beside + 71.dp })
    }

    @Test
    fun anIconAndANumberAreAtRestAfterTheirMovement() {
        assertEquals(0f, swing(0f), 0.01f)
        assertEquals(0f, swing(1f), 0.01f)
        assertTrue(swing(0.15f) < -5f)
        assertEquals(1f, popped(0f), 0.01f)
        assertEquals(1f, popped(1f), 0.01f)
        assertTrue(popped(0.6f) > 1f)
        show()
        for (shown in Place.entries + Place.SONGS) {
            place = shown
            count += 1
            compose.waitForIdle()
        }
        picture("after-every-movement")
    }

    private fun isPrimary(pixel: Int) =
        listOf(16, 8, 0).all { abs((pixel shr it and 0xff) - (primary shr it and 0xff)) <= 2 }

    /**
     * The badge at the corner of [name] is whole: in every row of its picture it begins as far from
     * its left end as it stops before its right one. A cut corner or end is not so.
     */
    private fun assertBadgeWhole(name: String, said: String) {
        val item = compose.onNodeWithContentDescription(name).fetchSemanticsNode().boundsInRoot
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val rows =
            (item.top.toInt() until item.bottom.toInt()).mapNotNull { y ->
                val inRow =
                    (item.left.toInt() until item.right.toInt()).filter {
                        isPrimary(image.getPixel(it, y))
                    }
                if (inRow.isEmpty()) null else inRow.first() to inRow.last()
            }
        // One line of 11 sp is about 13 dp high: Compose trims the line height of a single line.
        assertTrue("$said: a badge is there, ${rows.size} rows", rows.size >= 22)
        // In large type too the lower half of the icon stays in sight (phone, 2026-12-29).
        assertTrue("$said: 20 dp at the most, ${rows.size} rows", rows.size <= 42)
        val left = rows.minOf { it.first }
        val right = rows.maxOf { it.second }
        for ((index, row) in rows.withIndex()) {
            val before = row.first - left
            val after = right - row.second
            assertTrue("$said, row $index: $before and $after", abs(before - after) <= 2)
        }
    }

    private fun checkBadges(scale: Float) {
        place = Place.SETTINGS
        show(scale)
        for (number in listOf(1, 12, 99, 120)) {
            count = number
            new = number
            compose.waitForIdle()
            for (name in listOf("Songs", "Suggestions")) {
                assertBadgeWhole(name, "$number on $name at $scale")
            }
            picture("badge-$number-scale$scale")
        }
    }

    @Test fun noBadgeAtACornerIsCutAtFontScale1() = checkBadges(1f)

    @Test fun noBadgeAtACornerIsCutAtFontScale2() = checkBadges(2f)

    /** The bar's items lie in it side by side, and the one shown is a pill or a whole icon. */
    private fun check(names: List<String>, scale: Float, picture: String) {
        count = 120
        new = 2
        show(scale)
        val bar = compose.onNodeWithTag(PLACES_BAR_TAG).getBoundsInRoot()
        for (shown in Place.entries) {
            place = shown
            compose.waitForIdle()
            val bounds = names.map { compose.onNodeWithContentDescription(it).getBoundsInRoot() }
            assertTrue("inside on the left", bounds.first().left >= bar.left)
            assertTrue("inside on the right", bounds.last().right <= bar.right)
            for ((a, b) in bounds.zipWithNext()) {
                assertTrue("$a and $b overlap", a.right <= b.left + 1.dp)
            }
            picture("$picture-${shown.name.lowercase()}")
        }
    }

    private val english = listOf("Songs", "Suggestions", "Log", "Settings")
    private val german = listOf("Songs", "Vorschläge", "Log", "Einstellungen")
    private val spanish = listOf("Canciones", "Sugerencias", "Registro", "Ajustes")
    private val french = listOf("Morceaux", "Suggestions", "Journal", "Réglages")
    private val italian = listOf("Brani", "Suggerimenti", "Registro", "Impostazioni")
    private val dutch = listOf("Nummers", "Suggesties", "Logboek", "Instellingen")
    private val polish = listOf("Utwory", "Propozycje", "Dziennik", "Ustawienia")
    private val portuguese = listOf("Músicas", "Sugestões", "Registo", "Definições")
    private val romanian = listOf("Piese", "Sugestii", "Jurnal", "Setări")
    private val turkish = listOf("Şarkılar", "Öneriler", "Günlük", "Ayarlar")
    private val ukrainian = listOf("Пісні", "Пропозиції", "Журнал", "Налаштування")

    @Test fun inEnglishAtFontScale1() = check(english, 1f, "en")

    @Test fun inEnglishAtFontScale2() = check(english, 2f, "en-scale2")

    @Test
    @Config(qualifiers = "de-w412dp-h300dp-xhdpi")
    fun inGermanAtFontScale1() = check(german, 1f, "de")

    @Test
    @Config(qualifiers = "de-w412dp-h300dp-xhdpi")
    fun inGermanAtFontScale2() = check(german, 2f, "de-scale2")

    @Test
    @Config(qualifiers = "es-w412dp-h300dp-xhdpi")
    fun inSpanishAtFontScale1() = check(spanish, 1f, "es")

    @Test
    @Config(qualifiers = "es-w412dp-h300dp-xhdpi")
    fun inSpanishAtFontScale2() = check(spanish, 2f, "es-scale2")

    @Test
    @Config(qualifiers = "fr-w412dp-h300dp-xhdpi")
    fun inFrenchAtFontScale1() = check(french, 1f, "fr")

    @Test
    @Config(qualifiers = "fr-w412dp-h300dp-xhdpi")
    fun inFrenchAtFontScale2() = check(french, 2f, "fr-scale2")

    @Test
    @Config(qualifiers = "it-w412dp-h300dp-xhdpi")
    fun inItalianAtFontScale1() = check(italian, 1f, "it")

    @Test
    @Config(qualifiers = "it-w412dp-h300dp-xhdpi")
    fun inItalianAtFontScale2() = check(italian, 2f, "it-scale2")

    @Test
    @Config(qualifiers = "nl-w412dp-h300dp-xhdpi")
    fun inDutchAtFontScale1() = check(dutch, 1f, "nl")

    @Test
    @Config(qualifiers = "nl-w412dp-h300dp-xhdpi")
    fun inDutchAtFontScale2() = check(dutch, 2f, "nl-scale2")

    @Test
    @Config(qualifiers = "pl-w412dp-h300dp-xhdpi")
    fun inPolishAtFontScale1() = check(polish, 1f, "pl")

    @Test
    @Config(qualifiers = "pl-w412dp-h300dp-xhdpi")
    fun inPolishAtFontScale2() = check(polish, 2f, "pl-scale2")

    @Test
    @Config(qualifiers = "pt-w412dp-h300dp-xhdpi")
    fun inPortugueseAtFontScale1() = check(portuguese, 1f, "pt")

    @Test
    @Config(qualifiers = "pt-w412dp-h300dp-xhdpi")
    fun inPortugueseAtFontScale2() = check(portuguese, 2f, "pt-scale2")

    @Test
    @Config(qualifiers = "ro-w412dp-h300dp-xhdpi")
    fun inRomanianAtFontScale1() = check(romanian, 1f, "ro")

    @Test
    @Config(qualifiers = "ro-w412dp-h300dp-xhdpi")
    fun inRomanianAtFontScale2() = check(romanian, 2f, "ro-scale2")

    @Test
    @Config(qualifiers = "tr-w412dp-h300dp-xhdpi")
    fun inTurkishAtFontScale1() = check(turkish, 1f, "tr")

    @Test
    @Config(qualifiers = "tr-w412dp-h300dp-xhdpi")
    fun inTurkishAtFontScale2() = check(turkish, 2f, "tr-scale2")

    @Test
    @Config(qualifiers = "uk-w412dp-h300dp-xhdpi")
    fun inUkrainianAtFontScale1() = check(ukrainian, 1f, "uk")

    @Test
    @Config(qualifiers = "uk-w412dp-h300dp-xhdpi")
    fun inUkrainianAtFontScale2() = check(ukrainian, 2f, "uk-scale2")

    @Test
    @Config(qualifiers = "de-w320dp-h300dp-xhdpi")
    fun aNameWithoutRoomIsLeftOutWholeOnANarrowScreen() {
        place = Place.SETTINGS
        show(scale = 2f)
        assertEquals(48f, widthOf("Einstellungen").value, 1f)
        picture("de-narrow-scale2")
    }
}
