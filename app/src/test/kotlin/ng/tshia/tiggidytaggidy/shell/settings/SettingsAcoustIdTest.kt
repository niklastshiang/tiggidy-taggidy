package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.identify.AcoustIdLinker
import ng.tshia.tiggidytaggidy.identify.KeyProblem
import ng.tshia.tiggidytaggidy.identify.KeyStanding
import ng.tshia.tiggidytaggidy.identify.KeyState
import ng.tshia.tiggidytaggidy.identify.LinkResult
import ng.tshia.tiggidytaggidy.identify.LinkStatusResult
import ng.tshia.tiggidytaggidy.identify.acoustIdKeys
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.assertWeight
import ng.tshia.tiggidytaggidy.shell.setup.FixTracker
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

/** The settings' section "AcoustID" (SPEC-identify, app-shell; app-shell-38). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SettingsAcoustIdTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val keys = acoustIdKeys(context)
    private val prefs = context.getSharedPreferences("settings-acoustid", Context.MODE_PRIVATE)
    private val store =
        SettingsStore(
            prefs,
            ExistingSongsStore(prefs),
            CheckIntervalStore(prefs),
            setupFinished = { true },
        )
    private val links = ArrayDeque<LinkResult>()
    private val states = ArrayDeque<LinkStatusResult>()
    private val opened = mutableListOf<String>()

    private fun controller(withAppKey: Boolean = true) =
        SettingsController(
            scope = CoroutineScope(Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
            store = store,
            read = {
                SettingsInput(
                    store.snapshot(),
                    store.interval,
                    emptyMap(),
                    false,
                    Manifest.PINNED,
                    emptyList(),
                    acoustId = if (withAppKey) keys.standing else null,
                )
            },
            actions =
                SettingsActions(
                    changeInterval = {},
                    download = {},
                    deleteModels = {},
                    linker =
                        AcoustIdLinker(
                            keys,
                            requestLink = { links.removeFirst() },
                            linkStatus = { states.removeFirst() },
                            newChance = { 14 },
                        ),
                    device = "Pixel 6",
                ),
            fixes = FixTracker({ emptyList() }, {}),
        )

    private val link = LinkResult.Link("pending-Q2f", "https://acoustid.org/link/abc", "abc", "")

    @Test
    fun withoutTheAppsKeyThereIsNoSection() {
        val controller = controller(withAppKey = false)
        controller.reload()
        assertNull(controller.state.value!!.acoustId)
    }

    @Test
    fun connectingOpensTheLinkAndWaits() {
        val controller = controller()
        links += link
        controller.connectAcoustId(opened::add)
        assertEquals(listOf("https://acoustid.org/link/abc"), opened)
        assertEquals(
            KeyStanding.Waiting("https://acoustid.org/link/abc"),
            controller.state.value!!.acoustId!!.standing,
        )
    }

    @Test
    fun noLinkSaysAcoustIdCouldNotBeReached() {
        val controller = controller()
        links += LinkResult.TryLater("HTTP 503")
        controller.connectAcoustId(opened::add)
        assertEquals(emptyList<String>(), opened)
        assertEquals(true, controller.state.value!!.acoustId!!.unreachable)
    }

    @Test
    fun anApprovalFoundOnACheckConnectsAndCountsTheNewChances() {
        val controller = controller()
        links += link
        controller.connectAcoustId(opened::add)
        states += LinkStatusResult.State(KeyState.APPROVED)
        controller.checkAcoustId()
        val shown = controller.state.value!!.acoustId!!
        assertEquals(KeyStanding.Connected("Q2f"), shown.standing)
        assertEquals(14, shown.newChances)
    }

    @Test
    fun aRefusedPasteKeepsNothingAndSaysSo() {
        val controller = controller()
        controller.reload()
        states += LinkStatusResult.State(KeyState.UNKNOWN)
        controller.pasteAcoustId("made-up")
        assertEquals(PasteProblem.NOT_ACCEPTED, controller.state.value!!.acoustId!!.paste)
        assertEquals(KeyStanding.None, controller.state.value!!.acoustId!!.standing)
        states += LinkStatusResult.TryLater("network")
        controller.pasteAcoustId("made-up")
        assertEquals(PasteProblem.NO_ANSWER, controller.state.value!!.acoustId!!.paste)
        controller.pasteClosed()
        assertNull(controller.state.value!!.acoustId!!.paste)
    }

    @Test
    fun removeForgetsTheKeyAndTheCount() {
        val controller = controller()
        states += LinkStatusResult.State(KeyState.APPROVED)
        controller.pasteAcoustId("real-key-Q2f")
        controller.removeAcoustId()
        val shown = controller.state.value!!.acoustId!!
        assertEquals(KeyStanding.None, shown.standing)
        assertEquals(0, shown.newChances)
    }

    @Test
    fun cancelForgetsTheWait() {
        val controller = controller()
        links += link
        controller.connectAcoustId(opened::add)
        controller.cancelAcoustId()
        assertEquals(KeyStanding.None, controller.state.value!!.acoustId!!.standing)
    }

    // The screen. The waiting indicator and a focused field's cursor never stop moving, so those
    // tests hold the clock and move it by hand.

    private fun step() = compose.mainClock.advanceTimeBy(FRAME_MS)

    private val pasted = mutableListOf<String>()
    private var connects = 0
    private var cancels = 0
    private var removes = 0
    private var closes = 0

    private fun show(view: AcoustIdView?) {
        val state =
            SettingsState(
                bar = BarItem.entries.map { BarSwitch(it, true) },
                grouping = Grouping.WEEK,
                coverQuality = CoverQuality.NICE,
                colours = store.colours,
                colourBlock = store.colourBlock,
                workOnExisting = true,
                checkLyrics = false,
                interval = CheckInterval.HOUR_1,
                models = emptyList(),
                modelsConsented = false,
                modelBytes = 0,
                modelsOnDisk = false,
                requirements = emptyList(),
                acoustId = view,
            )
        compose.setContent {
            TiggidyTheme {
                SettingsScreen(
                    state,
                    onBack = {},
                    onBar = { _, _ -> },
                    onGrouping = {},
                    onCoverQuality = {},
                    onColours = {},
                    onColourBlock = {},
                    onWorkOnExisting = {},
                    onCheckLyrics = {},
                    onInterval = {},
                    onDownload = {},
                    onDeleteModels = {},
                    onFix = {},
                    acoustId =
                        AcoustIdActions(
                            connect = { connects++ },
                            open = opened::add,
                            cancel = { cancels++ },
                            paste = pasted::add,
                            pasteClosed = { closes++ },
                            remove = { removes++ },
                        ),
                )
            }
        }
    }

    /** The section's heading; "About" names the service as well, in its thanks. */
    private val section = hasText("AcoustID") and isHeading()

    @Test
    fun theScreenHasNoSectionWithoutTheAppsKey() {
        show(null)
        compose.onAllNodes(section).assertCountEquals(0)
    }

    @Test
    fun notConnectedOffersToConnectOrPaste() {
        show(AcoustIdView(KeyStanding.None))
        compose.onNode(section).performScrollTo()
        compose.onNodeWithText("Recognise songs by their sound").assertExists()
        compose
            .onNodeWithText("fingerprint of the first two minutes", substring = true)
            .assertExists()
        compose
            .onNodeWithText("Not connected · songs are recognised by their tags or file name only")
            .assertExists()
        compose.onNodeWithText("Connect AcoustID").assertWeight(ButtonWeight.PREFERRED)
        compose.onNodeWithText("Paste a key").assertWeight(ButtonWeight.LEVEL)
        compose.onNodeWithText("Connect AcoustID").performScrollTo().performClick()
        assertEquals(1, connects)
    }

    @Test
    fun noAnswerIsSaidInTheSection() {
        show(AcoustIdView(KeyStanding.None, unreachable = true))
        compose.onNodeWithText("AcoustID could not be reached. Try again later.").assertExists()
    }

    @Test
    fun waitingOffersTheLinkAgainAndCancel() {
        compose.mainClock.autoAdvance = false
        show(AcoustIdView(KeyStanding.Waiting("https://acoustid.org/link/abc")))
        compose.onNodeWithText("Waiting for your approval").performScrollTo()
        step()
        compose.onNodeWithText("Open the link again").performScrollTo().performClick()
        step()
        assertEquals(listOf("https://acoustid.org/link/abc"), opened)
        compose.onNodeWithText("Cancel").assertWeight(ButtonWeight.LEVEL)
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        step()
        assertEquals(1, cancels)
    }

    @Test
    fun connectedNamesTheKeysEndingAndTheNewChances() {
        show(AcoustIdView(KeyStanding.Connected("Q2f"), newChances = 14))
        compose.onNodeWithText("Connected").performScrollTo()
        compose.onNodeWithText("Key ending in …Q2f").assertExists()
        compose
            .onNodeWithText(
                "14 songs not found so far get a new chance in the next run.",
                substring = true,
            )
            .assertExists()
        compose.onNodeWithText("Remove key").assertWeight(ButtonWeight.FINAL)
        compose.onNodeWithText("Remove key").performScrollTo().performClick()
        assertEquals(1, removes)
    }

    @Test
    fun withoutNewChancesConnectedSaysNoNumber() {
        show(AcoustIdView(KeyStanding.Connected("Q2f")))
        compose.onNodeWithText("Songs are recognised by their sound too.").performScrollTo()
        compose.onAllNodesWithText("new chance", substring = true).assertCountEquals(0)
    }

    @Test
    fun aFailedLinkSaysWhyAndOffersToConnectAgain() {
        show(AcoustIdView(KeyStanding.Failed(KeyProblem.EXPIRED)))
        compose
            .onNodeWithText("Not connected: the link expired before it was approved")
            .performScrollTo()
        compose.onNodeWithText("Connect again").performScrollTo().performClick()
        assertEquals(1, connects)
    }

    @Test
    fun aKeyNoLongerAcceptedSaysSo() {
        show(AcoustIdView(KeyStanding.Failed(KeyProblem.NOT_ACCEPTED)))
        compose
            .onNodeWithText("Not connected: AcoustID no longer accepts the key")
            .performScrollTo()
    }

    @Test
    fun thePasteFormSendsTheKeyAndShowsARefusal() {
        compose.mainClock.autoAdvance = false
        show(AcoustIdView(KeyStanding.None, paste = PasteProblem.NOT_ACCEPTED))
        step()
        compose.onNodeWithText("Paste a key").performScrollTo().performClick()
        step()
        compose.onNodeWithText("Paste your AcoustID key").assertExists()
        compose
            .onNodeWithText("AcoustID does not accept this key. Check it on acoustid.org.")
            .assertExists()
        compose.onNodeWithText("Your key").performTextInput("real-key-Q2f")
        step()
        val save = compose.onNodeWithText("Save").assertWeight(ButtonWeight.PREFERRED)
        val cancel = compose.onNodeWithText("Cancel").assertWeight(ButtonWeight.QUIET)
        // The preferred button stands right, as everywhere (SPEC-buttons 5).
        assertTrue(cancel.getUnclippedBoundsInRoot().right <= save.getUnclippedBoundsInRoot().left)
        save.performClick()
        step()
        assertEquals(listOf("real-key-Q2f"), pasted)
        compose.onNodeWithText("Cancel").performClick()
        step()
        assertEquals(1, closes)
        compose.onAllNodesWithText("Paste your AcoustID key").assertCountEquals(0)
    }

    private val spokenOnChange =
        SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    @Test
    fun aScreenReaderHearsThatConnectingFailed() {
        show(AcoustIdView(KeyStanding.Failed(KeyProblem.DECLINED), unreachable = true))
        compose.onNodeWithText("Not connected: ", substring = true).assert(spokenOnChange)
        compose
            .onNodeWithText("AcoustID could not be reached. Try again later.")
            .assert(spokenOnChange)
    }

    @Test
    fun aScreenReaderHearsConnectedOnce() {
        show(AcoustIdView(KeyStanding.Connected("Q2f")))
        compose.onNodeWithText("Connected").assert(spokenOnChange)
        compose
            .onAllNodesWithContentDescription("Connected", useUnmergedTree = true)
            .assertCountEquals(0)
    }

    @Test
    fun aScreenReaderHearsThatThePastedKeyIsRefused() {
        compose.mainClock.autoAdvance = false
        show(AcoustIdView(KeyStanding.None, paste = PasteProblem.NOT_ACCEPTED))
        step()
        compose.onNodeWithText("Paste a key").performScrollTo().performClick()
        step()
        compose
            .onNodeWithText(
                "AcoustID does not accept this key. Check it on acoustid.org.",
                useUnmergedTree = true,
            )
            .assert(spokenOnChange)
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun theKeyboardLearnsNothingOfAPastedKey() {
        val asked = mutableListOf<Int>()
        compose.mainClock.autoAdvance = false
        compose.setContent {
            InterceptPlatformTextInput({ request, next ->
                val info = EditorInfo()
                request.createInputConnection(info)
                asked += info.inputType
                next.startInputMethod(request)
            }) {
                TiggidyTheme { AcoustIdSection(AcoustIdView(KeyStanding.None), AcoustIdActions()) }
            }
        }
        step()
        compose.onNodeWithText("Paste a key").performClick()
        step()
        compose.onNodeWithText("Your key").performClick()
        step()
        val type = asked.last()
        assertEquals(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            type and InputType.TYPE_MASK_VARIATION,
        )
        assertEquals(0, type and InputType.TYPE_TEXT_FLAG_AUTO_CORRECT)
    }

    /** The paste form with the field in use and [typed] in it, after a refusal. */
    private fun typeAKey(typed: String) {
        compose.mainClock.autoAdvance = false
        show(AcoustIdView(KeyStanding.None, paste = PasteProblem.NOT_ACCEPTED))
        step()
        compose.onNodeWithText("Paste a key").performScrollTo().performClick()
        step()
        compose.onNodeWithText("Your key").performClick()
        step()
        compose.onNodeWithText("Your key").performTextInput(typed)
        step()
        compose.onNodeWithText("Your key").assertIsFocused()
    }

    @Test
    fun aPasswordManagerIsNotOfferedThePastedKey() {
        typeAKey("real-key-Q2f")
        compose
            .onNodeWithText("Your key")
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ContentDataType,
                    ContentDataType.None,
                ),
            )
    }

    @Test
    fun savingPutsTheKeyboardAwaySoThatTheAnswerAndTheButtonsAreSeen() {
        typeAKey("real-key-Q2f")
        compose.onNodeWithText("Save").performClick()
        step()
        compose.onNodeWithText("Your key").assertIsNotFocused()
        assertEquals(listOf("real-key-Q2f"), pasted)
    }

    @Test
    fun theKeyboardsOwnKeySavesAsWell() {
        typeAKey("real-key-Q2f")
        compose.onNodeWithText("Your key").performImeAction()
        step()
        compose.onNodeWithText("Your key").assertIsNotFocused()
        assertEquals(listOf("real-key-Q2f"), pasted)
    }

    @Test
    fun theKeyboardsOwnKeySendsNoEmptyKey() {
        typeAKey(" ")
        compose.onNodeWithText("Your key").performImeAction()
        step()
        assertEquals(emptyList<String>(), pasted)
    }

    @Test
    fun thePasteFormClosesOnceTheKeyIsConnected() {
        var view by mutableStateOf(AcoustIdView(KeyStanding.None))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            TiggidyTheme {
                AcoustIdSection(
                    view,
                    AcoustIdActions(paste = { view = AcoustIdView(KeyStanding.Connected("Q2f")) }),
                )
            }
        }
        step()
        compose.onNodeWithText("Paste a key").performClick()
        step()
        compose.onNodeWithText("Your key").performTextInput("real-key-Q2f")
        step()
        compose.onNodeWithText("Save").performClick()
        step()
        compose.onAllNodesWithText("Paste your AcoustID key").assertCountEquals(0)
        compose.onNodeWithText("Connected").assertExists()
    }

    private companion object {
        const val FRAME_MS = 500L
    }
}
