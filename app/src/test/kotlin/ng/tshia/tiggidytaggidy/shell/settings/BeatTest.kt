package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The moving pictures of the settings (SPEC-lively-look 3, 4), really drawn. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h400dp-xhdpi")
class BeatTest {
    @get:Rule val compose = createComposeRule()

    private var place by mutableStateOf(SettingsPlace.BAR)
    private var state by mutableStateOf(everySetting())
    private var beat by mutableStateOf(Beat.Rest)

    private fun show() = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            Picture(
                placeDrawing(place, state, doing(run = true)) { beat },
                Modifier.size(320.dp, 160.dp).testTag("picture"),
            )
        }
    }

    private fun pixels(): List<Int> {
        compose.waitForIdle()
        val image = compose.onNodeWithTag("picture").captureToImage().asAndroidBitmap()
        val all = IntArray(image.width * image.height)
        image.getPixels(all, 0, image.width, 0, 0, image.width, image.height)
        return all.toList()
    }

    @Test
    fun atRestAMovementIsAtItsBeginningWhateverItsTurn() {
        assertFalse(Beat.Rest.moves)
        assertEquals(0f, Beat.Rest.at(1_000, later = 300))
        assertEquals(0, Beat.Rest.round(1_000))
        assertEquals(0.25f, Beat(1_250).at(1_000), 0.001f)
        assertEquals(0.95f, Beat(1_250).at(1_000, later = 300), 0.001f)
        assertEquals(2, Beat(2_250).round(1_000))
    }

    @Test
    fun aHumpGoesUpAndDownOnce() {
        assertEquals(0f, hump(0.2f, 0.2f, 0.6f))
        assertEquals(1f, hump(0.4f, 0.2f, 0.6f), 0.001f)
        assertEquals(0f, hump(0.7f, 0.2f, 0.6f))
    }

    @Test
    fun aPictureOffTheScreenOrWithoutMotionStandsStill() {
        val beats = Beats { 500L }
        assertTrue(beats.beat(seen = true).moves)
        assertFalse(beats.beat(seen = false).moves)
        assertFalse(Beats { -1L }.beat(seen = true).moves)
    }

    @Test
    fun everyPictureMovesThatHasSomethingToMove() {
        state = everySetting().copy(leftOutFolders = 1)
        show()
        // AcoustID is not connected here: its picture has nothing to say and stands still.
        for (shown in SettingsPlace.entries - SettingsPlace.ACOUSTID) {
            place = shown
            beat = Beat.Rest
            val still = pixels()
            assertTrue("${shown.name} is drawn", still.toSet().size > 1)
            val moments = listOf(700L, 1_900L, 2_600L, 3_700L)
            val moved = moments.count {
                beat = Beat(it)
                pixels() != still
            }
            assertTrue("${shown.name} moves", moved > 0)
        }
    }

    @Test
    fun whatTheOwnerSetsIsSeenInThePicture() {
        show()
        val on = everySetting()
        val changes =
            mapOf(
                SettingsPlace.BAR to on.copy(bar = on.bar.map { it.copy(on = !it.on) }),
                SettingsPlace.COVER to on.copy(coverQuality = CoverQuality.HUGE),
                SettingsPlace.WORK to on.copy(writeMode = WriteMode.AUTOMATIC),
                SettingsPlace.LEAVE_OUT to on.copy(leftOutSongs = 3),
                SettingsPlace.LOOK to on.copy(grouping = Grouping.MONTH),
                SettingsPlace.UNDO to on.copy(undoSteps = 0, undoBytes = 0),
            )
        for ((shown, changed) in changes) {
            place = shown
            state = on
            val before = pixels()
            state = changed
            assertFalse(shown.name, before == pixels())
        }
    }
}
