package ng.tshia.tiggidytaggidy.shell.setup

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The bar step's screen (SPEC-setup-bar 1; app-shell-127): fifteen rows, each with its label, its
 * line and a switch, the note, the hint while everything is off, Continue and no Skip. English and
 * German; the rows' texts of the settings are read from their own strings (one text, one key).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class SetupBarStepScreenTest {
    @get:Rule val compose = createComposeRule()

    private val app
        get() = RuntimeEnvironment.getApplication()

    private val selected = mutableListOf<Pair<BarItem, Boolean>>()
    private val improved = mutableListOf<Boolean>()
    private var confirmed = 0
    private var advanced = 0

    private fun show(
        bar: BarChoice = BarChoice(BarItem.entries.toSet(), improve = true),
        notSaved: Boolean = false,
        fontScale: Float = 1f,
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TiggidyTheme(darkTheme = false) {
                    SetupStepScreen(
                        stepState(SetupStep.BAR),
                        onFix = {},
                        onAdvance = { advanced++ },
                        bar = bar,
                        onSelectBar = { item, on -> selected += item to on },
                        onSelectCoverImprove = { improved += it },
                        onConfirmBar = { confirmed++ },
                        barNotSaved = notSaved,
                    )
                }
            }
        }
    }

    private fun s(id: Int) = app.getString(id)

    /** The fifteen rows: the label and the line under it, in the order of the step. */
    private fun rows(): List<Pair<String, String>> =
        listOf(
            "Title" to s(R.string.settings_sub_title),
            "Artist" to s(R.string.settings_sub_artist),
            "Album" to "Looks up a missing album.",
            "Album artist" to s(R.string.settings_sub_album_artist),
            "Year" to "Looks up a missing year.",
            "Track number" to "Looks up a missing track number.",
            "Disc number" to s(R.string.settings_sub_disc),
            s(R.string.settings_cover_fill) to s(R.string.settings_cover_fill_sub),
            s(R.string.settings_cover_improve) to s(R.string.settings_cover_improve_sub),
            "Subgenre" to s(R.string.settings_sub_subgenre),
            "Mood" to "Hears a song’s moods. Needs a model download.",
            "BPM" to s(R.string.settings_sub_bpm),
            "Loudness" to s(R.string.settings_sub_loudness),
            "Synced lyrics" to
                "Finds lyrics with timing, or times them on the phone. Needs a model download.",
            "Quality" to "Marks songs of low quality.",
        )

    private val isSwitch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)

    private fun row(label: String) = compose.onNode(isSwitch and hasText(label))

    @Test
    fun theStepAsksTheQuestionAndShowsItsPlaceAndItsText() {
        show()
        compose.onNodeWithText("What does a song need to get on your stage?").assertExists()
        compose.onNodeWithText("Step 4 of 10").assertExists()
        compose
            .onNodeWithText(
                "Choose what a song needs to meet the bar. What you switch off is neither checked nor worked on.",
            )
            .assertExists()
    }

    @Test
    fun fifteenSwitchesAllOnEachWithItsLabelAndItsLine() {
        show()
        compose.onAllNodes(isSwitch).assertCountEquals(15)
        for ((label, line) in rows()) {
            row(label).performScrollTo().assertIsOn()
            compose.onNode(hasText(line)).assertExists()
        }
    }

    @Test
    fun theItemsOfReleaseTenAreOffUntilTheyAreChosen() {
        show(BarChoice.DEFAULT)
        for (label in listOf("Album artist", "Disc number", "Loudness")) {
            row(label).performScrollTo().assertIsOff()
        }
        row("Album").performScrollTo().assertIsOn()
    }

    @Test
    fun theCoverHasTwoRowsAndNoRowCalledJustCover() {
        show()
        compose.onNode(isSwitch and hasText("Fill in missing covers")).assertExists()
        compose.onNode(isSwitch and hasText("Improve existing covers")).assertExists()
        compose.onAllNodes(isSwitch and hasText("Cover")).assertCountEquals(0)
    }

    @Test
    fun aTapOnARowReportsItsItemAndTheNewValueAndStoresNothingItself() {
        show()
        for ((label, _) in rows()) row(label).performScrollTo().performClick()
        val items =
            listOf(
                BarItem.TITLE,
                BarItem.ARTIST,
                BarItem.ALBUM,
                BarItem.ALBUM_ARTIST,
                BarItem.YEAR,
                BarItem.TRACK_NUMBER,
                BarItem.DISC_NUMBER,
                BarItem.COVER,
                BarItem.SUBGENRE,
                BarItem.MOOD,
                BarItem.BPM,
                BarItem.LOUDNESS,
                BarItem.SYNCED_LYRICS,
                BarItem.QUALITY,
            )
        assertEquals(items.map { it to false }, selected)
        assertEquals(listOf(false), improved)
        assertEquals(0, confirmed)
        assertEquals(0, advanced)
    }

    @Test
    fun anOffSwitchShowsOffAndTapsTurnItOn() {
        show(BarChoice(BarItem.entries.toSet() - BarItem.MOOD, improve = false))
        row("Mood").performScrollTo().assertIsOff().performClick()
        assertEquals(listOf(BarItem.MOOD to true), selected)
        row("Improve existing covers").performScrollTo().assertIsOff().performClick()
        assertEquals(listOf(true), improved)
        row("Fill in missing covers").performScrollTo().assertIsOn()
    }

    @Test
    fun theHintAppearsExactlyWhenAllAreOff() {
        val nothing = "With everything switched off the app has the night off and does nothing."
        show()
        compose.onAllNodesWithText(nothing).assertCountEquals(0)
    }

    @Test
    fun theHintShowsWhenAllAreOffAndContinueStaysAllowed() {
        show(BarChoice(emptySet(), improve = false))
        compose
            .onNodeWithText(
                "With everything switched off the app has the night off and does nothing.",
            )
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("Continue").performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun fillOffWithImproveOnIsNotEverythingOff() {
        show(BarChoice(emptySet(), improve = true))
        compose
            .onAllNodesWithText(
                "With everything switched off the app has the night off and does nothing.",
            )
            .assertCountEquals(0)
    }

    @Test
    fun oneSwitchOnIsNotEverythingOff() {
        show(BarChoice(setOf(BarItem.QUALITY), improve = false))
        compose
            .onAllNodesWithText(
                "With everything switched off the app has the night off and does nothing.",
            )
            .assertCountEquals(0)
    }

    @Test
    fun theNoteSaysTheChoiceCanBeChangedLater() {
        show()
        compose
            .onNodeWithText("You can change this later in the settings, under “Your bar”.")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun continueConfirmsAndThereIsNoSkip() {
        show()
        compose.onAllNodesWithText("Skip").assertCountEquals(0)
        compose.onNodeWithText("Continue").performClick()
        assertEquals(1, confirmed)
        assertEquals(0, advanced)
    }

    @Test
    fun aChoiceThatCouldNotBeSavedIsToldAndTheStepStays() {
        show(notSaved = true)
        compose
            .onNodeWithText("The choice could not be saved. Please try again.")
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText("Continue").assertIsDisplayed()
    }

    @Test
    fun withoutAFailureThereIsNoSuchNote() {
        show()
        compose
            .onAllNodesWithText("The choice could not be saved. Please try again.")
            .assertCountEquals(0)
    }

    @Test
    fun eachRowIsAtLeast48DpHigh() {
        show()
        for ((label, _) in rows()) row(label).performScrollTo().assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun atFontScale2EveryRowCanBeReachedAndContinueStaysOnScreen() {
        show(fontScale = 2f)
        for ((label, line) in rows()) {
            row(label).performScrollTo().assertIsDisplayed()
            compose.onNode(hasText(line)).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("Continue").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun theStepSpeaksGerman() {
        show()
        compose.onNodeWithText("Was braucht ein Song, um bei dir aufzutreten?").assertExists()
        compose.onNodeWithText("Schritt 4 von 10").assertExists()
        compose
            .onNodeWithText(
                "Wähle, was ein Song haben muss, um die Messlatte zu erfüllen. Was du ausschaltest, wird weder geprüft noch bearbeitet.",
            )
            .assertExists()
        compose.onAllNodes(isSwitch).assertCountEquals(15)
        for (label in
            listOf(
                "Titel",
                "Interpret",
                "Album",
                "Jahr",
                "Titelnummer",
                "Fehlende Cover ergänzen",
                "Vorhandene Cover verbessern",
                "Subgenre",
                "Stimmung",
                "BPM",
                "Synchronisierte Songtexte",
                "Qualität",
            )) {
            row(label).performScrollTo().assertIsOn()
        }
        for (line in
            listOf(
                "Sucht ein fehlendes Album.",
                "Sucht ein fehlendes Jahr.",
                "Sucht eine fehlende Titelnummer.",
                "Hört die Stimmungen eines Songs. Dafür müssen Modelle heruntergeladen werden.",
                "Sucht Songtexte mit Zeiten oder taktet sie auf dem Handy selbst. Dafür müssen Modelle heruntergeladen werden.",
                "Markiert Songs von niedriger Qualität.",
                "Das kannst du später in den Einstellungen unter „Deine Messlatte“ ändern.",
            )) {
            compose.onNodeWithText(line).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("Weiter").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun theGermanHintAndTheGermanFailureNote() {
        show(BarChoice(emptySet(), improve = false), notSaved = true)
        compose
            .onNodeWithText("Ist alles ausgeschaltet, hat die App frei und tut nichts.")
            .performScrollTo()
            .assertIsDisplayed()
        compose
            .onNodeWithText("Die Wahl ließ sich nicht speichern. Bitte versuche es noch einmal.")
            .performScrollTo()
            .assertIsDisplayed()
    }
}
