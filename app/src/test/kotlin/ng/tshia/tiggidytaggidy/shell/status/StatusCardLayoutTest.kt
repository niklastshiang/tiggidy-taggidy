package ng.tshia.tiggidytaggidy.shell.status

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import ng.tshia.tiggidytaggidy.library.RunReason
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
import org.robolectric.annotation.GraphicsMode

/**
 * The status card in every state (SPEC-status 1, 2), in native graphics so that text has its real
 * widths, in English and German at font scale 1.0 and 2.0: every text shows whole inside the
 * screen's width and the button stays whole. The pictures go to `app/build/pictures/app-shell-80/`
 * for the eye. The timing state is the list's own progress card and "Done" has no card.
 */
abstract class StatusCardLayoutBase(private val lang: String) {
    @get:Rule val compose = createComposeRule()

    private val states: List<Pair<String, StatusCardState>> =
        listOf(
            "paused" to StatusCardState.Paused,
            "working" to StatusCardState.Working(7, 40),
            "working-reasons" to
                StatusCardState.Working(7, 740, RunReason.entries.associateWith { 148 }),
            "working-looking" to StatusCardState.Working(0, null),
            "charger" to StatusCardState.WaitingForCharger(729, alsoNetwork = false),
            "charger-network" to StatusCardState.WaitingForCharger(729, alsoNetwork = true),
            "charger-lookups-go-on" to
                StatusCardState.WaitingForCharger(729, alsoNetwork = false, lookupsGoOn = true),
            "network" to StatusCardState.WaitingForNetwork(1),
            "network-tap" to StatusCardState.WaitingForNetwork(729, tapHelps = true),
            "offline" to StatusCardState.WaitingForNetwork(729, offline = true),
            "break" to StatusCardState.ShortBreak(729, 1_154),
            "break-one" to StatusCardState.ShortBreak(1, null),
            "models" to StatusCardState.ModelsMissing(729),
            "models-one" to StatusCardState.ModelsMissing(1),
            "cannot-tell" to StatusCardState.CannotTell,
            "low-battery" to StatusCardState.StoppedAtLowBattery(18, 729),
            "silent" to
                StatusCardState.ServiceSilent("Cover Art Archive", 729, AsksAgain.NewSongOrTap),
            "silent-minutes" to
                StatusCardState.ServiceSilent("MusicBrainz genres", 1, AsksAgain.InMinutes(15)),
            "owner" to StatusCardState.WaitingForOwner(729),
            "write-access" to StatusCardState.GettingWriteAccess(729),
            "refused" to StatusCardState.SongsCannotBeWritten(729),
            "write-access-one" to StatusCardState.GettingWriteAccess(1),
            "refused-one" to StatusCardState.SongsCannotBeWritten(1),
        )

    /** Every state that has a card of its own; the timing, hearing and done states have none. */
    private fun kind(state: StatusCardState): String =
        when (state) {
            is StatusCardState.Paused -> "1"
            is StatusCardState.Working -> "2"
            is StatusCardState.WaitingForCharger -> "5"
            is StatusCardState.WaitingForNetwork -> "6"
            is StatusCardState.ServiceSilent -> "7"
            is StatusCardState.WaitingForOwner -> "8"
            is StatusCardState.StoppedAtLowBattery -> "9"
            is StatusCardState.CannotTell -> "11"
            is StatusCardState.GettingWriteAccess -> "12"
            is StatusCardState.SongsCannotBeWritten -> "13"
            is StatusCardState.ShortBreak -> "14"
            is StatusCardState.ModelsMissing -> "15"
            is StatusCardState.Timing,
            is StatusCardState.Listening,
            is StatusCardState.Done -> "none"
        }

    private fun wholeText(node: SemanticsNodeInteraction) {
        val results = mutableListOf<TextLayoutResult>()
        val read = node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action
        assertTrue(read?.invoke(results) == true)
        val layout = results.single()
        assertFalse("text is cut off", layout.didOverflowHeight)
        assertFalse("text is ellipsized", layout.isLineEllipsized(layout.lineCount - 1))
        assertTrue("text is wider than the screen", node.getBoundsInRoot().right <= 412.dp)
    }

    private fun check(scale: Float) {
        RuntimeEnvironment.setFontScale(scale)
        val shown = mutableStateOf<StatusCardState>(states.first().second)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                TiggidyTheme(darkTheme = false) {
                    Box(Modifier.fillMaxWidth()) { StatusCard(shown.value, onWorkNow = {}) }
                }
            }
        }
        for ((name, state) in states) {
            shown.value = state
            compose.waitForIdle()
            val text =
                statusText(RuntimeEnvironment.getApplication().resources, state) { "14:05" }!!
            wholeText(compose.onNodeWithText(text.title))
            wholeText(compose.onNodeWithText(text.sentence))
            if (text.button != null) {
                val label =
                    RuntimeEnvironment.getApplication()
                        .getString(
                            when (text.button) {
                                StatusButton.WORK_NOW ->
                                    ng.tshia.tiggidytaggidy.R.string.status_work_now
                                StatusButton.LOOK_THROUGH ->
                                    ng.tshia.tiggidytaggidy.R.string.list_sugg_look
                                else -> ng.tshia.tiggidytaggidy.R.string.list_grants_try_again
                            },
                        )
                val bounds = compose.onNodeWithText(label).getBoundsInRoot()
                assertTrue(
                    "the button is cut off: $bounds",
                    bounds.right <= 412.dp && bounds.left >= 0.dp,
                )
            }
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            val dir = File("build/pictures/app-shell-80").apply { mkdirs() }
            File(dir, "$lang-$name-scale${scale.toInt()}.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            assertEquals(name, true, image.height > 40)
        }
    }

    @Test
    fun theListHoldsEveryStateThatHasACardAndTheSingularOfTwelveAndThirteen() {
        val kinds = states.map { kind(it.second) }.toSet()
        assertEquals(setOf("1", "2", "5", "6", "7", "8", "9", "11", "12", "13", "14", "15"), kinds)
        assertEquals(1, states.count { it.second == StatusCardState.GettingWriteAccess(1) })
        assertEquals(1, states.count { it.second == StatusCardState.SongsCannotBeWritten(1) })
    }

    @Test fun everyStateShowsWholeAtFontScaleOne() = check(1f)

    @Test fun everyStateShowsWholeAtFontScaleTwo() = check(2f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xxhdpi")
class StatusCardLayoutEnglishTest : StatusCardLayoutBase("en")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h915dp-xxhdpi")
class StatusCardLayoutGermanTest : StatusCardLayoutBase("de")
