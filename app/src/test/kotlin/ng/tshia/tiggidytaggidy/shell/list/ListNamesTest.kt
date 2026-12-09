package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.clickTopLeft
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The line of the songs that may have a wrong name (SPEC-names 9; `release5/List.dc.html`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class ListNamesTest {
    @get:Rule val compose = createComposeRule()

    private var toggled = 0
    private val opened = mutableListOf<Uri>()

    private fun show(state: ListState) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                ListScreen(
                    state,
                    ThumbnailLoader { null },
                    onOpenSong = { opened += it },
                    onOpenSettings = {},
                    onToggleFilter = {},
                    onToggleExisting = {},
                    onFix = {},
                    onCancel = {},
                    onStartSync = {},
                    onToggleNames = { toggled++ },
                )
            }
        }
        compose.waitForIdle()
    }

    private val wrongNamed =
        listOf(
            row(1, "Concrete Sumer", "The Placeholder"),
            row(4, "Example Artist", "Lorem Lights"),
            row(6, "Midnight Sampel", "Demo Band"),
        )

    @Test
    fun theLineSaysHowManySongsMayHaveAWrongNameAndOpensThem() {
        show(mainState().copy(wrongNames = 3))
        compose
            .onNodeWithText("3 songs may have a wrong name")
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, toggled)
        compose.onNodeWithText("Tilidin").assertExists()
    }

    @Test
    fun oneSongIsOneSong() {
        show(mainState().copy(wrongNames = 1))
        compose.onNodeWithText("1 song may have a wrong name").assertExists()
    }

    @Test
    fun withoutSuchSongsThereIsNoLine() {
        show(mainState())
        compose.onNodeWithText("may have a wrong name", substring = true).assertDoesNotExist()
    }

    @Test
    fun theFilterShowsOnlyThoseSongsAndSaysHowToGoOn() {
        show(mainState().copy(wrongNames = 3, wrongNamed = wrongNamed))
        compose.onNodeWithText("May have a wrong name").assertExists()
        compose.onNodeWithText("Open a song to use the other name or keep its own.").assertExists()
        compose.onNodeWithText("3 songs").assertExists()
        compose.onNodeWithText("Midnight Sampel").assertExists()
        // Neither the list's other songs nor its line and title.
        compose.onNodeWithText("Tilidin").assertDoesNotExist()
        compose.onNodeWithText("3 songs may have a wrong name").assertDoesNotExist()
        // The row's middle is its marks, which explain themselves.
        compose.onNodeWithText("Example Artist").clickTopLeft()
        assertEquals(listOf(TestRows.uri(4)), opened)
    }

    @Test
    fun theFilterIsClosedWithItsButton() {
        show(mainState().copy(wrongNames = 3, wrongNamed = wrongNamed))
        compose.onNodeWithContentDescription("Close the filter").performClick()
        assertEquals(1, toggled)
    }
}
