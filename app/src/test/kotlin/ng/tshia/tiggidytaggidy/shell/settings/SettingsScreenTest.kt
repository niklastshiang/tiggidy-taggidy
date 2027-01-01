package ng.tshia.tiggidytaggidy.shell.settings

import android.text.format.Formatter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.DOWNLOAD_BAR
import ng.tshia.tiggidytaggidy.shell.parts.DownloadShare
import ng.tshia.tiggidytaggidy.shell.parts.assertWeight
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TextThickness
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3600dp-xhdpi")
class SettingsScreenTest {
    @get:Rule val compose = createComposeRule()

    private val bar = mutableListOf<Pair<BarItem, Boolean>>()
    private val groupings = mutableListOf<Grouping>()
    private val qualities = mutableListOf<CoverQuality>()
    private val coloursChosen = mutableListOf<ColourSource>()
    private val blocksChosen = mutableListOf<Int>()
    private val existing = mutableListOf<Boolean>()
    private val coverFills = mutableListOf<Boolean>()
    private val coverImproves = mutableListOf<Boolean>()
    private val coverShrinks = mutableListOf<Boolean>()
    private val coverLimits = mutableListOf<CoverLimit>()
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
        coverFill: Boolean = true,
        coverImprove: Boolean = true,
        colours: ColourSource = ColourSource.ORIGINAL,
        colourBlock: Int = ColourBlocks.VIOLET,
        checkLyrics: Boolean = false,
        consented: Boolean = true,
        onDisk: Boolean = true,
        models: List<ModelRow> =
            listOf(
                ModelRow(ModelGroup.ALIGNER, 356_188_273L, ModelCondition.Ready),
                ModelRow(ModelGroup.SEPARATION, 26_146_702L, ModelCondition.Missing),
            ),
    ) =
        SettingsState(
            bar = BarItem.entries.map { BarSwitch(it, it !in off) },
            grouping = grouping,
            coverQuality = coverQuality,
            coverFill = coverFill,
            coverImprove = coverImprove,
            colours = colours,
            colourBlock = colourBlock,
            workOnExisting = true,
            checkLyrics = checkLyrics,
            interval = CheckInterval.HOUR_1,
            models = models,
            modelsConsented = consented,
            modelBytes = 441_000_000L,
            modelsOnDisk = onDisk,
            requirements = requirements,
        )

    private var undoDeletes = 0
    private var licences = 0
    private var cleanUps = 0

    private fun show(state: SettingsState, dark: Boolean = false) = showChanging(dark) { state }

    private fun showChanging(dark: Boolean = false, state: () -> SettingsState) {
        compose.setContent {
            TiggidyTheme(darkTheme = dark) {
                SettingsScreen(
                    state(),
                    onBack = { backs++ },
                    onBar = { item, on -> bar += item to on },
                    onCoverFill = { coverFills += it },
                    onCoverImprove = { coverImproves += it },
                    onCoverShrink = { coverShrinks += it },
                    onCoverLimit = { coverLimits += it },
                    onGrouping = { groupings += it },
                    onCoverQuality = { qualities += it },
                    onColours = { coloursChosen += it },
                    onColourBlock = { blocksChosen += it },
                    onWorkOnExisting = { existing += it },
                    onCheckLyrics = { checks += it },
                    onInterval = { intervals += it },
                    onDownload = { downloads++ },
                    onDeleteModels = { deletes++ },
                    onFix = { fixed += it },
                    onDeleteUndo = { undoDeletes++ },
                    onLicences = { licences++ },
                    onCleanUp = { cleanUps++ },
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
        compose.onNodeWithText("What a song needs to meet the bar", substring = true).assertExists()
        for (name in
            listOf(
                "Title",
                "Artist",
                "Album",
                "Year",
                "Track number",
                "Fill in missing covers",
                "Improve existing covers",
                "Subgenre",
                "Mood",
                "BPM",
                "Synced lyrics",
                "Quality",
            )) {
            compose.onNodeWithText(name).assertExists()
        }
        // What the app fills since release 3 says so (drawing `release3/Settings.dc.html`).
        compose.onAllNodesWithText("The app can fill it when it is empty").assertCountEquals(2)
        compose
            .onNodeWithText(
                "Filled when empty. Cut from it: “(Official Video)”, “[HD]” and the artist at the front.",
            )
            .assertExists()
        compose.onNodeWithText("Filled when empty. A trailing “ - Topic” is cut.").assertExists()
        compose
            .onNodeWithText("The app can fill it when it is empty: the album’s year")
            .assertExists()
        // Since release 5 the app fills the subgenre and the mood too (drawing `Settings.dc.html`).
        compose
            .onNodeWithText(
                "Measured while charging, when it is empty or a range such as “120–130”.",
            )
            .assertExists()
        compose.onNodeWithText("Heard while charging, when it is empty").assertExists()
        compose.onAllNodesWithText("Shown only", substring = true).assertCountEquals(0)
        compose
            .onNodeWithText(
                "Finds a cover for a song that has none, maybe one from another release of the album.",
            )
            .assertExists()
        compose
            .onNodeWithText(
                "From MusicBrainz, else heard while charging. A broad genre such as “Electronic” is replaced.",
            )
            .assertExists()
        compose.onNodeWithText("Looked up, or timed on the phone").assertExists()
        compose.onNodeWithText("Low quality does not meet the bar").assertExists()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h3600dp-xhdpi")
    fun theSubLinesOfSubgenreMoodAndBpmSayWhatTheAppFillsInGerman() {
        show(state())
        compose
            .onNodeWithText(
                "Von MusicBrainz, sonst am Ladegerät gehört. Ein grobes Genre wie „Electronic“ wird ersetzt.",
            )
            .assertExists()
        compose.onNodeWithText("Am Ladegerät gehört, wenn sie fehlt").assertExists()
        compose
            .onNodeWithText(
                "Am Ladegerät gemessen, wenn sie fehlt oder ein Bereich wie „120–130“ ist.",
            )
            .assertExists()
        compose.onNodeWithText("Die App, ihre Bibliotheken und die Modelle").assertExists()
    }

    @Test
    fun aRowOpensTheCleanUpOfTheLyrics() {
        show(state())
        compose.onNodeWithText("Lyrics").assertExists()
        compose.onNodeWithText("Clean up lyrics").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, cleanUps)
        assertEquals(0, licences)
    }

    @Test
    fun theLastRowOpensTheLicences() {
        show(state())
        compose.onNodeWithText("About").assertExists()
        compose
            .onNodeWithText("The app, its libraries and the models")
            .performScrollTo()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, licences)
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
        show(state(coverQuality = CoverQuality.HUGE))
        compose.onNodeWithText("Cover quality").assertExists()
        compose.onNodeWithText("Huge").assertIsOn()
        compose.onNodeWithText("Quite nice").assertIsOff()
        compose.onNodeWithText("Okay").assertIsOff()
        compose.onNodeWithText("Sharp").assertDoesNotExist()
        compose.onNodeWithText("500 × 500").assertExists()
        compose.onNodeWithText("600 × 600").assertDoesNotExist()
        compose.onNodeWithText("800 × 800").assertExists()
        compose.onNodeWithText("1000 × 1000").assertExists()
        compose.onNodeWithText("Huge").performClick()
        compose.onNodeWithText("Quite nice").performClick()
        compose.onNodeWithText("Okay").performClick()
        assertEquals(listOf(CoverQuality.NICE, CoverQuality.OKAY), qualities)
    }

    @Test
    fun theCoverHasTwoSwitchesOfItsOwnAndNoSingleOne() {
        show(state(coverFill = true, coverImprove = false))
        compose.onNodeWithText("Fill in missing covers").assertIsOn()
        compose.onNodeWithText("Improve existing covers").assertIsOff()
        compose
            .onNodeWithText(
                "Finds a cover for a song that has none, maybe one from another release of the album.",
            )
            .assertExists()
        compose
            .onNodeWithText(
                "Replaces a cover that is too small, not square or from another release.",
            )
            .assertExists()
        compose.onAllNodes(isToggleable() and hasText("Cover")).assertCountEquals(0)
        compose.onNodeWithText("Fill in missing covers").performClick()
        compose.onNodeWithText("Improve existing covers").performClick()
        assertEquals(listOf(false), coverFills)
        assertEquals(listOf(true), coverImproves)
        assertEquals(
            "the cover never reaches the single switch",
            emptyList<Pair<BarItem, Boolean>>(),
            bar,
        )
    }

    @Test
    fun largeCoversAreMadeSmallerOnlyOnceTheOwnerTurnsItOn() {
        val state = mutableStateOf(state())
        showChanging { state.value }
        compose.onNodeWithText("Make large covers smaller").assertIsOff()
        for (size in listOf("1200 px", "1500 px", "2000 px")) {
            compose.onNodeWithText(size).assertIsNotEnabled()
        }
        compose.onNodeWithText("Make large covers smaller").performClick()
        assertEquals(listOf(true), coverShrinks)
        state.value = state().copy(coverShrink = true)
        compose.onNodeWithText("Make large covers smaller").assertIsOn()
        compose.onNodeWithText("1200 px").assertIsOn()
        compose.onNodeWithText("2000 px").performClick()
        assertEquals(listOf(CoverLimit.PX_2000), coverLimits)
    }

    @Test
    fun theQualityButtonsAreDisabledWithANoteWhileImproveIsOff() {
        show(state(coverImprove = false))
        for (name in listOf("Okay", "Quite nice", "Huge")) {
            compose.onNodeWithText(name).assertIsNotEnabled()
        }
        compose.onNodeWithText("Used while “Improve existing covers” is on.").assertExists()
        compose.onNodeWithText("Huge").performClick()
        assertEquals(emptyList<CoverQuality>(), qualities)
    }

    @Test
    fun theQualityButtonsWorkAndNeedNoNoteWhileImproveIsOn() {
        show(state(coverImprove = true))
        for (name in listOf("Okay", "Quite nice", "Huge")) {
            compose.onNodeWithText(name).assertIsEnabled()
        }
        compose.onNodeWithText("Used while “Improve existing covers” is on.").assertDoesNotExist()
    }

    @Test
    fun choosingTheChosenGroupingAgainChangesNothing() {
        show(state(grouping = Grouping.WEEK))
        compose.onNodeWithText("Week").performClick()
        assertEquals(emptyList<Grouping>(), groupings)
    }

    private val blockNames =
        listOf(
            "Red",
            "Orange",
            "Amber",
            "Olive",
            "Green",
            "Mint",
            "Teal",
            "Cyan",
            "Blue",
            "Violet",
            "Purple",
            "Pink",
        )

    private fun pick(block: Int, description: String = "Own colour") =
        compose.onNodeWithContentDescription(description).performSemanticsAction(
            SemanticsActions.SetProgress,
        ) {
            val _ = it(block.toFloat())
        }

    @Test
    fun theColoursAreThreeConnectedButtonsWithTheChosenOneOn() {
        show(state(colours = ColourSource.MATERIAL_YOU))
        compose.onNodeWithText("Colours").assertExists()
        compose.onNodeWithText("Original").assertIsOff()
        compose.onNodeWithText("Material You").assertIsOn()
        compose.onNodeWithText("Own colour").assertIsOff()
    }

    @Test
    fun aTapOnAButtonChoosesItAndTheChosenOneChangesNothing() {
        show(state(colours = ColourSource.ORIGINAL))
        compose.onNodeWithText("Original").performClick()
        assertEquals(emptyList<ColourSource>(), coloursChosen)
        compose.onNodeWithText("Material You").performClick()
        compose.onNodeWithText("Own colour").performClick()
        assertEquals(listOf(ColourSource.MATERIAL_YOU, ColourSource.OWN), coloursChosen)
    }

    private fun assertNoPicker() {
        compose.onAllNodesWithContentDescription("Own colour").assertCountEquals(0)
        compose.onAllNodesWithTag("hue-thumb", useUnmergedTree = true).assertCountEquals(0)
        compose.onNodeWithText("Violet").assertDoesNotExist()
    }

    @Test
    fun thereIsNoPickerWithTheOriginalStyle() {
        show(state(colours = ColourSource.ORIGINAL))
        assertNoPicker()
    }

    @Test
    fun thereIsNoPickerWithMaterialYou() {
        show(state(colours = ColourSource.MATERIAL_YOU))
        assertNoPicker()
    }

    @Test
    fun thePickerIsOneSliderWhoseStateNamesTheChosenColour() {
        show(state(colours = ColourSource.OWN, colourBlock = ColourBlocks.VIOLET))
        compose.onAllNodesWithContentDescription("Own colour").assertCountEquals(1)
        compose
            .onNodeWithContentDescription("Own colour")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Violet"))
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ProgressBarRangeInfo,
                    ProgressBarRangeInfo(ColourBlocks.VIOLET.toFloat(), 0f..11f, 10),
                ),
            )
        // The name is also written next to the slider, and the chosen block is marked by a thumb
        // with a check, so the choice is not carried by colour alone.
        compose.onNodeWithText("Violet").assertExists()
        compose.onAllNodesWithTag("hue-thumb", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun everyBlockIsReachedByTheSliderAndReportedWithItsName() {
        show(state(colours = ColourSource.OWN, colourBlock = 0))
        assertEquals(12, blockNames.size)
        for ((block, name) in blockNames.withIndex()) {
            if (block != 0) pick(block)
            compose.waitForIdle()
            if (block != 0) assertEquals(block, blocksChosen.last())
            compose
                .onNodeWithContentDescription("Own colour")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, name))
        }
        assertEquals((1..11).toList(), blocksChosen)
    }

    @Test
    fun theSliderStepsWithTheAccessibilityIncreaseAndDecreaseActions() {
        show(state(colours = ColourSource.OWN, colourBlock = 5))
        compose.onNodeWithContentDescription("Own colour").performSemanticsAction(
            SemanticsActions.SetProgress,
        ) {
            val _ = it(6f)
        }
        compose.onNodeWithContentDescription("Own colour").performSemanticsAction(
            SemanticsActions.SetProgress,
        ) {
            val _ = it(5f)
        }
        compose.waitForIdle()
        assertEquals(listOf(6, 5), blocksChosen)
    }

    @Test
    fun aValueBetweenTwoBlocksSnapsToABlock() {
        show(state(colours = ColourSource.OWN, colourBlock = 0))
        compose.onNodeWithContentDescription("Own colour").performSemanticsAction(
            SemanticsActions.SetProgress,
        ) {
            val _ = it(3.4f)
        }
        compose.waitForIdle()
        assertEquals(listOf(3), blocksChosen)
    }

    @Test
    fun theSliderIsAtLeast48DpHighAndTheEndsAreReachable() {
        show(state(colours = ColourSource.OWN, colourBlock = 11))
        compose.onNodeWithContentDescription("Own colour").assertHeightIsAtLeast(48.dp)
        pick(0)
        compose.waitForIdle()
        assertEquals(listOf(0), blocksChosen)
    }

    @Test
    fun theTrackShowsAllTwelveBlocksAtTheirHeight() {
        show(state(colours = ColourSource.OWN, colourBlock = 5))
        val blocks = compose.onAllNodesWithTag("hue-block", useUnmergedTree = true)
        blocks.assertCountEquals(ColourBlocks.COUNT)
        for (block in 0 until ColourBlocks.COUNT) {
            blocks[block].assertHeightIsAtLeast(32.dp)
        }
    }

    @Test
    fun theTrackOffersEveryBlocksOwnColourInTheDarkThemeToo() {
        show(state(colours = ColourSource.OWN, colourBlock = 4), dark = true)
        compose.onAllNodesWithTag("hue-thumb", useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText("Green").assertExists()
    }

    @Test
    fun alsoWorkOnExistingSongsIsASwitch() {
        show(state())
        compose
            .onNodeWithText(
                "New songs always come first. A large record collection takes many nights of charging.",
            )
            .assertExists()
        compose.onNodeWithText("Also work on existing songs").assertIsOn()
        compose.onNodeWithText("Also work on existing songs").performClick()
        assertEquals(listOf(false), existing)
    }

    @Test
    fun checkingLyricsFromLrclibIsAnOffSwitch() {
        show(state())
        compose.onNodeWithText("Check LRCLIB’s times on the phone").assertIsOff()
        compose
            .onNodeWithText(
                "About 5 minutes per song, only while charging or with “Start now”",
            )
            .assertExists()
        compose.onNodeWithText("Check LRCLIB’s times on the phone").performClick()
        assertEquals(listOf(true), checks)
    }

    @Test
    fun theLyricsCheckSwitchShowsItsState() {
        show(state(checkLyrics = true))
        compose.onNodeWithText("Check LRCLIB’s times on the phone").assertIsOn()
    }

    @Test
    fun theIntervalSliderShowsItsValueAndReportsTheReleasedStep() {
        show(state())
        compose.onNodeWithText("Also look for new songs every").assertExists()
        compose.onAllNodesWithText("1 h").assertCountEquals(1)
        compose.onNodeWithText("15 min").assertExists()
        compose.onNodeWithText("1 week").assertExists()
        compose
            .onNodeWithContentDescription("Also look for new songs every")
            .performSemanticsAction(SemanticsActions.SetProgress) {
                val _ = it(2f)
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
                .onNodeWithContentDescription("Also look for new songs every")
                .performSemanticsAction(SemanticsActions.SetProgress) {
                    val _ = it(step.toFloat())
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
        compose.onNodeWithText("Timing (MMS)").assertExists()
        compose.onNodeWithText("Vocal separation (HTD_16k)").assertExists()
        compose.onNodeWithText("${size(356_188_273L)} · Ready").assertExists()
        compose.onNodeWithText("${size(26_146_702L)} · Not downloaded").assertExists()
        compose.onNodeWithText("Delete models").performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.onNodeWithText("Download").performClick()
        assertEquals(1, deletes)
        assertEquals(1, downloads)
    }

    @Test
    fun deleteModelsAsksFirstAndCancelDeletesNothing() {
        show(state())
        compose.onNodeWithText("Delete models").performClick()
        assertEquals(0, deletes)
        compose.onNodeWithText("Delete the lyrics models?").assertExists()
        compose
            .onNodeWithText(
                "${size(state().modelBytes)} are freed. Lyrics cannot be timed on the " +
                    "phone until they are downloaded again.",
            )
            .assertExists()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(0, deletes)
        compose.onAllNodesWithText("Delete the lyrics models?").assertCountEquals(0)
    }

    /** The colour the text [text] is drawn in. */
    private fun colourOf(text: String): Color {
        val results = mutableListOf<TextLayoutResult>()
        val _ =
            compose
                .onNodeWithText(text, useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult]
                .action!!(results)
        return results.single().layoutInput.style.color
    }

    @Test
    fun whatCannotBeTakenBackStandsOutFromCancel() {
        show(state())
        val error = colourOf("Delete models")
        compose.onNodeWithText("Delete models").assertWeight(ButtonWeight.ASKS)
        compose.onNodeWithText("Delete models").performClick()
        compose.onNodeWithText("Delete").assertWeight(ButtonWeight.FINAL)
        compose.onNodeWithText("Cancel").assertWeight(ButtonWeight.QUIET)
        assertNotEquals(error, colourOf("Cancel"))
    }

    @Test
    fun confirmingTheDialogDeletesOnce() {
        show(state())
        compose.onNodeWithText("Delete models").performClick()
        compose.onNodeWithText("Delete").performClick()
        assertEquals(1, deletes)
        compose.onAllNodesWithText("Delete the lyrics models?").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h3600dp-xhdpi")
    fun theGermanDeleteDialogSpeaksGerman() {
        show(state())
        compose.onNodeWithText("Modelle löschen").performClick()
        compose.onNodeWithText("Songtext-Modelle löschen?").assertExists()
        compose
            .onNodeWithText(
                "${size(state().modelBytes)} werden frei. Songtexte lassen sich erst wieder " +
                    "auf dem Handy takten, wenn die Modelle neu heruntergeladen sind.",
            )
            .assertExists()
        compose.onNodeWithText("Abbrechen").assertExists()
        compose.onNodeWithText("Löschen").performClick()
        assertEquals(1, deletes)
    }

    @Test
    fun oneDeleteButtonBelowTheRowsAndNoneInTheRows() {
        val ready =
            listOf(
                ModelRow(ModelGroup.ALIGNER, 356_188_273L, ModelCondition.Ready),
                ModelRow(ModelGroup.SEPARATION, 26_146_702L, ModelCondition.Ready),
            )
        show(state(models = ready))
        compose.onAllNodesWithText("Delete").assertCountEquals(0)
        compose.onAllNodesWithText("Download").assertCountEquals(0)
        compose.onAllNodesWithText("Delete models").assertCountEquals(1)
        compose.onNodeWithText("Delete models").performClick()
        compose.onNodeWithText("Delete").performClick()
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
            .onNodeWithText(
                "${size(441_000_000L)}, only on a network without a data limit (usually Wi-Fi).",
                substring = true,
            )
            .assertExists()
        // The consent names the licences, as its own text under the first one (app-shell-20).
        compose
            .onNodeWithText(
                "MMS: CC BY-NC 4.0, non-commercial. HTD_16k by KTibow: declared MIT, but published " +
                    "without a licence text. The licences of the models it learned from are " +
                    "unclear, possibly non-commercial.",
            )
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
        compose
            .onNodeWithText("${size(85_000_000L)} · Failed: the file is not the expected one")
            .assertExists()
    }

    @Test
    fun onlyAModelThatIsPartlyThereHasABarWithItsOwnNumbers() {
        val bytes = 400L
        val shown = { condition: ModelCondition ->
            state(models = listOf(ModelRow(ModelGroup.ALIGNER, bytes, condition)))
        }
        var current by mutableStateOf(shown(ModelCondition.Partial(100L, bytes)))
        showChanging { current }
        val bar = compose.onNodeWithTag(DOWNLOAD_BAR).fetchSemanticsNode().config
        assertEquals(0.25f, bar[DownloadShare], 0.0001f)
        for (other in
            listOf(
                ModelCondition.Missing,
                ModelCondition.Waiting,
                ModelCondition.Failed("HTTP 503"),
                ModelCondition.Ready,
            )) {
            current = shown(other)
            compose.waitForIdle()
            compose.onNodeWithTag(DOWNLOAD_BAR).assertDoesNotExist()
        }
    }

    @Test
    fun twoModelsHaveABarEach() {
        show(
            state(
                models =
                    listOf(
                        ModelRow(ModelGroup.ALIGNER, 400L, ModelCondition.Partial(100L, 400L)),
                        ModelRow(ModelGroup.SEPARATION, 80L, ModelCondition.Partial(40L, 80L)),
                    ),
            ),
        )
        assertEquals(
            listOf(0.25f, 0.5f),
            compose.onAllNodesWithTag(DOWNLOAD_BAR).fetchSemanticsNodes().map {
                it.config[DownloadShare]
            },
        )
    }

    @Test
    fun aModelThatWaitsForWifiSaysSo() {
        val waiting = listOf(ModelRow(ModelGroup.ALIGNER, 1_000_000L, ModelCondition.Waiting))
        show(state(models = waiting))
        compose
            .onNodeWithText("${size(1_000_000L)} · Waiting for a network without a data limit")
            .assertExists()
    }

    @Test
    fun theRequirementsShowTheirStateAndFixOnlyTheMissingOnes() {
        show(state())
        compose.onNodeWithText("Setup").assertExists()
        compose.onNodeWithText("Music access").assertExists()
        compose.onNodeWithText("Media management").assertExists()
        compose.onNodeWithText("Battery").assertExists()
        compose.onNodeWithText("Switched off").assertExists()
        // The name is above it: the state does not say "Battery" again.
        compose.onNodeWithText("Optimised").assertExists()
        compose.onAllNodesWithText("Battery: Optimised").assertCountEquals(0)
        compose.onAllNodesWithText("Fix").assertCountEquals(2)
        compose.onAllNodesWithContentDescription("Done").assertCountEquals(4)
        compose.onAllNodesWithText("Fix")[1].performScrollTo().performClick()
        assertEquals(listOf(SetupStep.BATTERY), fixed.map { it.step })
    }

    @Test
    fun backGoesBack() {
        show(state(), dark = true)
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h3600dp-xhdpi")
    fun theGermanSettingsSpeakGerman() {
        show(state(consented = false))
        compose.onNodeWithText("Einstellungen").assertExists()
        compose.onNodeWithText("Deine Messlatte").assertExists()
        compose.onNodeWithText("Titel").assertExists()
        compose.onNodeWithText("Synchronisierte Songtexte").assertExists()
        compose.onNodeWithText("Neue Songs gruppieren nach").assertExists()
        compose.onNodeWithText("Woche").assertExists()
        compose.onNodeWithText("Farben").assertExists()
        compose.onNodeWithText("Original").assertExists()
        compose.onNodeWithText("Material You").assertExists()
        compose.onNodeWithText("Eigene Farbe").assertExists()
        compose.onNodeWithText("Auch vorhandene Songs bearbeiten").assertExists()
        compose.onNodeWithText("Zeiten von LRCLIB am Handy prüfen").assertExists()
        compose
            .onNodeWithText(
                "Etwa 5 Minuten pro Song, nur am Ladegerät oder mit „Jetzt loslegen“",
            )
            .assertExists()
        compose.onNodeWithText("Außerdem nach neuen Songs suchen alle").assertExists()
        compose.onAllNodesWithText("1 Std.").assertCountEquals(1)
        compose.onNodeWithText("Songtext-Modelle").assertExists()
        compose.onNodeWithText("${size(356_188_273L)} · Bereit").assertExists()
        compose.onNodeWithText("Modelle löschen").assertExists()
        compose.onNodeWithText("Einrichtung").assertExists()
        compose.onNodeWithText("Akku").assertExists()
        compose.onAllNodesWithText("Beheben").assertCountEquals(2)
        compose.onAllNodesWithText("Fix").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h3600dp-xhdpi")
    fun theGermanPickerNamesTheColoursInGerman() {
        val names =
            listOf(
                "Rot",
                "Orange",
                "Bernstein",
                "Oliv",
                "Grün",
                "Mint",
                "Türkis",
                "Cyan",
                "Blau",
                "Violett",
                "Lila",
                "Rosa",
            )
        show(state(colours = ColourSource.OWN, colourBlock = 0))
        for ((block, name) in names.withIndex()) {
            if (block != 0) pick(block, "Eigene Farbe")
            compose.waitForIdle()
            compose
                .onNodeWithContentDescription("Eigene Farbe")
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, name))
        }
    }

    @Test
    fun withoutUndoDataTheSectionSaysSoAndOffersNoDelete() {
        show(state())
        compose.onNodeWithText("Undo").assertExists()
        compose.onNodeWithText("No undo data. Nothing can be undone.").assertExists()
        compose.onAllNodesWithText("Delete undo data").assertCountEquals(0)
    }

    @Test
    fun theUndoSectionSaysTheRoomAndDeletesOnlyAfterTheDialog() {
        val bytes = 216_000_000L
        show(state().copy(undoSteps = 40, undoBytes = bytes))
        compose.onNodeWithText("The data for undoing changes takes ${size(bytes)}.").assertExists()
        compose.onNodeWithText("Delete undo data").performScrollTo().performClick()
        compose.onNodeWithText("Delete the undo data?").assertExists()
        compose
            .onNodeWithText(
                "${size(bytes)} are freed. What the app changed so far can no longer be " +
                    "undone, and the covers found for songs are forgotten.",
            )
            .assertExists()
        compose.onNodeWithText("Delete").assertWeight(ButtonWeight.FINAL)
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(0, undoDeletes)
        compose.onNodeWithText("Delete undo data").performClick()
        compose.onNodeWithText("Delete").performClick()
        assertEquals(1, undoDeletes)
        assertEquals(0, deletes)
        compose.onAllNodesWithText("Delete the undo data?").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h3600dp-xhdpi")
    fun theGermanUndoDialogSaysTheCoversFoundAreForgottenToo() {
        show(state().copy(undoSteps = 40, undoBytes = 1_000_000))
        compose.onNodeWithText("Rückgängig-Daten löschen").performScrollTo().performClick()
        compose
            .onNodeWithText(
                "${size(1_000_000)} werden frei. Was die App bisher geändert hat, lässt sich " +
                    "dann nicht mehr rückgängig machen, und die für Songs gefundenen Cover werden " +
                    "vergessen.",
            )
            .assertExists()
    }

    @Test
    fun coversFoundAloneAreUndoRoomToo() {
        val bytes = 5_000_000L
        show(state().copy(undoSteps = 0, undoBytes = bytes))
        compose.onNodeWithText("The data for undoing changes takes ${size(bytes)}.").assertExists()
        compose.onAllNodesWithText("No undo data. Nothing can be undone.").assertCountEquals(0)
        compose.onNodeWithText("Delete undo data").performScrollTo().performClick()
        compose.onNodeWithText("Delete").performClick()
        assertEquals(1, undoDeletes)
    }

    @Test
    fun aStepWithoutAPartStillCountsAsUndoData() {
        show(state().copy(undoSteps = 1, undoBytes = 0))
        compose.onNodeWithText("Delete undo data").assertExists()
        compose.onAllNodesWithText("No undo data. Nothing can be undone.").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h3600dp-xhdpi")
    fun theUndoSectionIsInGermanToo() {
        show(state().copy(undoSteps = 2, undoBytes = 1_000_000L))
        compose.onNodeWithText("Rückgängig").assertExists()
        compose
            .onNodeWithText("Die Daten zum Rückgängigmachen belegen ${size(1_000_000L)}.")
            .assertExists()
        compose.onNodeWithText("Rückgängig-Daten löschen").performScrollTo().performClick()
        compose.onNodeWithText("Rückgängig-Daten löschen?").assertExists()
    }

    private fun sizeOf(text: String): TextUnit {
        val results = mutableListOf<TextLayoutResult>()
        val _ =
            compose
                .onNodeWithText(text, useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult]
                .action!!(results)
        return results.single().layoutInput.style.fontSize
    }

    @Test
    fun theThicknessOfTheTextsIsAConnectedGroupOnThePageLook() {
        val chosen = mutableListOf<TextThickness>()
        val actions = PageActions(textThickness = { chosen += it })
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SettingsPage(SettingsPlace.LOOK, state(), actions, onBack = {})
            }
        }
        compose.onNodeWithText("Text thickness").assertExists()
        compose.onNodeWithText("Medium").assertIsOn()
        compose.onNodeWithText("Light").assertIsOff().performClick()
        compose.onNodeWithText("Bold").assertIsOff().performClick()
        assertEquals(listOf(TextThickness.LIGHT, TextThickness.BOLD), chosen)
    }

    @Test
    fun aPagesTitleIsLargeBackIs56dpAndItsSectionsHaveSectionTitles() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SettingsPage(SettingsPlace.LOOK, state(), PageActions(), onBack = { backs++ })
            }
        }
        assertTrue(sizeOf("Look") >= 34.sp)
        compose.onNodeWithContentDescription("Back").assertHeightIsAtLeast(56.dp)
        assertEquals(20.sp, sizeOf("Colours"))
        assertEquals(20.sp, sizeOf("Group new songs by"))
    }

    @Test
    fun theBarsSwitchesAreSegmentedRowsThreeDpApart() {
        show(state())
        val first = compose.onNodeWithText("Title").fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithText("Artist").fetchSemanticsNode().boundsInRoot
        val gap = with(compose.density) { (second.top - first.bottom).toDp() }
        assertEquals(3.dp, gap)
    }

    @Test
    fun theRequirementsAreSegmentedRowsAndTheirButtonsAre48dp() {
        show(state())
        val names = listOf("Fix", "Download")
        for (name in names) {
            compose.onAllNodesWithText(name, useUnmergedTree = true)[0].assertHeightIsAtLeast(20.dp)
        }
        val fix =
            compose.onAllNodes(hasText("Fix") and hasClickAction()).fetchSemanticsNodes().first()
        val height = with(compose.density) { fix.size.height.toDp() }
        assertTrue("Fix is $height high", height >= 48.dp)
        val tagged = compose.onAllNodesWithTag("requirement").fetchSemanticsNodes()
        assertEquals(6, tagged.size)
        val between =
            with(compose.density) {
                (tagged[1].boundsInRoot.top - tagged[0].boundsInRoot.bottom).toDp()
            }
        assertEquals(3.dp, between)
    }
}
