package ng.tshia.tiggidytaggidy.shell.settings

import android.text.format.Formatter
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SettingsScreenTest {
    @get:Rule val compose = createComposeRule()

    private val bar = mutableListOf<Pair<BarItem, Boolean>>()
    private val groupings = mutableListOf<Grouping>()
    private val qualities = mutableListOf<CoverQuality>()
    private val coloursChosen = mutableListOf<ColourSource>()
    private val existing = mutableListOf<Boolean>()
    private val checks = mutableListOf<Boolean>()
    private val intervals = mutableListOf<CheckInterval>()
    private var downloads = 0
    private var deletes = 0
    private var backs = 0
    private val fixed = mutableListOf<StepStatus>()

    private val requirements =
        listOf(
            StepStatus(SetupStep.READ_MEDIA_AUDIO, true, Fix.AppSettings),
            StepStatus(SetupStep.ACCESS_MEDIA_LOCATION, true, Fix.AppSettings),
            StepStatus(SetupStep.MANAGE_MEDIA, false, Fix.ManageMediaSettings),
            StepStatus(SetupStep.POST_NOTIFICATIONS, true, Fix.AppSettings),
            StepStatus(SetupStep.NETWORK, true, Fix.AppSettings),
            StepStatus(SetupStep.BATTERY, false, Fix.AppSettings),
        )

    private fun state(
        off: Set<BarItem> = setOf(BarItem.BPM),
        grouping: Grouping = Grouping.WEEK,
        coverQuality: CoverQuality = CoverQuality.NICE,
        colours: ColourSource = ColourSource.APP,
        checkLyrics: Boolean = false,
        consented: Boolean = true,
        onDisk: Boolean = true,
        models: List<ModelRow> =
            listOf(
                ModelRow(ModelGroup.ALIGNER, 356_188_273L, ModelCondition.Ready),
                ModelRow(ModelGroup.SEPARATION, 85_126_406L, ModelCondition.Missing),
            ),
    ) =
        SettingsState(
            bar = BarItem.entries.map { BarSwitch(it, it !in off) },
            grouping = grouping,
            coverQuality = coverQuality,
            colours = colours,
            workOnExisting = true,
            checkLyrics = checkLyrics,
            interval = CheckInterval.HOUR_1,
            models = models,
            modelsConsented = consented,
            modelBytes = 441_000_000L,
            modelsOnDisk = onDisk,
            requirements = requirements,
        )

    private fun show(state: SettingsState, dark: Boolean = false) {
        compose.setContent {
            TiggidyTheme(darkTheme = dark) {
                SettingsScreen(
                    state,
                    onBack = { backs++ },
                    onBar = { item, on -> bar += item to on },
                    onGrouping = { groupings += it },
                    onCoverQuality = { qualities += it },
                    onColours = { coloursChosen += it },
                    onWorkOnExisting = { existing += it },
                    onCheckLyrics = { checks += it },
                    onInterval = { intervals += it },
                    onDownload = { downloads++ },
                    onDeleteModels = { deletes++ },
                    onFix = { fixed += it },
                )
            }
        }
    }

    private fun size(bytes: Long) =
        Formatter.formatShortFileSize(RuntimeEnvironment.getApplication(), bytes)

    @Test
    fun theBarHasASwitchPerItemWithItsSubLine() {
        show(state())
        compose.onNodeWithText("Settings").assertExists()
        compose.onNodeWithText("Your bar").assertExists()
        compose
            .onNodeWithText("What a song needs to count as done", substring = true)
            .assertExists()
        for (name in
            listOf(
                "Title",
                "Artist",
                "Album",
                "Year",
                "Track number",
                "Cover",
                "Subgenre",
                "Mood",
                "BPM",
                "Synced lyrics",
                "Quality",
            )) {
            compose.onNodeWithText(name).assertExists()
        }
        compose.onAllNodesWithText("Shown only; the app cannot fill it yet").assertCountEquals(7)
        compose.onNodeWithText("Square, 600 px or more · shown only").assertExists()
        compose.onNodeWithText("More exact than “Electronic” · shown only").assertExists()
        compose.onNodeWithText("Looked up, or timed on the phone").assertExists()
        compose.onNodeWithText("Low quality does not meet the bar").assertExists()
    }

    @Test
    fun aSwitchIsOnOrOffAndTurningItIsReported() {
        show(state())
        compose.onNodeWithText("Mood").assertIsOn()
        compose.onNodeWithText("BPM").assertIsOff()
        compose.onNodeWithText("BPM").performClick()
        compose.onNodeWithText("Mood").performClick()
        assertEquals(listOf(BarItem.BPM to true, BarItem.MOOD to false), bar)
    }

    @Test
    fun theGroupingIsAConnectedGroupWithTheChosenOneOn() {
        show(state(grouping = Grouping.DAY))
        compose.onNodeWithText("Group new songs by").assertExists()
        compose.onNodeWithText("Day").assertIsOn()
        compose.onNodeWithText("Week").assertIsOff()
        compose.onNodeWithText("Month").performClick()
        compose.onNodeWithText("Week").performClick()
        assertEquals(listOf(Grouping.MONTH, Grouping.WEEK), groupings)
    }

    @Test
    fun theCoverQualityIsAConnectedGroupWithNamesAndSizes() {
        show(state(coverQuality = CoverQuality.SHARP))
        compose.onNodeWithText("Cover quality").assertExists()
        compose.onNodeWithText("Sharp").assertIsOn()
        compose.onNodeWithText("Quite nice").assertIsOff()
        compose.onNodeWithText("Epic").assertIsOff()
        compose.onNodeWithText("600 × 600").assertExists()
        compose.onNodeWithText("800 × 800").assertExists()
        compose.onNodeWithText("1000 × 1000").assertExists()
        compose.onNodeWithText("Epic").performClick()
        compose.onNodeWithText("Sharp").performClick()
        compose.onNodeWithText("Quite nice").performClick()
        assertEquals(listOf(CoverQuality.EPIC, CoverQuality.NICE), qualities)
    }

    @Test
    fun theCoverSwitchsSubLineFollowsTheChosenSize() {
        show(state(coverQuality = CoverQuality.EPIC))
        compose.onNodeWithText("Square, 1000 px or more · shown only").assertExists()
    }

    @Test
    fun choosingTheChosenGroupingAgainChangesNothing() {
        show(state(grouping = Grouping.WEEK))
        compose.onNodeWithText("Week").performClick()
        assertEquals(emptyList<Grouping>(), groupings)
    }

    private val swatches =
        listOf(
            "Violet" to ColourSource.APP,
            "Blue" to ColourSource.BLUE,
            "Teal" to ColourSource.TEAL,
            "Green" to ColourSource.GREEN,
            "Orange" to ColourSource.ORANGE,
            "Graphite" to ColourSource.GRAPHITE,
        )

    @Test
    fun theColoursAreSixSwatchesAndMaterialYouWithTheChosenOneSelected() {
        show(state(colours = ColourSource.BLUE))
        compose.onNodeWithText("Colours").assertExists()
        for ((name, source) in swatches) {
            val node = compose.onNodeWithContentDescription(name)
            if (source == ColourSource.BLUE) node.assertIsSelected() else node.assertIsNotSelected()
        }
        compose.onNodeWithText("Material You").assertIsNotSelected()
    }

    @Test
    fun aTapOnASwatchChoosesItAndTheChosenOneChangesNothing() {
        show(state(colours = ColourSource.APP))
        compose.onNodeWithContentDescription("Violet").performClick()
        assertEquals(emptyList<ColourSource>(), coloursChosen)
        for ((name, _) in swatches.drop(1)) compose
            .onNodeWithContentDescription(name)
            .performClick()
        assertEquals(swatches.drop(1).map { it.second }, coloursChosen)
    }

    @Test
    fun materialYouIsItsOwnOptionAndTheSwatchesThenShowNoSelection() {
        show(state(colours = ColourSource.MATERIAL_YOU))
        compose.onNodeWithText("Material You").assertIsSelected()
        for ((name, _) in swatches) compose.onNodeWithContentDescription(name).assertIsNotSelected()
        compose.onNodeWithText("Material You").performClick()
        assertEquals(emptyList<ColourSource>(), coloursChosen)
        compose.onNodeWithContentDescription("Teal").performClick()
        assertEquals(listOf(ColourSource.TEAL), coloursChosen)
    }

    @Test
    fun aTapOnMaterialYouChoosesIt() {
        show(state(colours = ColourSource.GREEN))
        compose.onNodeWithText("Material You").performClick()
        assertEquals(listOf(ColourSource.MATERIAL_YOU), coloursChosen)
    }

    @Test
    fun alsoWorkOnExistingSongsIsASwitch() {
        show(state())
        compose.onNodeWithText("New songs always come first.").assertExists()
        compose.onNodeWithText("Also work on existing songs").assertIsOn()
        compose.onNodeWithText("Also work on existing songs").performClick()
        assertEquals(listOf(false), existing)
    }

    @Test
    fun checkingLyricsFromLrclibIsAnOffSwitchInTheWorkSection() {
        show(state())
        compose.onNodeWithText("Check lyrics from LRCLIB on the phone").assertIsOff()
        compose.onNodeWithText("About 10 minutes per song, only while charging").assertExists()
        compose.onNodeWithText("Check lyrics from LRCLIB on the phone").performClick()
        assertEquals(listOf(true), checks)
    }

    @Test
    fun theLyricsCheckSwitchShowsItsState() {
        show(state(checkLyrics = true))
        compose.onNodeWithText("Check lyrics from LRCLIB on the phone").assertIsOn()
    }

    @Test
    fun theIntervalSliderShowsItsValueAndReportsTheReleasedStep() {
        show(state())
        compose.onNodeWithText("Check for new songs every").assertExists()
        compose.onAllNodesWithText("1 h").assertCountEquals(1)
        compose.onNodeWithText("15 min").assertExists()
        compose.onNodeWithText("1 week").assertExists()
        compose.onNodeWithContentDescription("Check for new songs every").performSemanticsAction(
            SemanticsActions.SetProgress,
        ) {
            it(2f)
        }
        compose.waitForIdle()
        assertEquals(CheckInterval.HOUR_4, intervals.lastOrNull())
        compose.onAllNodesWithText("4 h").assertCountEquals(1)
    }

    @Test
    fun theIntervalSliderCoversAllSixStepsWithALabelEach() {
        show(state())
        val labels = listOf("15 min", "1 h", "4 h", "12 h", "1 day", "1 week")
        labels.forEachIndexed { step, label ->
            compose
                .onNodeWithContentDescription("Check for new songs every")
                .performSemanticsAction(
                    SemanticsActions.SetProgress,
                ) {
                    it(step.toFloat())
                }
            compose.waitForIdle()
            assertEquals(CheckInterval.entries[step], intervals.lastOrNull())
            compose
                .onAllNodesWithText(label)
                .assertCountEquals(if (step == 0 || step == 5) 2 else 1)
        }
    }

    @Test
    fun theModelsShowSizeAndStateWithTheRightButton() {
        show(state())
        compose.onNodeWithText("Lyrics models").assertExists()
        compose.onNodeWithText("Aligner (MMS)").assertExists()
        compose.onNodeWithText("Vocal separation (Demucs)").assertExists()
        compose.onNodeWithText("${size(356_188_273L)} · Ready").assertExists()
        compose.onNodeWithText("${size(85_126_406L)} · Not downloaded").assertExists()
        compose.onNodeWithText("Delete models").performClick()
        compose.onNodeWithText("Download").performClick()
        assertEquals(1, deletes)
        assertEquals(1, downloads)
    }

    @Test
    fun oneDeleteButtonBelowTheRowsAndNoneInTheRows() {
        val ready =
            listOf(
                ModelRow(ModelGroup.ALIGNER, 356_188_273L, ModelCondition.Ready),
                ModelRow(ModelGroup.SEPARATION, 85_126_406L, ModelCondition.Ready),
            )
        show(state(models = ready))
        compose.onAllNodesWithText("Delete").assertCountEquals(0)
        compose.onAllNodesWithText("Download").assertCountEquals(0)
        compose.onAllNodesWithText("Delete models").assertCountEquals(1)
        compose.onNodeWithText("Delete models").performClick()
        assertEquals(1, deletes)
    }

    @Test
    fun theDeleteButtonIsOnlyThereWhenAModelFileExists() {
        show(
            state(
                onDisk = false,
                models = state().models.map { it.copy(condition = ModelCondition.Missing) },
            ),
        )
        compose.onAllNodesWithText("Delete models").assertCountEquals(0)
        compose.onAllNodesWithText("Download").assertCountEquals(2)
    }

    @Test
    fun withoutConsentDownloadAsksFirstAndCancelAsksNothingMore() {
        show(state(consented = false))
        compose.onNodeWithText("Download").performClick()
        compose.onNodeWithText("Download the lyrics models?").assertExists()
        compose
            .onNodeWithText("${size(441_000_000L)}, over Wi-Fi only.", substring = true)
            .assertExists()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(0, downloads)
        compose.onAllNodesWithText("Download the lyrics models?").assertCountEquals(0)
    }

    @Test
    fun withoutConsentTheDialogsDownloadStartsTheDownload() {
        show(state(consented = false))
        compose.onNodeWithText("Download").performClick()
        compose.onAllNodesWithText("Download").assertCountEquals(2)
        compose.onAllNodesWithText("Download")[1].performClick()
        assertEquals(1, downloads)
        compose.onAllNodesWithText("Download the lyrics models?").assertCountEquals(0)
    }

    @Test
    fun everyKindOfModelStateHasItsWords() {
        val models =
            listOf(
                ModelRow(
                    ModelGroup.ALIGNER,
                    356_000_000L,
                    ModelCondition.Partial(100_000_000L, 356_000_000L),
                ),
                ModelRow(
                    ModelGroup.SEPARATION,
                    85_000_000L,
                    ModelCondition.Failed("hash mismatch"),
                ),
            )
        show(state(models = models))
        compose
            .onNodeWithText(
                "${size(356_000_000L)} · ${size(100_000_000L)} of ${size(356_000_000L)} downloaded",
            )
            .assertExists()
        compose.onNodeWithText("${size(85_000_000L)} · Failed: hash mismatch").assertExists()
    }

    @Test
    fun aModelThatWaitsForWifiSaysSo() {
        val waiting = listOf(ModelRow(ModelGroup.ALIGNER, 1_000_000L, ModelCondition.Waiting))
        show(state(models = waiting))
        compose.onNodeWithText("${size(1_000_000L)} · Waiting for Wi-Fi").assertExists()
    }

    @Test
    fun theRequirementsShowTheirStateAndFixOnlyTheMissingOnes() {
        show(state())
        compose.onNodeWithText("Setup").assertExists()
        compose.onNodeWithText("Music access").assertExists()
        compose.onNodeWithText("Media management").assertExists()
        compose.onNodeWithText("Battery").assertExists()
        compose.onNodeWithText("Switched off").assertExists()
        compose.onNodeWithText("Battery: Optimised").assertExists()
        compose.onAllNodesWithText("Fix").assertCountEquals(2)
        compose.onAllNodesWithContentDescription("Done").assertCountEquals(4)
        compose.onAllNodesWithText("Fix")[1].performClick()
        assertEquals(listOf(SetupStep.BATTERY), fixed.map { it.step })
    }

    @Test
    fun backGoesBack() {
        show(state(), dark = true)
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h3200dp-xhdpi")
    fun theGermanSettingsSpeakGerman() {
        show(state(consented = false))
        compose.onNodeWithText("Einstellungen").assertExists()
        compose.onNodeWithText("Deine Messlatte").assertExists()
        compose.onNodeWithText("Titel").assertExists()
        compose.onNodeWithText("Synchronisierte Songtexte").assertExists()
        compose.onNodeWithText("Neue Songs gruppieren nach").assertExists()
        compose.onNodeWithText("Woche").assertExists()
        compose.onNodeWithText("Farben").assertExists()
        for (name in listOf("Violett", "Blau", "Türkis", "Grün", "Orange", "Graphit")) {
            compose.onNodeWithContentDescription(name).assertExists()
        }
        compose.onNodeWithText("Material You").assertExists()
        compose.onNodeWithText("Auch vorhandene Songs bearbeiten").assertExists()
        compose.onNodeWithText("Songtexte von LRCLIB am Handy prüfen").assertExists()
        compose.onNodeWithText("Etwa 10 Minuten pro Song, nur am Ladekabel").assertExists()
        compose.onNodeWithText("Nach neuen Songs suchen alle").assertExists()
        compose.onAllNodesWithText("1 Std.").assertCountEquals(1)
        compose.onNodeWithText("Songtext-Modelle").assertExists()
        compose.onNodeWithText("${size(356_188_273L)} · Bereit").assertExists()
        compose.onNodeWithText("Modelle löschen").assertExists()
        compose.onNodeWithText("Einrichtung").assertExists()
        compose.onNodeWithText("Akku").assertExists()
        compose.onAllNodesWithText("Beheben").assertCountEquals(2)
        compose.onAllNodesWithText("Fix").assertCountEquals(0)
    }
}
