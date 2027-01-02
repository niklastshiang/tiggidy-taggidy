package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.CardColours
import ng.tshia.tiggidytaggidy.shell.parts.buttonLook
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.theme.LightColorScheme
import ng.tshia.tiggidytaggidy.shell.theme.LightTiggidyColors
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoRecalled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The row "BPM" and what leaving the song view writes of it (SPEC-tempo 4 to 6 and 11). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SongTempoTest {
    @get:Rule val compose = createComposeRule()

    private var row = TestRows.complete(1).copy(bpm = 120u)
    private val entry = Song(row.uri, "Music/", "file1.flac", "audio/flac", 1L, 1L)
    private val kept = mutableListOf<OwnersChoice>()
    private var recalled = TempoRecalled()
    private var settings = SettingsSnapshot()

    private val controller by lazy {
        SongController(
            scope = CoroutineScope(Dispatchers.Main.immediate),
            io = Dispatchers.Main.immediate,
            uri = row.uri,
            sources = SongSources({ row }, { entry }, { false }, { settings }),
            builder = SongStateBuilder(tempo = { _, _ -> recalled }) { _: Uri, _ -> Memory.New },
            covers =
                object : CoverSource {
                    override suspend fun cover(song: Song) = null
                },
            decode = { _, _ -> ImageBitmap(1, 1) },
            keep = { choice, _ -> kept += choice },
        )
    }

    private fun show() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) { SongRoute(controller, onBack = {}, onTop = true) }
        }
        compose.waitForIdle()
    }

    private fun leave() = compose.runOnIdle { controller.leave() }

    private fun button(said: String) = compose.onNodeWithContentDescription(said)

    private fun text(text: String) = compose.onNodeWithText(text)

    private fun lines(text: String): Int {
        val layouts = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
        val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
        // Whole: every line fits into the text's own box, and none is left out below it. (The
        // paragraph of a button is laid out wider than its text, which counts as overflow and moves
        // a centred line to the right, so the line's width is compared.)
        val one = layouts.single()
        assertFalse(text, one.didOverflowHeight)
        for (line in 0 until one.lineCount) {
            assertTrue(text, one.getLineRight(line) - one.getLineLeft(line) <= one.size.width)
        }
        return layouts.single().lineCount
    }

    @Test
    fun aValueThatFitsStandsAloneWithItsTwoButtons() {
        recalled = TempoRecalled(Heard.Measured(60.4))
        show()
        text("120").assertExists()
        button("Half: 60")
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(64.dp)
        button("Double: 240").assertIsEnabled()
        text("Measured: 60").assertDoesNotExist()
        text("Used when you leave").assertDoesNotExist()
        leave()
        assertEquals(emptyList<OwnersChoice>(), kept)
    }

    @Test
    fun aDeviationIsOfferedAndUseIsWrittenOnceWhenTheOwnerLeaves() {
        recalled = TempoRecalled(Heard.Measured(97.6))
        show()
        text("Measured: 98").assertExists()
        text("Use 98").assertHeightIsAtLeast(48.dp).performClick()
        text("98").assertExists()
        text("Used when you leave").assertExists()
        text("Measured: 98").assertDoesNotExist()
        assertEquals(emptyList<OwnersChoice>(), kept)
        leave()
        leave()
        assertEquals(listOf(OwnersChoice(bpm = 98u)), kept)
    }

    @Test
    fun doublingAndHalvingShowAtOnceAndAreWrittenOnLeaving() {
        show()
        button("Double: 240").performClick()
        text("240").assertExists()
        text("Used when you leave").assertExists()
        // 480 is above 400.
        button("Double: 480").assertIsNotEnabled()
        button("Half: 120").assertIsEnabled()
        leave()
        assertEquals(listOf(OwnersChoice(bpm = 240u)), kept)
    }

    @Test
    fun thereAndBackWritesNothingAnOddNumberToo() {
        row = row.copy(bpm = 75u)
        recalled = TempoRecalled(Heard.Measured(98.0))
        show()
        button("Half: 38").performClick()
        text("38").assertExists()
        // 19 is below 20.
        button("Half: 19").assertIsNotEnabled()
        button("Double: 75").performClick()
        text("75").assertExists()
        text("Used when you leave").assertDoesNotExist()
        text("Measured: 98").assertExists()
        leave()
        assertEquals(emptyList<OwnersChoice>(), kept)
    }

    @Test
    fun aValueTheFileGotInTheMeantimeIsNotWrittenAgain() {
        show()
        button("Double: 240").performClick()
        row = row.copy(bpm = 240u)
        compose.runOnIdle { controller.show(1080) }
        text("Used when you leave").assertDoesNotExist()
        leave()
        assertEquals(emptyList<OwnersChoice>(), kept)
    }

    @Test
    fun theTempoAndTheMarkAreOneChoice() {
        compose.runOnUiThread {
            controller.show(1080)
            controller.setExplicit(true)
            controller.setTempo(TempoChoice(98))
            controller.leave()
        }
        assertEquals(listOf(OwnersChoice(null, true, 98u)), kept)
    }

    @Test
    fun withoutAValueTheRowSaysWhyAndHasNoButtons() {
        row = row.copy(bpm = null)
        recalled = TempoRecalled(Heard.NoTempo)
        show()
        text("No tempo found").assertExists()
        // An outlined pill that says what the card says: the app tried and cannot add it.
        button("Missing. The app tried and cannot add it for this file.").assertExists()
        text("Cannot be added").assertExists()
        button("Half: 60").assertDoesNotExist()
        recalled = TempoRecalled(Heard.Unsupported)
        compose.runOnIdle { controller.show(1080) }
        text("This format cannot be measured").assertExists()
        recalled = TempoRecalled()
        compose.runOnIdle { controller.show(1080) }
        text("Missing").assertExists()
        button("Missing").assertExists()
    }

    @Test
    fun aValueTheFileHasStandsAlsoWhenNothingCouldBeMeasured() {
        recalled = TempoRecalled(Heard.Unsupported)
        show()
        text("120").assertExists()
        text("This format cannot be measured").assertDoesNotExist()
    }

    @Test
    fun aMeasurementThatIsNotInTheFileIsOffered() {
        // After "Undo change", or a field with text that is no number.
        row = row.copy(bpm = null)
        recalled = TempoRecalled(Heard.Measured(98.0))
        show()
        text("Missing").assertExists()
        text("Use 98").performClick()
        text("98").assertExists()
        leave()
        assertEquals(listOf(OwnersChoice(bpm = 98u)), kept)
    }

    @Test
    fun onTheAmberRowOfAGapTheOfferTakesTheRowsColours() {
        row = row.copy(bpm = null)
        recalled = TempoRecalled(Heard.Measured(98.0))
        show()
        val amber = CardColours(LightTiggidyColors.gapContainer, LightTiggidyColors.onGapContainer)
        val expected = buttonLook(ButtonWeight.LEVEL, LightColorScheme, amber).container
        val pixels = text("Use 98").captureToImage().toPixelMap()
        // Above the words, inside the round ends.
        val drawn = pixels[pixels.width / 2, 8]
        assertEquals(expected.red, drawn.red, 0.01f)
        assertEquals(expected.green, drawn.green, 0.01f)
        assertEquals(expected.blue, drawn.blue, 0.01f)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun withLargeLettersTheOfferStandsUnderTheMeasurement() {
        RuntimeEnvironment.setFontScale(2f)
        recalled = TempoRecalled(Heard.Measured(198.0))
        show()
        assertEquals(1, lines("Gemessen: 198"))
        val measured = text("Gemessen: 198").getUnclippedBoundsInRoot()
        val use = text("198 verwenden").getUnclippedBoundsInRoot()
        assertTrue("$measured, $use", use.top >= measured.bottom)
    }

    @Test
    fun offTheBarTheMissingValueIsNoGap() {
        row = row.copy(bpm = null)
        settings = SettingsSnapshot(barItems = BarItem.entries - BarItem.BPM)
        show()
        text("Missing").assertExists()
        text("Gap").assertDoesNotExist()
    }

    @Test
    fun aFileTheAppCannotWriteHasItsValueOnly() {
        row = row.copy(file = row.file.copy(codec = Codec.OTHER))
        recalled = TempoRecalled(Heard.Measured(98.0))
        show()
        text("120").assertExists()
        button("Half: 60").assertDoesNotExist()
        text("Use 98").assertDoesNotExist()
    }

    @Test
    fun theOwnersValueIsNotQuestionedUntilTheFileHasAnother() {
        val measured = Heard.Measured(98.0)
        assertNull(tempoView(150u, TempoRecalled(measured, 150u)).offer)
        // After an undo the old value is back: it is not the owner's.
        assertEquals(98, tempoView(120u, TempoRecalled(measured, 150u)).offer)
        assertEquals(98, tempoView(120u, TempoRecalled(measured)).offer)
        assertNull(tempoView(49u, TempoRecalled(measured)).offer)
        assertNull(tempoView(196u, TempoRecalled(measured)).offer)
        assertEquals(98, tempoView(null, TempoRecalled(measured)).offer)
        assertNull(tempoView(null, TempoRecalled(Heard.NoTempo)).offer)
    }

    @Test
    fun theButtonsStopAt20And400() {
        assertEquals(20, TempoChoice(40).halved()?.bpm)
        assertNull(TempoChoice(38).halved())
        assertEquals(400, TempoChoice(200).doubled()?.bpm)
        assertNull(TempoChoice(201).doubled())
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanTextsFit() {
        recalled = TempoRecalled(Heard.Measured(198.0))
        show()
        assertEquals(1, lines("Gemessen: 198"))
        assertEquals(1, lines("198 verwenden"))
        button("Halbieren: 60").performClick()
        // Beside the buttons the long line has two.
        assertTrue(lines("Wird verwendet, wenn du die Ansicht verlässt") <= 2)
    }

    @Test
    @Config(qualifiers = "de-w360dp-h2400dp-xhdpi")
    fun theGermanTextsOfAMissingValueFitOnANarrowPhone() {
        row = row.copy(bpm = null)
        recalled = TempoRecalled(Heard.Unsupported)
        show()
        assertTrue(lines("Dieses Format lässt sich nicht messen") <= 2)
    }

    @Test
    @Config(qualifiers = "de-w360dp-h2400dp-xhdpi")
    fun theGermanPillOfAValueTheAppCannotAddFitsOnOneLineAtDoubleTextSize() {
        RuntimeEnvironment.setFontScale(2f)
        row = row.copy(bpm = null)
        recalled = TempoRecalled(Heard.NoTempo)
        show()
        assertEquals(1, lines("Nicht ergänzbar"))
        button("Fehlt. Die App hat es versucht und kann es bei dieser Datei nicht ergänzen.")
            .assertExists()
        val dir = File("build/pictures/review-fix-f17").apply { mkdirs() }
        File(dir, "de-tempo-pill-scale2.png").outputStream().use {
            compose
                .onRoot()
                .captureToImage()
                .asAndroidBitmap()
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
