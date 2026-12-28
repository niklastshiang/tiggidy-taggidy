package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The pages behind the tiles: every setting is on exactly one (SPEC-settings-tiles 3, 4). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SettingsPageTest {
    @get:Rule val compose = createComposeRule()

    private var place by mutableStateOf(SettingsPlace.BAR)
    private var state by mutableStateOf(everySetting())
    private var backs = 0

    private fun show(actions: PageActions = PageActions()) = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            SettingsPage(place, state, actions, { backs++ }, details = doing())
        }
    }

    /** A text of every setting of release 8, by the page that has it. */
    private val settings =
        mapOf(
            SettingsPlace.BAR to
                listOf(
                    "Title",
                    "Artist",
                    "Album",
                    "Year",
                    "Track number",
                    "Fill in missing covers",
                    "Subgenre",
                    "Mood",
                    "BPM",
                    "Synced lyrics",
                    "Quality",
                ),
            SettingsPlace.COVER to listOf("Improve existing covers", "Cover quality"),
            SettingsPlace.LYRICS to
                listOf(
                    "Check LRCLIB’s times on the phone",
                    "Clean up lyrics",
                    "Lyrics models",
                ),
            SettingsPlace.WORK to
                listOf(
                    "Ask first",
                    "Just do it",
                    "Also work on existing songs",
                    "Also look for new songs every",
                    "“Work on songs now” may use mobile data",
                ),
            // New in release 9, and a page of its own (LeaveOutPageTest).
            SettingsPlace.LEAVE_OUT to emptyList(),
            SettingsPlace.GENRE_MOOD to listOf("Genre and mood models"),
            SettingsPlace.ACOUSTID to listOf("Connect AcoustID"),
            SettingsPlace.LOOK to listOf("Colours", "Group new songs by"),
            // New in release 12, and a page of its own (BackupPageTest).
            SettingsPlace.BACKUP to emptyList(),
            SettingsPlace.UNDO to listOf("Delete undo data"),
            SettingsPlace.RUNNING to listOf("What the app is doing"),
            SettingsPlace.SETUP to listOf("Music access", "Battery"),
            SettingsPlace.ABOUT to
                listOf(
                    "The app, its libraries and the models",
                    "News after an update",
                    "What is new",
                ),
        )

    @Test
    fun everySettingIsOnItsPageAndOnNoOther() {
        assertEquals(SettingsPlace.entries.toSet(), settings.keys)
        show()
        for (page in SettingsPlace.entries) {
            place = page
            compose.waitForIdle()
            val shown =
                settings.values.flatten().filter {
                    compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()
                }
            assertEquals(page.name, settings.getValue(page), shown)
        }
    }

    @Test
    fun everyPageHasItsNameItsPictureAndTheWayBack() {
        val app = RuntimeEnvironment.getApplication()
        show()
        for ((index, page) in SettingsPlace.entries.withIndex()) {
            place = page
            compose.waitForIdle()
            compose.onNodeWithText(app.getString(page.title)).assertExists()
            compose.onNodeWithTag(PAGE_PICTURE_TAG).assertExists()
            compose.onNodeWithContentDescription(app.getString(R.string.song_back)).performClick()
            assertEquals(index + 1, backs)
        }
    }

    @Test
    fun aChangeIsReportedAtOnce() {
        val fills = mutableListOf<Boolean>()
        val bars = mutableListOf<Any>()
        val improves = mutableListOf<Boolean>()
        show(
            PageActions(
                bar = { item, on -> bars += item to on },
                coverFill = { fills += it },
                coverImprove = { improves += it },
            ),
        )
        compose.onNodeWithText("Fill in missing covers").performClick()
        place = SettingsPlace.COVER
        compose.onNodeWithText("Improve existing covers").performClick()
        assertEquals(listOf(false), fills)
        assertEquals(listOf(false), improves)
        assertEquals(emptyList<Any>(), bars)
    }
}
