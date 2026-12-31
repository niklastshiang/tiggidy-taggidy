package ng.tshia.tiggidytaggidy.shell.backup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.backup.HEAD
import ng.tshia.tiggidytaggidy.backup.RestorePreview
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.assertWeight
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** An open backup: why not, its password, the preview, and the setup's question (SPEC-backup). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class OpenFilePageTest {
    @get:Rule val compose = createComposeRule()

    private val log = mutableListOf<String>()
    private var file: OpenFile by mutableStateOf(OpenFile.Refused(Refusal.Damaged))
    private var state by mutableStateOf(BackupState(folders = listOf("Music/", "Music/Audio/")))

    private fun show() = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            OpenFilePage(
                state,
                file,
                OpenFileActions(
                    close = { log += "close" },
                    openOther = { log += "open" },
                    getNewVersion = { log += "get" },
                    unlock = { log += "unlock $it" },
                    choose = { folder, now -> log += "$folder is $now" },
                    restore = { log += "restore" },
                ),
            )
        }
    }

    private fun sees(text: String) = compose.onNodeWithText(text).assertExists()

    private fun button(text: String) = compose.onNode(hasClickAction() and hasText(text))

    private val preview =
        RestorePreview(
            linkedMapOf("Music/Memos/" to true, "Music/Books/" to false),
            leftOutSongs = 1,
            leftOutFound = 1,
            found = 721,
            notFound = 13,
            unknownSettings = 2,
            mode = WriteMode.AUTOMATIC,
            connected = true,
            withKey = false,
        )

    @Test
    fun everyRefusalSaysWhyAndHasAWayOn() {
        val cards =
            listOf(
                Triple(Refusal.NotABackup, "This is not a backup", "Open another file"),
                Triple(Refusal.Damaged, "This file is damaged", "Open another file"),
                Triple(Refusal.Unreadable, "This file cannot be read", "Open another file"),
                Triple(Refusal.NoSongs, "The app cannot see your songs", "Open backup"),
                Triple(
                    Refusal.Newer("14.0"),
                    "This backup is newer than your app",
                    "Get the new version",
                ),
            )
        show()
        for ((why, title, action) in cards) {
            file = OpenFile.Refused(why)
            sees(title)
            button(action).performClick()
        }
        compose
            .onNodeWithText(
                "It comes from version 14.0, this is version ${BuildConfig.VERSION_NAME}.",
                substring = true,
            )
            .assertExists()
        assertEquals(listOf("open", "open", "open", "open", "get"), log)
        compose.onNodeWithText("Cancel").assertDoesNotExist()
    }

    @Test
    fun thePasswordIsAskedForAndAWrongOneIsSaid() {
        file = OpenFile.Locked(HEAD)
        show()
        sees("From version 12.0, with a password")
        compose.onNodeWithText("The password is not right.").assertDoesNotExist()
        button("Continue").assertIsNotEnabled()
        compose.onNodeWithText("Password").performTextInput("correct house")
        button("Continue").assertIsEnabled().performClick()
        assertEquals(listOf("unlock correct house"), log)
        file = OpenFile.Locked(HEAD, wrong = true)
        compose.onNodeWithText("The password is not right.", substring = true).assertExists()
    }

    @Test
    fun thePreviewSaysWhatRestoringWouldDo() {
        file = OpenFile.Shown(HEAD, 734, preview)
        show()
        sees("From version 12.0, 734 songs")
        sees(
            "They replace the ones on this phone, “Just do it” included. " +
                "2 settings are new to this version and stay out.",
        )
        sees("Connect again afterwards")
        sees("Music/Memos")
        sees("It is here, too")
        sees("It is not here")
        sees("1 single song")
        sees("Found: 1")
        sees("721 of 734 found")
        sees("13 not here yet")
        val note = "While a folder is open, the app works as “Ask first”."
        compose.onNodeWithText(note, substring = true).assertExists()
        compose.onNodeWithContentDescription("Choose the folder for Music/Books").performClick()
        // Whether it is gone for good is asked after the restore.
        compose.onNodeWithText("There is no such folder any more").assertDoesNotExist()
        compose.onNodeWithText("Music/Audio").performClick()
        assertEquals(listOf("Music/Books/ is Music/Audio/"), log)
        file = OpenFile.Shown(HEAD, 734, preview, mapOf("Music/Books/" to "Music/Audio/"))
        sees("Here it is Music/Audio")
        compose.onNodeWithText(note, substring = true).assertDoesNotExist()
        button("Cancel").assertWeight(ButtonWeight.QUIET).performClick()
        button("Restore").assertWeight(ButtonWeight.PREFERRED).performClick()
        assertEquals(listOf("close", "restore"), log.drop(1))
        state = state.copy(busy = true)
        button("Cancel").assertIsNotEnabled()
        button("Restore").assertIsNotEnabled()
    }

    @Test
    fun aBackupWithLittleInItSaysOnlyThat() {
        file =
            OpenFile.Shown(
                HEAD,
                0,
                RestorePreview(emptyMap(), 0, 0, 0, 0, 0, null, connected = true, withKey = true),
            )
        state = BackupState()
        show()
        sees("They replace the ones on this phone.")
        sees("The key comes along")
        sees("No song has anything to restore")
        compose.onNodeWithText("Leave out").assertDoesNotExist()
        compose.onNodeWithText("not here yet", substring = true).assertDoesNotExist()
    }

    @Test
    fun withoutFoldersThereIsNothingToChoose() {
        file = OpenFile.Shown(HEAD, 734, preview.copy(mode = WriteMode.MANUAL, connected = false))
        state = BackupState()
        show()
        compose.onNodeWithText("AcoustID").assertDoesNotExist()
        compose.onNodeWithText("While a folder is open", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Choose the folder for Music/Books").performClick()
        sees("The app sees no folder with songs yet.")
    }

    @Test
    @Config(qualifiers = "+de", fontScale = 2f)
    fun withLargeLettersTheTwoButtonsStandOneAboveTheOther() {
        file = OpenFile.Shown(HEAD, 734, preview)
        show()
        val restore = button("Wiederherstellen").assertHeightIsAtLeast(48.dp)
        val cancel = button("Abbrechen").assertHeightIsAtLeast(48.dp)
        assertTrue(
            restore.getUnclippedBoundsInRoot().bottom <= cancel.getUnclippedBoundsInRoot().top,
        )
    }

    @Test
    fun theSetupsQuestionHasTwoAnswers() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                BackupWelcome(state, { log += "open" }, { log += "without" })
            }
        }
        sees("Been here before?")
        button("Open backup").assertWeight(ButtonWeight.LEVEL).performClick()
        button("Begin without a backup").assertWeight(ButtonWeight.LEVEL).performClick()
        assertEquals(listOf("open", "without"), log)
        state = state.copy(busy = true)
        button("Begin without a backup").assertIsNotEnabled()
    }
}
