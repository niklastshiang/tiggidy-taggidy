package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.ui.test.junit4.v2.createComposeRule
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.shell.owner.WayBack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The note after "Suggest it after all" for every item (review fix F18): the item is named with its
 * article, in the accusative, so that no sentence says "sieht sich Jahr … an"; and a suggestion
 * that is back says that and promises no later run.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
class SongDeclinedSentencesTest {
    @get:Rule val compose = createComposeRule()

    private fun said(vararg answers: WayBack): List<String> {
        val texts = mutableListOf<String>()
        compose.setContent { answers.forEach { texts += it.text() } }
        compose.waitForIdle()
        return texts
    }

    @Test
    fun everyItemIsNamedWithItsArticleInTheAccusative() {
        val items = SuggestionItem.entries
        val both =
            said(
                *items.map { WayBack.Done(it) }.toTypedArray(),
                *items.map { WayBack.Done(it, waitsForCharger = true) }.toTypedArray(),
            )
        val notes = both.take(items.size)
        val charger = both.drop(items.size)
        val accusative =
            Regex(
                "^Die App sieht sich (den|das|die) [A-ZÄÖÜ].* (beim nächsten Lauf )?noch einmal an",
            )
        for ((item, text) in items.zip(notes) + items.zip(charger)) {
            assertTrue("$item: $text", accusative.containsMatchIn(text))
        }
        assertEquals(
            "Die App sieht sich das Jahr beim nächsten Lauf noch einmal an.",
            notes[items.indexOf(SuggestionItem.YEAR)],
        )
        assertEquals(
            "Die App sieht sich den Titel und den Interpreten beim nächsten Lauf noch einmal an.",
            notes[items.indexOf(SuggestionItem.NAME)],
        )
    }

    @Test
    fun aSongThatIsLeftAlonePromisesNoRunAndNamesStartOver() {
        val texts = said(WayBack.Done(SuggestionItem.COVER, leftAlone = true))
        assertEquals(
            listOf(
                "Die App lässt diesen Song vorerst in Ruhe. " +
                    "Mit „Neu beginnen“ im Menü kommt er zurück.",
            ),
            texts,
        )
    }

    @Test
    fun aSuggestionThatIsBackSaysSoForEveryItemAndPromisesNoRun() {
        val items = SuggestionItem.entries
        val texts = said(*items.map { WayBack.Done(it, suggestionBack = true) }.toTypedArray())
        for ((item, text) in items.zip(texts)) {
            assertEquals("$item", "Der Vorschlag ist wieder da.", text)
        }
    }
}
