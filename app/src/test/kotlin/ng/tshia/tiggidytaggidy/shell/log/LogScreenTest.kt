package ng.tshia.tiggidytaggidy.shell.log

import android.net.Uri
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.duplicates.Whereabouts
import ng.tshia.tiggidytaggidy.library.ChangeItem
import ng.tshia.tiggidytaggidy.library.ChangeRecord
import ng.tshia.tiggidytaggidy.library.ChangeValue
import ng.tshia.tiggidytaggidy.library.ChangedItem
import ng.tshia.tiggidytaggidy.library.LrcChange
import ng.tshia.tiggidytaggidy.library.UndoStep
import ng.tshia.tiggidytaggidy.shell.Place
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.list.GroupLabel
import ng.tshia.tiggidytaggidy.shell.list.ThumbnailLoader
import ng.tshia.tiggidytaggidy.shell.song.textItem
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The log as it is drawn (SPEC-settings-tiles 15 to 18). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class LogScreenTest {
    @get:Rule val compose = createComposeRule()

    private val opened = mutableListOf<Uri>()
    private val places = mutableListOf<Place>()
    private val back = mutableListOf<Uri>()

    private fun show(state: LogState?, bringBackFailed: Boolean = false) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                LogScreen(
                    state,
                    ThumbnailLoader { null },
                    onOpenSong = { opened += it },
                    onPlace = { places += it },
                    onBringBack = { back += it },
                    bringBackFailed = bringBackFailed,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun entry(id: Int, title: String?, vararg items: ChangedItem, json: String? = null) =
        LogEntry(
            logStep(
                UndoStep(
                    id = id.toLong(),
                    uri = TestRows.uri(id),
                    part = "p",
                    prefix = 0,
                    sizeBefore = 10,
                    sizeAfter = 10,
                    shaBefore = "",
                    shaAfter = "",
                    lrc = LrcChange.NONE,
                    lrcText = null,
                    run = 1,
                    createdAt = 1_798_459_200_000L,
                    changes = json ?: ChangeRecord(items.toList()).toJson(),
                ),
            ),
            title,
            title?.let { "Artist $id" },
            null,
        )

    @Test
    fun anEntryNamesTheSongAndWhatBecameOfWhat() {
        show(
            LogState(
                listOf(
                    LogDay(
                        GroupLabel.Today,
                        listOf(
                            entry(
                                1,
                                "Teardrop",
                                textItem(ChangeItem.TITLE, "Old title", "Teardrop"),
                                ChangedItem(ChangeItem.YEAR, null, ChangeValue.Number(1998)),
                                ChangedItem(
                                    ChangeItem.ALBUM,
                                    null,
                                    ChangeValue.Text("Mezzanine"),
                                    beforeRead = false,
                                ),
                            ),
                        ),
                    ),
                    LogDay(
                        GroupLabel.Day(LocalDate.of(2026, 12, 1)),
                        listOf(
                            entry(2, "Tilidin", textItem(ChangeItem.GENRE, "Rap", "Deutschrap")),
                        ),
                    ),
                ),
            ),
        )
        compose.onNodeWithText("What the app changed in your songs.").assertExists()
        compose.onNodeWithText("Today").assertExists()
        compose.onNodeWithText("Dec 1, 2026").assertExists()
        val first = compose.onNode(hasText("Artist 1"))
        first.assertHasClickAction().assertHeightIsAtLeast(48.dp)
        compose.onNode(hasText("Artist 1") and hasText("Title Old title → Teardrop")).assertExists()
        compose.onNode(hasText("Artist 1") and hasText("Year empty → 1998")).assertExists()
        // What was there before is not claimed where it was not read.
        compose.onNode(hasText("Artist 1") and hasText("Album Mezzanine")).assertExists()
        compose.onNode(hasText("Artist 2") and hasText("Genre Rap → Deutschrap")).assertExists()
        first.performClick()
        assertEquals(listOf(TestRows.uri(1)), opened)
    }

    @Test
    fun aSongThatIsGoneSaysSoAndOpensNothing() {
        show(LogState(listOf(LogDay(GroupLabel.Today, listOf(entry(1, null))))))
        compose.onNode(hasText("not on the phone any more")).assertExists().assertHasNoClickAction()
    }

    @Test
    fun aStepWithoutARecordSaysThatItWasNotKept() {
        show(LogState(listOf(LogDay(GroupLabel.Today, listOf(entry(1, "Teardrop", json = "{"))))))
        compose.onNodeWithText("What exactly changed was not kept for this change.").assertExists()
    }

    @Test
    fun anEmptyLogSaysWhatWillBeHere() {
        show(LogState())
        compose.onNodeWithText("Still a blank record.", substring = true).assertExists()
        compose.onNodeWithText("could not be read", substring = true).assertDoesNotExist()
    }

    @Test
    fun beforeTheFirstReadNothingIsClaimed() {
        show(null)
        compose.onNodeWithText("Still a blank record.", substring = true).assertDoesNotExist()
        compose.onNodeWithText("What the app changed in your songs.").assertExists()
    }

    @Test
    fun aLogThatCouldNotBeReadSaysSoAndKeepsWhatItHad() {
        show(
            LogState(
                listOf(LogDay(GroupLabel.Today, listOf(entry(1, "Teardrop")))),
                unreadable = true,
            ),
        )
        compose.onNodeWithText("The log could not be read. Open it again later.").assertExists()
        compose.onAllNodesWithTag(LOG_ENTRY_TAG).assertCountEquals(1)
        compose.onNodeWithText("Still a blank record.", substring = true).assertDoesNotExist()
    }

    @Test
    fun theEndOfALongLogSaysThatThereAreMore() {
        show(LogState(listOf(LogDay(GroupLabel.Today, listOf(entry(1, "Teardrop")))), more = true))
        compose.onNodeWithText("Only the newest 300 changes are shown.").assertExists()
    }

    @Test
    fun theBarHasTheLogSelectedAndLeadsAway() {
        show(LogState())
        compose.onNodeWithContentDescription("Log").assertIsSelected()
        compose.onNodeWithContentDescription("Songs").performClick()
        assertEquals(listOf(Place.SONGS), places)
    }

    @Test
    fun aFileInTheTrashIsNamedAndHasItsWayBackWhileThereIsOne() {
        fun file(id: Int, where: Whereabouts) =
            LogTrashed(TestRows.uri(id), id * 1_000L, "Song $id", "Lina", "Download/$id.mp3", where)
        val files =
            listOf(
                file(1, Whereabouts.IN_TRASH),
                file(2, Whereabouts.GONE),
                file(3, Whereabouts.UNKNOWN),
            )
        show(LogState(listOf(LogDay(GroupLabel.Today, emptyList(), files))), true)
        for (id in 1..3) {
            compose.onNodeWithText("Download/$id.mp3", substring = true).assertExists()
        }
        // Only one can come back, only one is gone for good; of the third nothing is claimed.
        compose.onAllNodesWithText("Bring back").assertCountEquals(1)
        val app = RuntimeEnvironment.getApplication()
        compose.onAllNodesWithText(app.getString(R.string.log_trash_gone)).assertCountEquals(1)
        compose.onNodeWithText(app.getString(R.string.duplicates_failed)).assertExists()
        compose.onNodeWithText("Bring back").performClick()
        assertEquals(listOf(TestRows.uri(1)), back)
    }
}
