package ng.tshia.tiggidytaggidy.shell.wrapup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import java.time.LocalDate
import java.time.ZoneOffset
import ng.tshia.tiggidytaggidy.shell.list.ListScreen
import ng.tshia.tiggidytaggidy.shell.list.ThumbnailLoader
import ng.tshia.tiggidytaggidy.shell.list.mainState
import ng.tshia.tiggidytaggidy.shell.log.LogScreen
import ng.tshia.tiggidytaggidy.shell.log.LogState
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The cards that lead to the pages (SPEC-wrap-up 13, 14). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class WrapUpWaysInTest {
    @get:Rule val compose = createComposeRule()

    private var opened = 0
    private var put = 0
    private val thumbnails = ThumbnailLoader { null }
    private val here = WrapUpOffer(WrapFixtures.full, { opened++ }, { put++ })

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { TiggidyTheme(darkTheme = false) { content() } }
        compose.waitForIdle()
    }

    @Composable
    private fun List(offer: WrapUpOffer?, suggestions: Boolean) =
        ListScreen(
            mainState().copy(onlySuggestions = suggestions),
            thumbnails,
            onOpenSong = {},
            onOpenSettings = {},
            onToggleFilter = {},
            onToggleExisting = {},
            onFix = {},
            onCancel = {},
            onStartSync = {},
            wrapUp = offer,
        )

    @Test
    fun aboveTheSongsItOpensOrIsPutOffAndIsNotAmongTheSuggestions() {
        var offer by mutableStateOf<WrapUpOffer?>(here)
        var suggestions by mutableStateOf(false)
        show { List(offer, suggestions) }
        compose.onNodeWithText("Your Wrap-Up 2027 is here").assertIsDisplayed()
        compose.onNodeWithText("312 new songs · 1364 improvements").assertIsDisplayed()
        compose.onNodeWithText("Take a look").performClick()
        compose.onNodeWithText("Later").performClick()
        assertEquals(1 to 1, opened to put)
        suggestions = true
        compose.waitForIdle()
        compose.onNodeWithTag(WRAP_UP_CARD_TAG).assertDoesNotExist()
        suggestions = false
        offer = null
        compose.waitForIdle()
        compose.onNodeWithTag(WRAP_UP_CARD_TAG).assertDoesNotExist()
    }

    @Test
    fun theLogNamesTheDayAndTheNumbersSoFar() {
        val today = LocalDate.of(2027, 4, 2)
        val soFar = wrapUp(wrapSpanOn(today), today, ZoneOffset.UTC, WrapFixtures.facts)
        show {
            LogScreen(
                LogState(),
                thumbnails,
                onOpenSong = {},
                wrapUp = WrapUpOffer(soFar, { opened++ }),
            )
        }
        compose.onNodeWithText("Your Wrap-Up comes on June 21").assertIsDisplayed()
        compose.onNodeWithText("Later").assertDoesNotExist()
        compose.onNodeWithText("See it so far").performClick()
        assertEquals(1, opened)
    }
}
