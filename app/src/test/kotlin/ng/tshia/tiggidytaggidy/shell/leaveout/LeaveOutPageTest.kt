package ng.tshia.tiggidytaggidy.shell.leaveout

import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ng.tshia.tiggidytaggidy.library.FolderChoices
import ng.tshia.tiggidytaggidy.library.LeftOutSong
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The page "Folders" (SPEC-folders 7 to 11, SPEC-leave-out 13). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class LeaveOutPageTest {
    @get:Rule val compose = createComposeRule()

    private val switched = mutableListOf<Pair<String, Boolean>>()
    private val settled = mutableListOf<Pair<Collection<String>, Boolean>>()
    private val back = mutableListOf<Uri>()

    private fun show(state: LeaveOutState) = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            LeaveOutPage(
                state,
                onBack = {},
                LeaveOutActions(
                    setTop = { path, on -> switched += path to on },
                    setFolders = { paths, on -> settled += paths to on },
                    bringBack = { back += it },
                ),
            )
        }
    }

    @Test
    fun onlyMusicAndDownloadHaveASwitch() {
        show(
            leaveOutState(
                mapOf("Music/" to 5, "Music/Books/" to 1, "Download/" to 2),
                FolderChoices(setOf("Download/")),
            ),
        )
        compose.onAllNodes(isToggleable()).assertCountEquals(2)
        compose.onNodeWithText("6 songs, with every folder in it").assertIsOn().performClick()
        compose.onNodeWithText("Left out: 2 songs").assertIsOff().performClick()
        assertEquals(listOf("Music/" to false, "Download/" to true), switched)
        compose.onNodeWithText("Music/Books").assertDoesNotExist()
    }

    @Test
    fun anExceptionIsTurnedRound() {
        show(
            leaveOutState(
                mapOf("Music/Albums/" to 3, "Download/Memos/" to 1, "Download/" to 2),
                FolderChoices(setOf("Music/", "Download/Memos/"), setOf("Music/Albums/")),
            ),
        )
        compose.onNodeWithText("Only 1 folder of it, 3 songs").assertIsOff()
        compose.onNodeWithText("2 songs, left out: 1 folder").assertIsOn()
        compose.onNodeWithText("Taken in: 3 songs").assertExists()
        compose.onNodeWithContentDescription("Leave out Music/Albums").performClick()
        compose.onNodeWithText("Left out: 1 song").assertExists()
        compose.onNodeWithContentDescription("Bring Download/Memos back").performClick()
        assertEquals(
            listOf(listOf("Music/Albums/") to false, listOf("Download/Memos/") to true),
            settled,
        )
    }

    @Test
    fun theSheetLeavesOutWhatIsTickedAndNothingBefore() {
        show(leaveOutState(mapOf("Music/A/In/" to 2, "Music/B/" to 1), FolderChoices()))
        compose.onNodeWithText("Take in a folder").assertDoesNotExist()
        compose.onNodeWithText("Leave out a folder").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Music/A/In").assertDoesNotExist()
        compose.onNodeWithContentDescription("Music/A: Show the folders in it").performClick()
        compose.onNodeWithText("Music/A/In").assertExists().performClick()
        compose.onNodeWithText("Music/B").performClick()
        assertEquals(emptyList<Pair<Collection<String>, Boolean>>(), settled)
        compose.onNodeWithText("Leave out 2 folders").performClick()
        assertEquals(setOf("Music/A/In/", "Music/B/"), settled.single().first.toSet())
        assertEquals(false, settled.single().second)
    }

    @Test
    fun aFolderIsTakenInThroughItsSheet() {
        show(leaveOutState(mapOf("Music/A/" to 2), FolderChoices(setOf("Music/"))))
        compose.onNodeWithText("Leave out a folder").assertDoesNotExist()
        compose.onNodeWithText("Take in a folder").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Music/A").performClick()
        compose.onNodeWithText("Take in 1 folder").performClick()
        assertEquals(
            listOf(listOf("Music/A/") to true),
            settled.map { it.first.toList() to it.second },
        )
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
        compose.onNodeWithText("Single song · Nature").assertExists()
        compose.onNodeWithText("Single song · Unknown artist").assertExists()
        compose.onNodeWithContentDescription("Bring Rain sounds back").performClick()
        assertEquals(listOf(TestRows.uri(1)), back)
    }

    @Test
    fun whatDidNotWorkIsSaidAndSpoken() {
        show(leaveOutState(null, FolderChoices(setOf("Music/Books/"))).copy(failed = true))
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
