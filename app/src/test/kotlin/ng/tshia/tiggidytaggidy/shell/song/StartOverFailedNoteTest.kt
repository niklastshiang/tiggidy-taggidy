package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The note after "Start over" for an error nobody expected, in English (review fix F8). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class StartOverFailedNoteTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun itSaysItDidNotWorkAndThatNothingWasChanged() {
        compose.setContent { TiggidyTheme(darkTheme = false) { StartOverNote(StartedOver.Failed) } }
        compose.onNodeWithText("That did not work. Nothing was changed.").assertExists()
    }
}

/** The same in German. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
class StartOverFailedNoteGermanTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun itSaysItDidNotWorkAndThatNothingWasChanged() {
        compose.setContent { TiggidyTheme(darkTheme = false) { StartOverNote(StartedOver.Failed) } }
        compose.onNodeWithText("Das hat nicht geklappt. Geändert wurde nichts.").assertExists()
    }
}
