package ng.tshia.tiggidytaggidy.shell.leaveout

import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ng.tshia.tiggidytaggidy.library.LeftOutSong
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The page "Leave out" (SPEC-leave-out 9 to 11 and 13). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class LeaveOutPageTest {
    @get:Rule val compose = createComposeRule()

    private val folders = mutableListOf<Pair<String, Boolean>>()
    private val opened = mutableListOf<String>()
    private val back = mutableListOf<Uri>()

    private fun show(state: LeaveOutState) = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            LeaveOutPage(
                state,
                onBack = {},
                onFolder = { path, on -> folders += path to on },
                onOpen = { opened += it },
                onBringBack = { back += it },
            )
        }
    }

    private fun switch(name: String) =
        compose.onNode(isToggleable() and hasContentDescription(name))

    @Test
    fun aFolderHasItsCountAndASwitchThatIsOffWhenItIsLeftOut() {
        show(
            LeaveOutState(
                listOf(
                    FolderRow("Music/", 5),
                    FolderRow("Music/Books/", 1, out = true, opens = true, open = true),
                    FolderRow("Music/Books/One/", 1, within = "Music/Books/"),
                    FolderRow("Download/", 0, opens = true),
                ),
            ),
        )
        compose.onNodeWithText("5 songs").assertExists()
        compose.onNodeWithText("Left out: 1 song").assertExists()
        compose.onNodeWithText("Left out with Music/Books").assertExists()
        switch("Music").assertIsOn().performClick()
        switch("Music/Books").assertIsOff().performClick()
        switch("Music/Books/One").assertIsOff().assertIsNotEnabled()
        assertEquals(listOf("Music/" to false, "Music/Books/" to true), folders)
        compose.onNodeWithText("Left out: 1 song", useUnmergedTree = true).performClick()
        compose.onNodeWithText("0 songs", useUnmergedTree = true).performClick()
        assertEquals(listOf("Music/Books/", "Download/"), opened)
    }

    @Test
    fun aSongIsNamedAndBroughtBack() {
        show(
            LeaveOutState(
                songs =
                    listOf(
                        LeftOutSong(TestRows.uri(1), "Rain sounds", "Nature"),
                        LeftOutSong(TestRows.uri(2), "Untitled", " "),
                    ),
            ),
        )
        compose.onNodeWithText("Nature").assertExists()
        compose.onNodeWithText("Unknown artist").assertExists()
        compose.onNodeWithContentDescription("Bring Rain sounds back").performClick()
        assertEquals(listOf(TestRows.uri(1)), back)
    }

    @Test
    fun whatDidNotWorkIsSaidAndSpoken() {
        val folders = folderRows(counts = null, out = setOf("Music/Books/"), open = emptySet())
        show(LeaveOutState(folders, unreadable = true, failed = true))
        // No folder claims to have no songs.
        compose.onNodeWithText("0 songs", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Left out").assertExists()
        compose
            .onNodeWithText(
                "The folders cannot be read just now. Listed are only Music, Download and what is left out.",
            )
            .assertExists()
        compose.onNodeWithText("That could not be saved. Everything is as before.").assertExists()
        val spoken =
            SemanticsMatcher("is a live region") {
                it.config.getOrNull(SemanticsProperties.LiveRegion) != null
            }
        assertEquals(2, compose.onAllNodes(spoken).fetchSemanticsNodes().size)
    }
}
