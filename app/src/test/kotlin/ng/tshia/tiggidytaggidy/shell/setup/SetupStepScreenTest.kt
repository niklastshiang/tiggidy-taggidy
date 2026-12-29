package ng.tshia.tiggidytaggidy.shell.setup

import android.text.format.Formatter
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.models.ModelGroup
import ng.tshia.tiggidytaggidy.shell.parts.DOWNLOAD_BAR
import ng.tshia.tiggidytaggidy.shell.parts.DownloadShare
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A step with nothing granted: the statuses `SetupFlow` would give, one step current. */
internal fun stepState(
    step: SetupStep,
    met: Boolean = false,
    grapheneOs: Boolean = false,
    consented: Boolean = false,
    fix: Fix? = null,
    steps: List<SetupStep> = SetupStep.entries,
): SetupState.AtStep {
    val facts =
        SetupFacts(
            permissions = PermissionState(Requirement.entries.associateWith { false }, grapheneOs),
            batteryExempt = false,
            modelsReady = false,
            modelsConsented = consented,
            modelBytes = 441_000_000L,
            genreMoodBytes = 112_922_657L,
        )
    val statuses =
        stepStatuses(facts)
            .filter { it.step in steps }
            .map {
                if (it.step == step) it.copy(met = met, fix = fix ?: it.fix) else it
            }
    return SetupState.AtStep(statuses, statuses.indexOfFirst { it.step == step }, grapheneOs)
}

@RunWith(RobolectricTestRunner::class)
class SetupStepScreenTest {
    @get:Rule val compose = createComposeRule()

    private val fixes = mutableListOf<Fix>()
    private var advanced = 0

