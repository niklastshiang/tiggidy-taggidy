package ng.tshia.tiggidytaggidy.shell.setup

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import java.io.File
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.pipeline.RequestReach
import ng.tshia.tiggidytaggidy.shell.list.Notice
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The setup's step and the list's notice while only the new model is to come, from the files on the
 * disk to the words (SPEC-lyrics-speed 16), at the Pixel 6's width in native graphics: the longer
 * lines show whole.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class ModelsPartTest {
    @get:Rule val compose = createComposeRule()

    private val app: Context = RuntimeEnvironment.getApplication()
    private val models = File(app.filesDir, "models")
    private val prefs = app.getSharedPreferences("models", Context.MODE_PRIVATE)
    private var status by mutableStateOf<StepStatus?>(null)

    @Before
    fun setUp() {
        cleanUp()
        models.mkdirs()
    }

    @After
    fun cleanUp() {
        models.deleteRecursively()
        prefs.edit().clear().commit()
        settingsStore(app).modelsMetered = false
    }

    private fun put(name: String, bytes: Int = 1) = File(models, name).writeBytes(ByteArray(bytes))

    private fun size(bytes: Long) = Formatter.formatShortFileSize(app, bytes)

    /** What the app reads now, on the notice and on the step below it. */
    private fun read(reach: RequestReach = RequestReach.UNMETERED) {
        val facts = readSetupFacts(app, { PermissionState(emptyMap(), false) }, reach = { reach })
        status = stepStatuses(facts).single { it.step == SetupStep.MODELS }
        compose.waitForIdle()
    }

    private fun show() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                Column {
                    status?.let {
                        Notice(it, waiting = 0, onFix = {})
                        SetupStepScreen(
                            stepState(SetupStep.MODELS, fix = it.fix),
                            onFix = {},
                            onAdvance = {},
                        )
                    }
                }
            }
        }
        read()
    }

    /** The phone after the update: the aligner is there, the new separator is not. */
    private fun updated() {
        put("mms.onnx")
        put("mms_vocab.json")
    }

    private fun assertWhole(text: String) {
        val nodes = compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("shown: $text", nodes.isNotEmpty())
        for (node in nodes) {
            val results = mutableListOf<TextLayoutResult>()
            val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
            val layout = results.single()
            assertEquals(text.length, layout.layoutInput.text.length)
            assertFalse("ellipsised: $text", layout.isLineEllipsized(layout.lineCount - 1))
            // To the pixel: the layout's own size is rounded.
            val needed = layout.multiParagraph.height
            assertTrue(
                "cut off: $text, ${layout.size} of $needed",
                layout.size.height + 1 >= needed,
            )
            val right = node.boundsInRoot.right / app.resources.displayMetrics.density
            assertTrue("beside the screen: $text", right <= 412f)
        }
    }

    private fun assertNowhere(part: String) =
        compose
            .onAllNodesWithText(part, substring = true, useUnmergedTree = true)
            .assertCountEquals(0)

    @Test
    fun afterAnUpgradeTheNoticeNames26Mb() {
        updated()
        show()
        // Before the consent (it was taken back): the offer names the one file's size.
        assertEquals("26 MB", size(26_146_702L).replace('\u00a0', ' '))
        assertWhole("New lyrics model not downloaded")
        assertWhole("${size(26_146_702L)}, only on a network without a data limit (usually Wi-Fi).")
        assertWhole(
            "To time lyrics on the phone itself, the app still needs part of its models: " +
                "${size(26_146_702L)}, only on a network without a data limit (usually Wi-Fi).",
        )
        assertNowhere("two models")
        assertNowhere("382")

        modelStore(app).consent()
        modelStore(app).noteAsked()
        read()
        val waiting = "Waiting for a network without a data limit: ${size(26_146_702L)} to download"
        compose.onAllNodesWithText(waiting).assertCountEquals(2)
        assertWhole(waiting)
        assertNowhere("382")

        put("htd_16k.onnx.part", 9_000_000)
        read()
        val underWay = "Downloading: ${size(9_000_000L)} of ${size(26_146_702L)}"
        compose.onAllNodesWithText(underWay).assertCountEquals(2)
        assertWhole(underWay)
        assertNowhere("382")
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun aDownloadThatMayNotGoOnSaysWhatItWaitsForAndHowMuchIsLeft() {
        updated()
        show()
        modelStore(app).consent()
        put("htd_16k.onnx.part", 9_000_000)
        val left = size(26_146_702L - 9_000_000L)
        for (reach in listOf(RequestReach.METERED, RequestReach.NONE)) {
            read(reach)
            assertWhole("Wartet auf ein Netz ohne Datenlimit: noch $left")
            assertNowhere("Wird heruntergeladen")
        }
        // With the switch on any network will do, and only the lack of one stops it.
        settingsStore(app).modelsMetered = true
        read(RequestReach.METERED)
        assertWhole("Wird heruntergeladen: ${size(9_000_000L)} von ${size(26_146_702L)}")
        read(RequestReach.NONE)
        assertWhole("Wartet auf ein Netz: noch $left")
        assertNowhere("Wird heruntergeladen")
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun theGermanNoticeAfterAnUpgradeNames26Mb() {
        updated()
        show()
        assertWhole("Neues Songtext-Modell nicht heruntergeladen")
        assertWhole(
            "Um Songtexte auf dem Handy selbst zu takten, fehlt der App noch ein Teil der " +
                "Modelle: ${size(26_146_702L)}, nur in einem Netz ohne Datenlimit (meist WLAN).",
        )
        assertNowhere("382")

        modelStore(app).consent()
        read()
        val waiting = "Wartet auf ein Netz ohne Datenlimit: noch ${size(26_146_702L)}"
        compose.onAllNodesWithText(waiting).assertCountEquals(2)
        assertWhole(waiting)
        put("htd_16k.onnx.part", 9_000_000)
        read()
        assertWhole("Wird heruntergeladen: ${size(9_000_000L)} von ${size(26_146_702L)}")
        assertNowhere("382")
    }

    @Test
    fun aNewInstallDoesNotFallBackToWaitingBetweenFiles() {
        show()
        val total = Manifest.PINNED.totalSize
        assertWhole("Lyrics models not downloaded")
        assertWhole("${size(total)}, only on a network without a data limit (usually Wi-Fi).")
        modelStore(app).consent()
        modelStore(app).noteAsked()
        read()
        compose
            .onAllNodesWithText("Waiting for a network without a data limit")
            .assertCountEquals(2)

        // The aligner has arrived, of the separator there is no byte yet.
        updated()
        read()
        compose
            .onAllNodesWithText("Downloading: ${size(356_188_273L)} of ${size(total)}")
            .assertCountEquals(2)
        assertNowhere("Waiting for a network")
    }
}
