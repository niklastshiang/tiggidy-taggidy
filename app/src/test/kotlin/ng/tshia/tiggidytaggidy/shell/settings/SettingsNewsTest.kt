package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The settings' end (SPEC-whats-new 4, 5): the switch "News after an update", which is the window's
 * tick, and "What is new", which opens the window at any time.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SettingsNewsTest {
    @get:Rule val compose = createComposeRule()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("news-settings", Context.MODE_PRIVATE)
    private val lib = context.getSharedPreferences("news-settings-lib", Context.MODE_PRIVATE)

    private fun store() =
        SettingsStore(prefs, ExistingSongsStore(lib), CheckIntervalStore(lib)) { true }

    private fun state(wanted: Boolean) =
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
            modelBytes = 0L,
            modelsOnDisk = false,
            requirements = emptyList(),
            newsWanted = wanted,
        )

    private val changes = mutableListOf<Boolean>()
    private var opened = 0

    private fun show(wanted: Boolean) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SettingsScreen(
                    state(wanted),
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
                    onNewsWanted = { changes += it },
                    onWhatIsNew = { opened++ },
                )
            }
        }
    }

    @Test
    fun theTickIsSetUntilTheOwnerTakesItOutAndTheStoreKeepsIt() {
        assertTrue(store().newsWanted)
        assertTrue(store().snapshot().newsWanted)
        store().newsWanted = false
        assertFalse(store().newsWanted)
        assertFalse(
            buildSettingsState(
                    SettingsInput(
                        store().snapshot(),
                        CheckInterval.HOUR_1,
                        emptyMap(),
                        false,
                        ng.tshia.tiggidytaggidy.models.Manifest.PINNED,
                        emptyList(),
                    ),
                )
                .newsWanted,
        )
    }

    /** Since release 12 the two rows come first on "About" and have no heading of their own. */
    @Test
    fun theButtonAndTheSwitchAreTheFirstRowsOfAbout() {
        show(wanted = true)
        compose.onNodeWithText("News after an update").performScrollTo().assertIsOn()
        compose.onNodeWithText("What is new").performScrollTo()
        // Not the bounds: they are empty for what is scrolled off the screen.
        fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y
        val heading = compose.onNodeWithText("About").fetchSemanticsNode()
        assertTrue(heading.config.getOrNull(SemanticsProperties.Heading) != null)
        assertTrue(top("About") < top("What is new"))
        assertTrue(top("What is new") < top("News after an update"))
        assertTrue(top("News after an update") < top("Join in"))
    }

    @Test
    fun turningTheSwitchReportsItAndOffShowsOff() {
        show(wanted = false)
        compose.onNodeWithText("News after an update").performScrollTo().assertIsOff()
        compose.onNodeWithText("News after an update").performClick()
        assertEquals(listOf(true), changes)
    }

    @Test
    fun whatIsNewOpensTheWindow() {
        show(wanted = true)
        compose.onNodeWithText("What is new").performScrollTo().performClick()
        assertEquals(1, opened)
    }
}