    private fun show(state: SetupState.AtStep) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SetupStepScreen(state, onFix = { fixes += it }, onAdvance = { advanced++ })
            }
        }
    }

    @Test
    fun aStepWithoutHintShowsItsTextsTheStateAndTheTwoButtons() {
        show(stepState(SetupStep.READ_MEDIA_AUDIO))
        compose.onNodeWithText("Step 1 of 10").assertExists()
        compose.onNodeWithContentDescription("Step 1 of 10").assertExists()
        compose.onNodeWithText("Your songs, centre stage").assertExists()
        compose.onNodeWithText("Tiggidy Taggidy reads the songs", substring = true).assertExists()
        compose.onNodeWithText("Not allowed yet").assertExists()
        compose.onNodeWithText("Skip").assertExists()
        compose.onNodeWithText("Allow music access").assertExists()
        compose.onAllNodesWithText("WHAT ANDROID SHOWS").assertCountEquals(0)
    }

    @Test
    fun theMediaLocationStepAlwaysShowsItsHintCard() {
        show(stepState(SetupStep.ACCESS_MEDIA_LOCATION))
        compose.onNodeWithText("Step 2 of 10").assertExists()
        compose.onNodeWithText("WHAT ANDROID SHOWS").assertExists()
        compose.onNodeWithText("Photos and videos", substring = true).assertExists()
        compose.onNodeWithText("Choose “Allow all” there.", substring = true).assertExists()
        compose.onNodeWithText("Allow").assertExists()
    }

    @Test
    fun theGrapheneOsHintsShowOnlyOnGrapheneOs() {
        show(stepState(SetupStep.MANAGE_MEDIA, grapheneOs = true))
        compose.onNodeWithText("ON GRAPHENEOS").assertExists()
        compose
            .onNodeWithText("GrapheneOS shows its own dialog first", substring = true)
            .assertExists()
    }

    @Test
    fun withoutGrapheneOsTheManageMediaStepHasNoHint() {
        show(stepState(SetupStep.MANAGE_MEDIA, grapheneOs = false))
        compose.onNodeWithText("Switched off").assertExists()
        compose.onNodeWithText("Open the setting").assertExists()
        compose.onAllNodesWithText("ON GRAPHENEOS").assertCountEquals(0)
    }

    @Test
    fun theNetworkStepShowsItsHintOnGrapheneOs() {
        show(stepState(SetupStep.NETWORK, grapheneOs = true))
        compose.onNodeWithText("ON GRAPHENEOS ONLY").assertExists()
        compose.onNodeWithText("Network: off").assertExists()
        compose.onNodeWithText("Open the app’s settings").assertExists()
    }

    @Test
    fun theNetworkStepHasNoHintElsewhere() {
        show(stepState(SetupStep.NETWORK, grapheneOs = false))
        compose.onAllNodesWithText("ON GRAPHENEOS ONLY").assertCountEquals(0)
    }

    @Test
    fun theBatteryStepNamesTheSetting() {
        show(stepState(SetupStep.BATTERY))
        compose.onNodeWithText("Battery: Optimised").assertExists()
        compose.onNodeWithText("Set to Unrestricted").assertExists()
        compose.onNodeWithText("Step 8 of 10").assertExists()
    }

    @Test
    fun theNotificationsStepHasItsTexts() {
        show(stepState(SetupStep.POST_NOTIFICATIONS))
        compose.onNodeWithText("Show what is going on").assertExists()
        compose.onNodeWithText("Allow notifications").assertExists()
    }

    @Test
    fun theModelsStepSaysTheSizeFromTheFix() {
        show(stepState(SetupStep.MODELS))
        val size = Formatter.formatShortFileSize(RuntimeEnvironment.getApplication(), 441_000_000L)
        compose
            .onNodeWithText(
                "two models once: $size, only on a network without a data limit (usually Wi-Fi).",
                substring = true,
            )
            .assertExists()
        compose.onNodeWithText("Not downloaded").assertExists()
        compose.onNodeWithText("Download").assertExists()
    }

    @Test
    fun onlyTheModelsStepNamesTheLicences() {
        show(stepState(SetupStep.MODELS))
        compose.onNodeWithText(LICENCES).assertExists()
        compose.onNodeWithText("MMS: CC BY-NC 4.0", substring = true).assertExists()
    }

    @Test
    fun theGenreMoodStepSaysWhatItDownloadsItsSizeAndItsLicences() {
        show(stepState(SetupStep.GENRE_MOOD_MODELS))
        val size = Formatter.formatShortFileSize(RuntimeEnvironment.getApplication(), 112_922_657L)
        compose.onNodeWithText("Step 10 of 10").assertExists()
        compose.onNodeWithText("Get the genre and mood models").assertExists()
        compose
            .onNodeWithText(
                "To hear genre and mood on the phone itself, the app downloads three models once: " +
                    "$size, only on a network without a data limit (usually Wi-Fi).",
            )
            .assertExists()
        compose
            .onNodeWithText(
                "By the Music Technology Group, Barcelona; free for non-commercial use " +
                    "(CC BY-NC-ND 4.0, CC BY-NC-SA 4.0).",
            )
            .assertExists()
        compose.onNodeWithText("Not downloaded").assertExists()
        compose.onNodeWithText("Skip").assertExists()
        compose.onNodeWithText("Download").assertExists()
        compose.onAllNodesWithText("MMS", substring = true).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "de")
    fun theGenreMoodStepIsGerman() {
        show(stepState(SetupStep.GENRE_MOOD_MODELS))
        compose.onNodeWithText("Schritt 10 von 10").assertExists()
        compose.onNodeWithText("Modelle für Genre und Stimmung").assertExists()
        compose
            .onNodeWithText("lädt die App einmal drei Modelle herunter: ", substring = true)
            .assertExists()
        compose
            .onNodeWithText(
                "Von der Music Technology Group, Barcelona; frei für nicht-kommerzielle Nutzung " +
                    "(CC BY-NC-ND 4.0, CC BY-NC-SA 4.0).",
            )
            .assertExists()
        compose.onNodeWithText("Nicht heruntergeladen").assertExists()
        compose.onNodeWithText("Überspringen").assertExists()
        compose.onNodeWithText("Herunterladen").assertExists()
    }

    @Test
    fun theGenreMoodStepHandsOverItsOwnFix() {
        val state = stepState(SetupStep.GENRE_MOOD_MODELS)
        show(state)
        compose.onNodeWithText("Download").performClick()
        assertEquals(
            listOf(Fix.DownloadModels(112_922_657L, true, false, group = ModelGroup.GENRE_MOOD)),
            fixes,
        )
    }

    @Test
    fun otherStepsDoNotNameTheLicences() {
        show(stepState(SetupStep.BATTERY))
        compose.onAllNodesWithText("CC BY-NC", substring = true).assertCountEquals(0)
    }

    @Test
    fun aConsentedDownloadThatIsNotReadyWaitsForWifi() {
        show(stepState(SetupStep.MODELS, consented = true))
        compose.onNodeWithText("Waiting for a network without a data limit").assertExists()
    }

    @Test
    fun aConsentedDownloadWithBytesOnTheDiskSaysHowFarItIs() {
        val size = { bytes: Long ->
            Formatter.formatShortFileSize(RuntimeEnvironment.getApplication(), bytes)
        }
        show(
            stepState(
                SetupStep.MODELS,
                fix = Fix.DownloadModels(441_000_000L, true, true, onDisk = 120_000_000L),
            ),
        )
        compose
            .onNodeWithText("Downloading: ${size(120_000_000L)} of ${size(441_000_000L)}")
            .assertExists()
        compose
            .onAllNodesWithText("Waiting for a network without a data limit")
            .assertCountEquals(0)
    }

    @Test
    fun theBarStandsForAllFilesWithTheNumbersOfTheText() {
        show(
            stepState(
                SetupStep.MODELS,
                fix = Fix.DownloadModels(400L, true, true, onDisk = 100L),
            ),
        )
        val bar = compose.onNodeWithTag(DOWNLOAD_BAR).fetchSemanticsNode().config
        assertEquals(0.25f, bar[DownloadShare], 0.0001f)
    }

    @Test
    fun thereIsNoBarBeforeTheFirstByte() {
        show(stepState(SetupStep.MODELS, consented = true))
        compose.onNodeWithTag(DOWNLOAD_BAR).assertDoesNotExist()
    }

    @Test
    fun thereIsNoBarForAFailedDownload() {
        show(
            stepState(
                SetupStep.MODELS,
                fix = Fix.DownloadModels(400L, true, true, onDisk = 100L, failure = "HTTP 503"),
            ),
        )
        compose.onNodeWithTag(DOWNLOAD_BAR).assertDoesNotExist()
    }

    @Test
    fun thereIsNoBarWithoutTheConsent() {
        show(
            stepState(
                SetupStep.MODELS,
                fix = Fix.DownloadModels(400L, true, consented = false, onDisk = 100L),
            ),
        )
        compose.onNodeWithTag(DOWNLOAD_BAR).assertDoesNotExist()
    }

    @Test
    fun thereIsNoBarOnceEveryFileIsReady() {
        show(
            stepState(
                SetupStep.MODELS,
                met = true,
                fix = Fix.DownloadModels(400L, true, true, onDisk = 400L),
            ),
        )
        compose.onNodeWithTag(DOWNLOAD_BAR).assertDoesNotExist()
    }

    @Test
    fun aFailedDownloadSaysWhy() {
        show(
            stepState(
                SetupStep.MODELS,
                fix = Fix.DownloadModels(441_000_000L, true, true, failure = "HTTP 503"),
            ),
        )
        compose
            .onNodeWithText(
                "Failed: the server is busy. The app tries again by itself. You do not have to do anything.",
            )
            .assertExists()
    }

    @Test
    fun aMetStepShowsContinueInsteadOfSkipAndTheMetState() {
        show(stepState(SetupStep.READ_MEDIA_AUDIO, met = true))
        compose.onNodeWithText("Allowed").assertExists()
        compose.onNodeWithText("Continue").assertExists()
        compose.onAllNodesWithText("Skip").assertCountEquals(0)
        compose.onAllNodesWithText("Allow music access").assertCountEquals(0)
    }

    @Test
    fun afterTwoRefusalsTheButtonOpensTheAppsSettingsPage() {
        show(stepState(SetupStep.READ_MEDIA_AUDIO, fix = Fix.AppSettings))
        compose.onNodeWithText("Open the app’s settings").assertExists()
        compose.onAllNodesWithText("Allow music access").assertCountEquals(0)
    }

    @Test
    fun theBatteryButtonKeepsItsOwnLabelWhileItOpensTheSettings() {
        show(stepState(SetupStep.BATTERY, fix = Fix.AppSettings))
        compose.onNodeWithText("Set to Unrestricted").assertExists()
    }

    @Test
    fun theCountFollowsTheStepsThatApply() {
        val steps = SetupStep.entries - SetupStep.NETWORK
        show(stepState(SetupStep.BATTERY, steps = steps))
        compose.onNodeWithText("Step 7 of 9").assertExists()
    }

    @Test
    fun skipAndContinueCallBack() {
        show(stepState(SetupStep.READ_MEDIA_AUDIO))
        compose.onNodeWithText("Skip").performClick()
        assertEquals(1, advanced)
    }

    @Test
    fun continueCallsBackWhenTheStepIsMet() {
        show(stepState(SetupStep.MANAGE_MEDIA, met = true))
        compose.onNodeWithText("Continue").performClick()
        assertEquals(1, advanced)
        assertEquals(emptyList<Fix>(), fixes)
    }

    @Test
    fun thePrimaryButtonHandsOverTheStepsFix() {
        val state = stepState(SetupStep.READ_MEDIA_AUDIO)
        show(state)
        compose.onNodeWithText("Allow music access").performClick()
        assertEquals(listOf(state.current.fix), fixes)
        assertEquals(0, advanced)
    }

    @Test
    @Config(qualifiers = "de")
    fun theTextsAreGermanWithTheGermanLocale() {
        show(stepState(SetupStep.READ_MEDIA_AUDIO))
        compose.onNodeWithText("Schritt 1 von 10").assertExists()
        compose.onNodeWithText("Bühne frei für deine Songs").assertExists()
        compose.onNodeWithText("Noch nicht erlaubt").assertExists()
        compose.onNodeWithText("Überspringen").assertExists()
        compose.onNodeWithText("Musikzugriff erlauben").assertExists()
    }

    @Test
    @Config(qualifiers = "de")
    fun theGermanHintLabelIsUpperCase() {
        show(stepState(SetupStep.ACCESS_MEDIA_LOCATION))
        compose.onNodeWithText("WAS ANDROID ZEIGT").assertExists()
        compose
            .onNodeWithText("Wähle dort „Vollen Zugriff erlauben“.", substring = true)
            .assertExists()
    }

    @Test
    @Config(qualifiers = "night")
    fun theDarkThemeDrawsTheSameStep() {
        compose.setContent {
            TiggidyTheme {
                SetupStepScreen(stepState(SetupStep.BATTERY), onFix = {}, onAdvance = {})
            }
        }
        compose.onNodeWithText("Let it work while charging").assertExists()
    }
}

private const val LICENCES =
    "MMS: CC BY-NC 4.0, non-commercial. HTD_16k by KTibow: declared MIT, but published without a " +
        "licence text. The licences of the models it learned from are unclear, possibly " +
        "non-commercial."
