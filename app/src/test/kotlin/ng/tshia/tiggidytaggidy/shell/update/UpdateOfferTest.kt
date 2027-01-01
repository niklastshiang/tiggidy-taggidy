package ng.tshia.tiggidytaggidy.shell.update

import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.shell.list.ListScreen
import ng.tshia.tiggidytaggidy.shell.list.ListState
import ng.tshia.tiggidytaggidy.shell.list.ThumbnailLoader
import ng.tshia.tiggidytaggidy.shell.list.mainState
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The card above the songs that asks once (SPEC-auto-update 2 and 7). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class UpdateOfferTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val done = mutableListOf<String>()
    private var list by mutableStateOf<ListState>(mainState())
    private var offer by
        mutableStateOf<UpdateOffer?>(UpdateOffer({ done += "yes" }, { done += "no" }))

    private fun show() = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            ListScreen(
                list,
                ThumbnailLoader { null },
                onOpenSong = {},
                onOpenSettings = {},
                onToggleFilter = {},
                onToggleExisting = {},
                onFix = {},
                onCancel = {},
                onStartSync = {},
                updateOffer = offer,
            )
        }
    }

    @Test
    fun theCardOffersBothAnswers() {
        show()
        compose.onNodeWithText("Updates by themselves?").assertExists()
        compose.onNodeWithText("Turn on").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("No thanks").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("yes", "no"), done)
    }

    @Test
    fun withoutAnOfferThereIsNoCard() {
        offer = null
        show()
        compose.onNodeWithText("Updates by themselves?").assertDoesNotExist()
    }

    @Test
    fun theCardIsAboveTheSongsOnlyNotAboveTheSuggestions() {
        list = mainState().copy(onlySuggestions = true)
        show()
        compose.onNodeWithText("Updates by themselves?").assertDoesNotExist()
    }

    @Test
    fun turningItOnWithoutThePermissionOpensAndroidsPageForThisApp() {
        updateSwitch(compose.activity, allowed = true) { done += "wanted $it" }(true)
        assertNull(shadowOf(compose.activity).nextStartedActivity)
        val switch = updateSwitch(compose.activity, allowed = false) { done += "wanted $it" }
        switch(false)
        assertNull(shadowOf(compose.activity).nextStartedActivity)
        switch(true)
        val page = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, page.action)
        assertEquals("package:${compose.activity.packageName}", page.data.toString())
        assertEquals(listOf("wanted true", "wanted false", "wanted true"), done)
    }

    @Test
    fun aPhoneWithoutThatPageKeepsTheSwitch() {
        shadowOf(compose.activity.application).checkActivities(true)
        updateSwitch(compose.activity, allowed = false) { done += "wanted $it" }(true)
        assertEquals(listOf("wanted true"), done)
    }
}
