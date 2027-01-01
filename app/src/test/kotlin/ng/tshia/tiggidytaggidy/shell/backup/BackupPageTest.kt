package ng.tshia.tiggidytaggidy.shell.backup

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import ng.tshia.tiggidytaggidy.backup.HEAD
import ng.tshia.tiggidytaggidy.backup.RestoreLeft
import ng.tshia.tiggidytaggidy.shell.settings.PAGE_PICTURE_TAG
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The page "Backup" (SPEC-backup 5, 11 and 17). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class BackupPageTest {
    @get:Rule val compose = createComposeRule()

    private val saves = mutableListOf<String?>()
    private val settled = mutableListOf<Pair<String, String?>>()
    private var opens = 0
    private var connects = 0
    private var undos = 0

    private fun show(state: BackupState, connects: Boolean = true) = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            BackupPage(
                state,
                BackupActions(
                    save = { saves += it },
                    open = { opens++ },
                    connect = if (connects) ({ this.connects++ }) else null,
                    settle = { folder, now -> settled += folder to now },
                    undo = { undos++ },
                ),
                onBack = {},
            )
        }
    }

    private fun tap(text: String) = compose.onNodeWithText(text).performClick()

    @Test
    fun withoutAKeyThereIsNothingToChooseAndSavingIsOneTap() {
        show(BackupState())
        compose.onNodeWithTag(PAGE_PICTURE_TAG).assertExists()
        compose.onNodeWithText("Save the AcoustID key too").assertDoesNotExist()
        compose.onNodeWithText("Undo").assertDoesNotExist()
        compose.onNodeWithText("Everything is back").assertDoesNotExist()
        compose
            .onNodeWithText("Copy your music folders yourself, with the .lrc files")
            .assertExists()
        tap("Save backup")
        tap("Open backup")
        assertEquals(listOf<String?>(null), saves)
        assertEquals(1, opens)
    }

    @Test
    fun theKeyNeedsAPasswordTwiceAndIsOffAgainAfterwards() {
        show(BackupState(keyThere = true))
        val switch = compose.onNode(isToggleable() and hasText("Save the AcoustID key too"))
        val save = compose.onNodeWithText("Save backup")
        switch.assertIsOff().performClick()
        save.assertIsNotEnabled()
        val first = compose.onNodeWithText("Password")
        first.performTextInput("1234567")
        compose.onNodeWithText("Password once more").performTextInput("1234567")
        // Seven characters are one too few, also when they are the same.
        compose.onNodeWithText("At least 8 characters.", substring = true).assertExists()
        save.assertIsNotEnabled()
        first.performTextInput("8")
        compose.onNodeWithText("The two passwords differ.", substring = true).assertExists()
        save.assertIsNotEnabled()
        compose.onNodeWithText("Password once more").performTextInput("8")
        save.assertIsEnabled().performClick()
        assertEquals(1, saves.size)
        assertEquals("12345678", saves.single())
        switch.assertIsOff()
        save.performClick()
        assertEquals(null, saves.last())
    }

    @Test
    fun aPasswordIsNeverShown() {
        show(BackupState(keyThere = true))
        tap("Save the AcoustID key too")
        compose.onNodeWithText("Password").performTextInput("correct horse")
        compose
            .onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Password) and hasText("Password"),
            )
            .assertExists()
        // The field tells Android what is typed, marked as a password: what counts is what it
        // draws.
        val drawn = mutableListOf<TextLayoutResult>()
        val field =
            compose
                .onNode(
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.Password) and
                        hasText("correct horse"),
                    useUnmergedTree = true,
                )
                .fetchSemanticsNode()
        val _ = field.config[SemanticsActions.GetTextLayoutResult].action!!(drawn)
        assertEquals("•".repeat(13), drawn.single().layoutInput.text.text)
    }

    @Test
    fun afterARestoreWhatIsMissingHasItsWay() {
        show(
            BackupState(
                left =
                    RestoreLeft(
                        HEAD,
                        listOf("Music/Books/", "Music/Memos/"),
                        listOf("a.mp3", "b.mp3"),
                        connect = true,
                    ),
                folders = listOf("Music/", "Music/Audiobooks/"),
            ),
        )
        val day =
            DateUtils.formatDateTime(
                RuntimeEnvironment.getApplication(),
                HEAD.created,
                DateUtils.FORMAT_SHOW_DATE,
            )
        compose.onNodeWithText("Almost everything is back").assertExists()
        compose.onNodeWithText("The backup of $day is restored.", substring = true).assertExists()
        tap("Connect")
        assertEquals(1, connects)
        compose.onNodeWithText("a.mp3").assertDoesNotExist()
        tap("Show")
        compose.onNodeWithText("b.mp3").assertExists()
        tap("Hide")
        compose.onNodeWithText("a.mp3").assertDoesNotExist()
        compose.onNodeWithContentDescription("Choose the folder for Music/Books").performClick()
        tap("Cancel")
        assertEquals(emptyList<Any>(), settled)
        compose.onNodeWithContentDescription("Choose the folder for Music/Books").performClick()
        tap("Music/Audiobooks")
        compose.onNodeWithContentDescription("Choose the folder for Music/Memos").performClick()
        tap("There is no such folder any more")
        assertEquals(
            listOf("Music/Books/" to "Music/Audiobooks/", "Music/Memos/" to null),
            settled,
        )
        tap("Undo")
        assertEquals(1, undos)
    }

    @Test
    fun withNothingMissingEverythingIsBack() {
        // A build without the app's key cannot connect, so it does not say that this is missing.
        show(
            BackupState(left = RestoreLeft(HEAD, emptyList(), emptyList(), connect = true)),
            connects = false,
        )
        compose.onNodeWithText("Everything is back").assertExists()
        compose.onNodeWithText("Still missing").assertDoesNotExist()
        compose.onNodeWithText("AcoustID").assertDoesNotExist()
    }

    @Test
    fun atWorkNothingElseCanBeStarted() {
        show(BackupState(busy = true, note = BackupNote.SAVED))
        compose.onNodeWithText("One moment…").assertExists()
        compose.onNodeWithText("The backup is saved.").assertDoesNotExist()
        compose.onNodeWithText("Save backup").assertIsNotEnabled()
        compose.onNodeWithText("Open backup").assertIsNotEnabled()
    }

    @Test
    fun whatCameOfATapIsSaid() {
        val notes =
            mapOf(
                BackupNote.SAVED to "The backup is saved.",
                BackupNote.NOT_SAVED to
                    "The backup could not be saved. Choose another place for it.",
                BackupNote.NOT_SAVED_NO_SONGS to
                    "The app cannot see your songs, so the backup was not saved. " +
                        "It needs access to your music, which you allow in the Android settings.",
                BackupNote.NOT_RESTORED to
                    "The backup could not be restored. Everything is as before.",
                BackupNote.UNDONE to "Everything is as it was before you restored.",
                BackupNote.FAILED to "That did not work. Your music files are unchanged.",
            )
        assertEquals(BackupNote.entries.toSet(), notes.keys)
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                Column {
                    for (note in notes.keys) Said(BackupState(note = note))
                }
            }
        }
        for (text in notes.values) compose.onNodeWithText(text).assertExists()
    }
}
