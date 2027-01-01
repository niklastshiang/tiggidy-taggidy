package ng.tshia.tiggidytaggidy.shell.update

import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.shell.settings.PageActions
import ng.tshia.tiggidytaggidy.shell.settings.SettingsPage
import ng.tshia.tiggidytaggidy.shell.settings.SettingsPlace
import ng.tshia.tiggidytaggidy.shell.settings.everySetting
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import ng.tshia.tiggidytaggidy.update.UpdateProblem
import ng.tshia.tiggidytaggidy.update.UpdateWork
import ng.tshia.tiggidytaggidy.update.releaseOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The updates on the page "About" (SPEC-auto-update 1, 4 to 7; drawing `release16`). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3600dp-xhdpi")
class UpdatesOnAboutTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val done = mutableListOf<String>()
    private var updates by mutableStateOf<UpdateState?>(UpdateState())
    private val found = releaseOf("15.1")
    private val size
        get() = Formatter.formatShortFileSize(compose.activity, found.bytes)

    private fun show() {
        val actions =
            PageActions(
                updatesWanted = { done += "wanted $it" },
                lookForUpdates = { done += "look" },
                viewUpdate = { done += "view" },
                allowUpdates = { done += "allow" },
            )
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                val state = everySetting().copy(updates = updates)
                SettingsPage(SettingsPlace.ABOUT, state, actions, onBack = {})
            }
        }
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    private fun says(part: String) = compose.onNode(hasText(part, substring = true)).assertExists()

    private fun saysNot(part: String) =
        compose.onNode(hasText(part, substring = true)).assertDoesNotExist()

    @Test
    fun aBuildForAStoreHasNothingOfIt() {
        updates = null
        show()
        saysNot("pdates")
        saysNot("View")
        says("What is new")
    }

    @Test
    fun theSwitchAndTheSearchReport() {
        show()
        compose.onNodeWithText("Install updates by themselves").assertIsOff()
        says("Not looked for yet")
        tap("Install updates by themselves")
        tap("Look for updates now")
        assertEquals(listOf("wanted true", "look"), done)
        updates = UpdateState(wanted = true)
        compose.onNodeWithText("Install updates by themselves").assertIsOn()
        // The news keep their switch, once.
        compose.onNodeWithText("News after an update").assertExists()
    }

    @Test
    fun theRowSaysHowTheLastLookEnded() {
        show()
        updates = UpdateState(looking = true)
        says("Looking on GitHub")
        updates = UpdateState(checkedAt = 1_800_000_000_000L)
        says("Version ${BuildConfig.VERSION_NAME} is the newest")
        updates = UpdateState(checkedAt = 1L, problem = UpdateProblem.NO_ANSWER)
        says("GitHub gave no usable answer")
        saysNot("is the newest")
    }

    @Test
    fun aFoundVersionHasItsSizeAndOpensItsSheetOnATap() {
        updates = UpdateState(found = found, checkedAt = 1L)
        show()
        says("The download is $size.")
        saysNot("It comes by itself")
        tap("View")
        assertEquals(listOf("view"), done)
        updates = UpdateState(wanted = true, found = found, comesByItself = true)
        says("It comes by itself")
        says(size)
        updates = UpdateState(found = found, ready = true)
        says("Ready to install")
    }

    @Test
    fun whileItIsAtWorkTheCardSaysSoAndStillLeadsToTheSheet() {
        show()
        for ((work, text) in
            listOf(
                UpdateWork.Queued to "Starts as soon as there is internet",
                UpdateWork.Downloading(0, found.bytes) to "of $size downloaded",
                UpdateWork.WaitsForSong to "Waits until the song is written",
                UpdateWork.Installing to "Android closes the app for this",
            )) {
            updates = UpdateState(found = found, work = work)
            says(text)
            compose.onNodeWithText("View").assertExists()
        }
    }

    @Test
    fun everyProblemHasItsTextAndTheWayToTryAgain() {
        show()
        for ((problem, text) in
            listOf(
                UpdateProblem.DOWNLOAD to "The download did not work",
                UpdateProblem.NO_SPACE to "too little space",
                UpdateProblem.NOT_OURS to "does not belong to this app",
                UpdateProblem.INSTALL to "Android did not install the update",
            )) {
            updates = UpdateState(found = found, problem = problem)
            says(text)
            compose.onNodeWithText("View").assertExists()
        }
        // An older find stays although GitHub was silent now.
        updates = UpdateState(found = found, problem = UpdateProblem.NO_ANSWER)
        says("The download is $size.")
        says("GitHub gave no usable answer")
    }

    @Test
    fun withoutAndroidsPermissionTheWayToItIsThereOnce() {
        updates = UpdateState(wanted = true, allowed = false)
        show()
        tap("Allow installing")
        updates = UpdateState(allowed = false, found = found)
        says("Android wants your permission")
        // The sheet has the button then.
        saysNot("Allow installing")
        assertEquals(listOf("allow"), done)
        // Nobody wants an update: nothing to allow.
        updates = UpdateState(allowed = false)
        saysNot("Allow installing")
    }
}
