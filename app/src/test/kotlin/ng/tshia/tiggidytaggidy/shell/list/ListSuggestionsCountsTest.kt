package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.WaitingKind
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.Answers
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The card's two numbers come from the real [ListStateBuilder] over real rows, not from a state
 * made by hand: four songs, two with suggestions, of which only one fills (the other only differs).
 * The same answer that the card gives the owner is what "Accept fills and repairs" will write.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class ListSuggestionsCountsTest {
    @get:Rule val compose = createComposeRule()

    private val berlin = ZoneId.of("Europe/Berlin")
    private val clock =
        Clock.fixed(LocalDateTime.of(2026, 12, 2, 12, 0).atZone(berlin).toInstant(), berlin)
    private val builder = ListStateBuilder({ _, _ -> Memory.New }, clock) { _, _ -> false }

    private fun at(date: String) =
        LocalDateTime.parse("${date}T12:00").atZone(berlin).toEpochSecond()

    private fun waiting(id: Int, item: SuggestionItem, kind: SuggestionKind) =
        WaitingKind(TestRows.uri(id), TestRows.stamp, item, kind)

    private fun built(answers: List<WaitingKind>): ListState {
        val songs =
            listOf(
                TestRows.complete(1, at("2026-12-01")),
                TestRows.bare(2, at("2026-12-02")),
                TestRows.complete(3, at("2026-11-01"), Origin.BACKLOG),
                TestRows.complete(4, at("2026-11-02"), Origin.BACKLOG),
            )
        val input =
            ListInput(
                songs,
                emptySet(),
                SettingsSnapshot(writeMode = WriteMode.MANUAL),
                emptyList(),
                null,
                onlyMissing = false,
                existingFolded = false,
            )
        return builder.build(input.copy(answers = Answers(answers, emptyList())))
    }

    private fun show(state: ListState) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                ListScreen(
                    state.copy(onlySuggestions = true),
                    ThumbnailLoader { null },
                    onOpenSong = {},
                    onOpenSettings = {},
                    onToggleFilter = {},
                    onToggleExisting = {},
                    onFix = {},
                    onCancel = {},
                    onStartSync = {},
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun theCardNamesBothNumbersOfTheRealBuild() {
        val state =
            built(
                listOf(
                    waiting(2, SuggestionItem.ALBUM, SuggestionKind.FILLS),
                    waiting(3, SuggestionItem.YEAR, SuggestionKind.DIFFERS),
                ),
            )
        show(state)
        compose
            .onNodeWithText("2 songs have suggestions: 1 can be accepted at once.")
            .assertExists()
        compose
            .onNodeWithText(
                "1 changes something that is already there; you look at that one yourself.",
            )
            .assertExists()
    }

    @Test
    fun theCardKeepsItsOldTextWhenEverySongWithSuggestionsCanBeWritten() {
        val state =
            built(
                listOf(
                    waiting(2, SuggestionItem.ALBUM, SuggestionKind.FILLS),
                    waiting(3, SuggestionItem.YEAR, SuggestionKind.MENDS),
                ),
            )
        show(state)
        compose.onNodeWithText("2 songs have suggestions").assertExists()
        compose.onNodeWithText("can be accepted at once", substring = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theCardNamesBothNumbersInGerman() {
        val state =
            built(
                listOf(
                    waiting(2, SuggestionItem.ALBUM, SuggestionKind.FILLS),
                    waiting(3, SuggestionItem.YEAR, SuggestionKind.DIFFERS),
                    waiting(4, SuggestionItem.GENRE, SuggestionKind.DIFFERS),
                ),
            )
        show(state)
        compose
            .onNodeWithText("3 Songs haben Vorschläge, davon sofort übernehmbar: 1.")
            .assertExists()
        compose
            .onNodeWithText(
                "Bei 2 würde die App etwas ändern, das schon da ist; die schaust du dir selbst an.",
            )
            .assertExists()
    }
}
