package ng.tshia.tiggidytaggidy.shell.settings

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import java.io.File
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllNumbers
import ng.tshia.tiggidytaggidy.shell.setup.SetupState
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.SetupStepScreen
import ng.tshia.tiggidytaggidy.shell.setup.stepState
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws the mode step of the setup, the settings' section "Work" and the question of the switch, in
 * native graphics inside a Surface (as the shell does), light and dark, at font scale 1.0 and 2.0,
 * into `/home/niklas/.local/share/tiggidy-taggidy-wip/app-shell-76/` for the eye (drawings:
 * `docs/drawings/release7/setup-mode.html`, `settings-mode.html`). The asserts are only that
 * something was drawn.
 */
abstract class ModePictures(private val lang: String) {
    @get:Rule val compose = createComposeRule()

    private class Look(
        val content: @androidx.compose.runtime.Composable () -> Unit,
        val dark: Boolean,
        val scale: Float,
    )

    private var look by mutableStateOf<Look?>(null)
    private var set = false

    private fun settingsState(mode: WriteMode) =
        SettingsState(
            bar = BarItem.entries.map { BarSwitch(it, true) },
            grouping = Grouping.WEEK,
            coverQuality = CoverQuality.NICE,
            colours = ColourSource.ORIGINAL,
            colourBlock = ColourBlocks.VIOLET,
            workOnExisting = true,
            checkLyrics = false,
            interval = CheckInterval.HOUR_1,
            models = emptyList(),
            modelsConsented = true,
            modelBytes = 441_000_000L,
            modelsOnDisk = false,
            requirements = emptyList(),
            writeMode = mode,
        )

    private fun draw(
        name: String,
        dark: Boolean,
        scale: Float,
        scrollTo: String? = null,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        look = Look(content, dark, scale)
        if (!set) {
            set = true
            compose.setContent {
                val now = look ?: return@setContent
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, now.scale),
                ) {
                    TiggidyTheme(darkTheme = now.dark) {
                        Surface(
                            Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background,
                        ) {
                            now.content()
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        scrollTo?.let { compose.onNodeWithText(it, substring = true).performScrollTo() }
        compose.waitForIdle()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir =
            File("/home/niklas/.local/share/tiggidy-taggidy-wip/app-shell-76").apply { mkdirs() }
        val suffix = (if (dark) "dark" else "light") + (if (scale > 1f) "-scale2" else "")
        File(dir, "$lang-$name-$suffix.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(image.width > 0 && image.height > 200)
    }

    private fun every(
        name: String,
        scrollTo: String? = null,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        draw(name, dark = false, scale = 1f, scrollTo = scrollTo, content = content)
        draw(name, dark = true, scale = 1f, scrollTo = scrollTo, content = content)
        draw(name, dark = false, scale = 2f, scrollTo = scrollTo, content = content)
    }

    private fun setup(
        mode: WriteMode,
        state: SetupState.AtStep = stepState(SetupStep.WRITE_MODE),
        notSaved: Boolean = false,
    ) =
        @androidx.compose.runtime.Composable {
            SetupStepScreen(
                state,
                onFix = {},
                onAdvance = {},
                selectedMode = mode,
                modeNotSaved = notSaved,
            )
        }

    private fun settings(
        mode: WriteMode,
        switch: ModeSwitch = ModeSwitch(),
    ) =
        @androidx.compose.runtime.Composable {
            SettingsScreen(
                settingsState(mode),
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
                modeSwitch = switch,
            )
        }

    private val workHint: String
        get() =
            if (lang == "de") "Songtexte von LRCLIB am Handy prüfen"
            else "Check lyrics from LRCLIB on the phone"

    @Test fun setupAutomatic() = every("setup-auto", content = setup(WriteMode.AUTOMATIC))

    @Test fun setupManual() = every("setup-manual", content = setup(WriteMode.MANUAL))

    @Test
    fun setupNotSaved() =
        every("setup-not-saved", content = setup(WriteMode.MANUAL, notSaved = true))

    @Test
    fun settingsNoteNotSaved() =
        every(
            "settings-note-not-saved",
            scrollTo = workHint,
            content =
                settings(
                    WriteMode.MANUAL,
                    ModeSwitch(note = ModeNote(ModeNoteKind.STARTED_NOT_SAVED, 9)),
                ),
        )

    @Test
    fun settingsManual() =
        every("settings-manual", scrollTo = workHint, content = settings(WriteMode.MANUAL))

    @Test
    fun settingsAutomatic() =
        every("settings-auto", scrollTo = workHint, content = settings(WriteMode.AUTOMATIC))

    @Test
    fun settingsNoteStarted() =
        every(
            "settings-note",
            scrollTo = workHint,
            content =
                settings(
                    WriteMode.AUTOMATIC,
                    ModeSwitch(note = ModeNote(ModeNoteKind.STARTED, 9)),
                ),
        )

    @Test
    fun settingsNoteManualWithRun() =
        every(
            "settings-note-manual",
            scrollTo = workHint,
            content =
                settings(
                    WriteMode.MANUAL,
                    ModeSwitch(note = ModeNote(ModeNoteKind.MANUAL_RUN_GOES_ON)),
                ),
        )

    @Test
    fun question() =
        every(
            "question",
            content = settings(WriteMode.MANUAL, ModeSwitch(question = AcceptAllNumbers(9, 3))),
        )
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class ModePicturesEnglish : ModePictures("en")
