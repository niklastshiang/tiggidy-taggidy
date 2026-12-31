package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.duplicates.DuplicatesOffer
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllEnd
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllNumbers
import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllState
import ng.tshia.tiggidytaggidy.shell.owner.SongEnd
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The same in German, and with the font at twice its size, where the widths of the texts matter.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
class ListSuggestionsGermanTest {
    @get:Rule val compose = createComposeRule()

    private val taps = mutableListOf<String>()

    private fun show(
        state: ListState,
        fontScale: Float = 1f,
        duplicates: DuplicatesOffer = DuplicatesOffer(),
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TiggidyTheme(darkTheme = false) {
                    ListScreen(
                        state,
                        ThumbnailLoader { null },
                        onOpenSong = {},
                        onOpenSettings = {},
                        onToggleFilter = {},
                        onToggleExisting = {},
                        onFix = {},
                        onCancel = {},
                        onStartSync = {},
                        onLookThrough = { taps += "look" },
                        onAcceptAll = { taps += "ask" },
                        onConfirmAcceptAll = { taps += "confirm" },
                        onDismissQuestion = { taps += "no" },
                        onCancelAcceptAll = { taps += "cancel" },
                        onDismissAcceptAll = { taps += "dismiss" },
                        duplicates = duplicates,
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun manual(songs: Int = 12, writable: Int = 9) =
        mainState()
            .copy(
                progress = null,
                mode = WriteMode.MANUAL,
                suggestionSongs = songs,
                writableSongs = writable,
                onlySuggestions = true,
            )

    private fun run(
        end: AcceptAllEnd? = null,
        written: Int = 0,
        not: Map<SongEnd, Int> = emptyMap(),
    ) = AcceptAllState(7, 10, written, not, null, "Nachtschicht".takeIf { end == null }, end)

    @Test
    fun theCardSaysItInGerman() {
        show(manual())
        compose
            .onNodeWithText("12 Songs haben Vorschläge, davon sofort übernehmbar: 9.")
            .assertExists()
        compose
            .onNodeWithText(
                "Bei 3 würde die App etwas ändern, das schon da ist; die schaust du dir selbst an.",
            )
            .assertExists()
        compose
            .onNodeWithText(
                "Die App hat alles vorbereitet und noch nichts in deine Dateien geschrieben.",
            )
            .assertExists()
        compose.onNodeWithText("Durchsehen").assertDoesNotExist()
        compose
            .onNodeWithText("Alle übernehmen")
            .assertHasClickAction()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(listOf("ask"), taps)
    }

    @Test
    fun oneSongIsOneSong() {
        show(manual(songs = 1, writable = 1))
        compose.onNodeWithText("1 Song hat Vorschläge").assertExists()
        compose.onNodeWithText("sofort übernehmbar", substring = true).assertDoesNotExist()
    }

    @Test
    fun oneSongWithOnlyADifferenceSaysItInTheSingular() {
        show(manual(songs = 1, writable = 0))
        compose.onNodeWithText("1 Song hat Vorschläge").assertExists()
        compose
            .onNodeWithText(
                "Bei 1 würde die App etwas ändern, das schon da ist; den schaust du dir selbst an.",
            )
            .assertExists()
    }

    @Test
    fun theLongerCardLinesAreWholeAtTwiceTheFontSize() {
        show(manual(), fontScale = 2f)
        for (text in
            listOf(
                "12 Songs haben Vorschläge, davon sofort übernehmbar: 9.",
                "Bei 3 würde die App etwas ändern, das schon da ist; die schaust du dir selbst an.",
            )) {
            val node = compose.onNodeWithText(text).assertIsDisplayed()
            val results = mutableListOf<TextLayoutResult>()
            val read = node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action
            assertTrue(read?.invoke(results) == true)
            assertFalse("cut off: $text", results.single().didOverflowHeight)
        }
        compose.onNodeWithText("Alle übernehmen").assertHeightIsAtLeast(48.dp).assertIsDisplayed()
    }

    @Test
    fun theQuestionNamesTheTrueNumbers() {
        show(manual(writable = 0).copy(accept = AcceptAllPart(question = AcceptAllNumbers(9, 3))))
        compose.onNodeWithText("Füllungen und Korrekturen übernehmen?").assertExists()
        compose
            .onNodeWithText(
                "Die App schreibt in 9 Songs, was angehakt ist: Sie füllt Lücken und bessert Fehler aus.",
            )
            .assertExists()
        compose
            .onNodeWithText(
                "Bei 3 weiteren Songs würde sie etwas ändern, das schon da ist; die schaust du dir selbst an.",
            )
            .assertExists()
        compose
            .onNodeWithText(
                "Mit „Letzten Lauf rückgängig machen“ machst du alles auf einmal rückgängig.",
            )
            .assertExists()
        compose.onNodeWithText("Füllungen und Korrekturen übernehmen").performClick()
        assertEquals(listOf("confirm"), taps)
    }

    @Test
    fun theQuestionSaysOneSongInTheSingular() {
        show(manual(writable = 0).copy(accept = AcceptAllPart(question = AcceptAllNumbers(1, 1))))
        compose
            .onNodeWithText(
                "Die App schreibt in 1 Song, was angehakt ist: Sie füllt Lücken und bessert Fehler aus.",
            )
            .assertExists()
        compose
            .onNodeWithText(
                "Bei 1 weiteren Song würde sie etwas ändern, das schon da ist; den schaust du dir selbst an.",
            )
            .assertExists()
    }

    @Test
    fun theProgressAndTheEndAreInGerman() {
        show(manual().copy(accept = AcceptAllPart(run = run(written = 3), cancelling = true)))
        compose.onNodeWithText("4/10").assertExists()
        compose.onNodeWithText("Vorschläge übernehmen").assertExists()
        compose.onNodeWithText("Nach diesem Song anhalten").performClick()
        compose.onNodeWithText("Das kann einen Moment dauern.", substring = true).assertExists()
        assertEquals(listOf("cancel"), taps)
    }

    @Test
    fun theEndIsInGerman() {
        val ended =
            run(
                AcceptAllEnd.DONE,
                written = 7,
                not = mapOf(SongEnd.GONE to 2, SongEnd.REFUSED to 1),
            )
        show(manual().copy(accept = AcceptAllPart(run = ended), lastRunSongs = 7, lastRunId = 7))
        compose.onNodeWithText("Vorschläge übernommen").assertExists()
        compose.onNodeWithText("7 Songs wurden geschrieben.").assertExists()
        compose.onNodeWithText("3 Songs wurden nicht geschrieben:").assertExists()
        compose.onNodeWithText("2 Songs sind weg", substring = true).assertExists()
        compose
            .onNodeWithText("1 Song: Android hat die Änderung nicht erlaubt", substring = true)
            .assertExists()
        compose.onNodeWithText("Letzten Lauf rückgängig machen").assertHasClickAction()
    }

    @Test
    fun theRowAndThePlaceAreInGerman() {
        val rows = listOf(row(1, "Alpha").copy(suggestions = 5, countSuggestions = true))
        show(manual(songs = 1).copy(suggested = rows))
        compose.onNodeWithText("5 Vorschläge").assertExists()
        compose.onNodeWithText("1 Song wartet auf dein Ja oder Nein.").assertExists()
        compose.onNodeWithContentDescription("Vorschläge").assertIsSelected()
    }

    @Test
    fun theEmptyPlaceSaysInGermanThatNoneWaits() {
        show(manual(songs = 0, writable = 0))
        compose
            .onNodeWithText("Gerade keine Wünsche aus dem Publikum.", substring = true)
            .assertExists()
    }

    @Test
    fun theCardsKeepEveryButtonWholeAtTwiceTheFontSize() {
        show(manual(), fontScale = 2f)
        compose.onNodeWithText("Alle übernehmen").assertHeightIsAtLeast(48.dp).assertIsDisplayed()
    }

    @Test
    fun theEndWithEveryReasonKeepsItsButtonsAtTwiceTheFontSize() {
        val every = SongEnd.entries.associateWith { 3 }
        val ended = run(AcceptAllEnd.NO_WRITE_ACCESS, written = 2, not = every)
        show(
            manual().copy(accept = AcceptAllPart(run = ended), lastRunSongs = 2, lastRunId = 7),
            fontScale = 2f,
        )
        compose
            .onNodeWithText("Letzten Lauf rückgängig machen")
            .assertHeightIsAtLeast(48.dp)
            .assertExists()
        compose.onNodeWithText("Schließen").assertHeightIsAtLeast(48.dp).assertExists()
        for (end in SongEnd.entries.filter { it != SongEnd.WRITTEN }) {
            assertTrue(end.name, every.getValue(end) == 3)
        }
    }

    @Test
    fun theSentenceOfASongThePhoneHadNotYetNoticedHasNoIndexInIt() {
        var text = ""
        compose.setContent { TiggidyTheme(darkTheme = false) { text = SongEnd.BEHIND.sentence(1) } }
        compose.waitForIdle()
        assertEquals(
            "1 Song: Das Handy hatte die letzte Änderung der Datei noch nicht bemerkt, deshalb hat die App ihn nicht angefasst; seine Vorschläge warten.",
            text,
        )
    }

    @Test
    fun theSongsThatAreThereTwiceStandAmongTheSuggestions() {
        // SPEC-duplicates 12: also with nothing else to decide, and at the largest font.
        val offer = DuplicatesOffer(3) { taps += "duplicates" }
        show(manual(songs = 0, writable = 0), 2f, offer)
        compose.onNodeWithText("3 Songs liegen doppelt").performClick()
        assertEquals(listOf("duplicates"), taps)
    }

    @Test
    fun theCardOfTheDuplicatesAloneDoesNotStickToTheTitle() {
        // Seen by the owner on the phone, 2026-12-30: without the line there was no space left.
        show(manual(songs = 0, writable = 0), duplicates = DuplicatesOffer(1))
        val title = compose.onAllNodesWithText("Vorschläge").onFirst().getUnclippedBoundsInRoot()
        val card = compose.onNodeWithText("1 Song liegt doppelt").getUnclippedBoundsInRoot()
        assertTrue("$title, $card", card.top - title.bottom >= 16.dp)
    }

    @Test
    fun theTextOfTheDuplicatesBeginsWhereThatOfTheSongsBegins() {
        // Seen by the owner on the phone, 2026-12-30: it stood 12 dp further to the right.
        val rows = listOf(row(1, "Alpha").copy(suggestions = 5, countSuggestions = true))
        show(manual(songs = 1).copy(suggested = rows), duplicates = DuplicatesOffer(1))
        val left = { text: String ->
            compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot().left
        }
        assertEquals(left("Alpha").value, left("1 Song liegt doppelt").value, 0.5f)
    }

    @Test
    fun theCardOfTheDuplicatesIsNotAboveTheWholeList() {
        show(manual().copy(onlySuggestions = false), duplicates = DuplicatesOffer(3))
        compose.onNodeWithText("3 Songs liegen doppelt").assertDoesNotExist()
    }
}
