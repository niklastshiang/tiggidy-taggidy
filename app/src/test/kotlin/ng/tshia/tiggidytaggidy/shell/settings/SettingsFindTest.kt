package ng.tshia.tiggidytaggidy.shell.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the settings' search finds and in which order (SPEC-settings-search 8, 9). */
class SettingsFindTest {
    private val places =
        mapOf(
            "improve" to SettingsPlace.COVER,
            "quality" to SettingsPlace.COVER,
            "fill" to SettingsPlace.BAR,
            "metered" to SettingsPlace.WORK,
            "undo" to SettingsPlace.UNDO,
        )

    private val all =
        listOf(
            "fill" to
                FindTexts(
                    "Fehlende Cover ergänzen",
                    "Deine Messlatte",
                    below = listOf("Sucht ein Cover"),
                ),
            "improve" to FindTexts("Vorhandene Cover verbessern", "Cover", words = "Bild Artwork"),
            "quality" to
                FindTexts("Cover-Qualität", "Cover", listOf("Schon okay", "Ganz nett", "Riesig")),
            "metered" to
                FindTexts(
                    "„Jetzt bearbeiten“ darf mobile Daten nutzen",
                    "Arbeit",
                    words = "WLAN Internet",
                    below = listOf("An: mit Datenlimit", "Aus: ohne Datenlimit"),
                ),
            "undo" to FindTexts("Rückgängig-Daten löschen", "Rückgängig", words = "Speicherplatz"),
        )

    private fun found(typed: String) = findSettings(typedWords(typed), all) { places.getValue(it) }

    private fun names(typed: String) = found(typed).flatMap { it.found }

    @Test
    fun everyWordMustBeFoundInAnyOrder() {
        assertEquals(listOf("fill"), names("ergänzen cover"))
        assertEquals(listOf("undo"), names("daten löschen"))
        assertEquals(emptyList<String>(), names("cover blockflöte"))
    }

    @Test
    fun caseAccentsAndSignsDoNotCount() {
        for (typed in listOf("löschen", "LOSCHEN", "  löschen!", "rückgängig-daten")) {
            assertEquals(typed, listOf("undo"), names(typed))
        }
        assertEquals(listOf("metered"), names("„jetzt"))
        assertEquals(emptyList<String>(), typedWords(" -„“ "))
    }

    @Test
    fun aChoiceAWordOfItsOwnAndTheTextBelowAreFoundToo() {
        assertEquals(listOf("quality"), names("riesig"))
        assertEquals(listOf("metered"), names("wlan"))
        assertEquals(listOf("metered"), names("aus"))
    }

    @Test
    fun oneOrTwoLettersCountOnlyAtTheStartOfAWord() {
        // "er" is inside "Cover" and "verbessern", and at the start of "ergänzen" alone.
        assertEquals(listOf("fill"), names("er"))
        assertEquals(listOf("improve", "quality", "fill"), names("ver"))
    }

    @Test
    fun thePageThatWasTypedComesFirstAndKeepsItsOrder() {
        assertEquals(
            listOf(
                FoundOn(SettingsPlace.COVER, listOf("improve", "quality")),
                FoundOn(SettingsPlace.BAR, listOf("fill")),
            ),
            found("cover"),
        )
    }

    @Test
    fun aNameComesBeforeAWordOfItsOwn() {
        val named = "named" to FindTexts("Speicher leeren", "Undo")
        val worded = "worded" to FindTexts("Modelle", "Songtexte", words = "Speicherplatz")
        val pages = mapOf("named" to SettingsPlace.UNDO, "worded" to SettingsPlace.LYRICS)
        assertEquals(
            listOf("named", "worded"),
            findSettings(typedWords("speicher"), listOf(worded, named)) { pages.getValue(it) }
                .flatMap { it.found },
        )
    }

    @Test
    fun theScriptsOfOtherLanguagesAreFoundAsTheyAreTyped() {
        fun finds(name: String, typed: String) = FindTexts(name, "").score(typedWords(typed)) > 0
        assertEquals(true, finds("Işık ayarları", "ışık"))
        assertEquals(true, finds("İnternet", "internet"))
        assertEquals(true, finds("Źródło okładki", "zrodlo"))
        assertEquals(true, finds("Обкладинки альбомів", "ОБКЛАДИНКИ"))
        assertEquals(true, finds("Обкладинки альбомів", "альбомів"))
        assertEquals(true, finds("Actualizări și știri", "stiri"))
    }

    @Test
    fun theMarkIsWhereTheWordStandsInTheTextAsWritten() {
        fun marked(text: String, typed: String) =
            markIn(text, typedWords(typed))?.let { text.substring(it) }
        assertEquals("Größe", marked("Die Größe", "grosse"))
        assertEquals("löschen", marked("Rückgängig-Daten löschen", "loschen"))
        // The start of a word is taken before the inside of one that stands earlier.
        assertEquals("Text", marked("Songtext Text", "text"))
        assertNull(marked("Farben", "cover"))
    }
}
