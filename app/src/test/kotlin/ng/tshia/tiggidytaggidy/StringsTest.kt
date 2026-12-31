package ng.tshia.tiggidytaggidy

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** Every language defines the same texts (SPEC-app-shell, decision 7; SPEC-languages 6). */
class StringsTest {
    private fun names(dir: String, tag: String): Set<String> {
        val file = File("src/main/res/$dir/strings.xml")
        assertTrue("$file exists", file.exists())
        val nodes =
            DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(file)
                .getElementsByTagName(tag)
        return (0 until nodes.length)
            .map { (nodes.item(it) as Element).getAttribute("name") }
            .toSet()
    }

    @Test
    fun everyLanguageHasItsFormsNamedAndItsFileOfTexts() {
        val dirs =
            File("src/main/res")
                .listFiles { dir -> File(dir, "strings.xml").exists() }
                .orEmpty()
                .map { it.name }
                .toSet()
        assertEquals(PLURAL_FORMS.keys, dirs)
    }

    @Test
    fun everyLanguageDefinesTheSameStrings() {
        val english = names("values", "string")
        assertTrue(english.isNotEmpty())
        for (dir in PLURAL_FORMS.keys) assertEquals(dir, english, names(dir, "string"))
    }

    @Test
    fun everyLanguageDefinesTheSamePlurals() {
        val english = names("values", "plurals")
        assertTrue(english.isNotEmpty())
        for (dir in PLURAL_FORMS.keys) assertEquals(dir, english, names(dir, "plurals"))
    }

    /** A text of three words or more that is the English one was forgotten, or is a name. */
    @Test
    fun noTextWasLeftInEnglish() {
        val names =
            setOf(
                "about_caa",
                "licences_app_sub",
                "settings_gm_consent_from_value",
                "song_sugg_source_cover_archive",
                "song_swipe_archive",
                "wrap_opening_day",
            )
        val word = Regex("\\p{L}{2,}")
        val english =
            textsOf("values", names("values", "string") + names("values", "plurals"))
                .filterValues { texts -> texts.any { word.findAll(it).count() >= 3 } }
        assertTrue("the names are texts of three words", english.keys.containsAll(names))
        for (dir in PLURAL_FORMS.keys - "values") {
            val same =
                textsOf(dir, english.keys).filter { (key, texts) ->
                    texts.any { it in english.getValue(key) }
                }
            assertEquals(dir, names, same.keys)
        }
    }

    @Test
    fun noStringNamesDemucs() {
        for (dir in listOf("values", "values-de")) {
            val texts = File("src/main/res/$dir/strings.xml").readText()
            assertTrue("$dir names Demucs", !texts.contains("demucs", ignoreCase = true))
        }
    }

    /** The text of every string and plural item of [dir] whose key is in [keys]. */
    private fun textsOf(dir: String, keys: Set<String>): Map<String, List<String>> {
        val file = File("src/main/res/$dir/strings.xml")
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val found = mutableMapOf<String, List<String>>()
        for (tag in listOf("string", "plurals")) {
            val nodes = root.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val node = nodes.item(i) as Element
                val name = node.getAttribute("name")
                if (name !in keys) continue
                found[name] =
                    if (tag == "string") {
                        listOf(node.textContent)
                    } else {
                        val items = node.getElementsByTagName("item")
                        (0 until items.length).map { items.item(it).textContent }
                    }
            }
        }
        return found
    }

    @Test
    fun noTextAboutLowQualityDamageOrAnItemTheAppCannotAddPromisesAFixOrSaysYetOrInThisVersion() {
        // SPEC-standings 18: the item is not in fillable_items() and will not be; the strings say
        // so, and no text of it says "yet" or "in this version" (a promise in prose is no test).
        // The same for an item the app tried for this file and cannot add (review fix F17): every
        // bar item is on fillable_items() now, so nothing is left that a later version would fill.
        val keys =
            setOf(
                "song_mark_low_quality",
                "marks_low_quality",
                "song_bar_low_quality",
                "song_quality_cannot_change",
                "song_quality_damaged_cannot_change",
                "song_mark_damaged",
                "marks_damaged",
                "song_bar_damaged",
                "row_damaged",
                "row_damaged_tail",
                "marks_unfillable",
                "song_mark_missing_unfillable",
                "song_bar_unfillable",
                "song_gap_unfillable",
            )
        val banned =
            mapOf(
                "values" to listOf("yet", "this version", "in this version"),
                "values-de" to listOf("noch nicht", "dieser version", "in dieser version"),
            )
        for ((dir, words) in banned) {
            val texts = textsOf(dir, keys)
            assertEquals("$dir has every key", keys, texts.keys)
            for ((key, items) in texts) {
                for (text in items) {
                    for (word in words) {
                        assertTrue(
                            "$dir/$key says \"$word\": $text",
                            !text.lowercase().contains(word),
                        )
                    }
                }
            }
        }
    }

    /**
     * SPEC-changes-shown, "Texts": the new keys exist in both languages with a text, and the German
     * ones use the words of docs/wording.md from the start ("Handy", "Herunterladen",
     * "Rückgängig").
     */
    private fun changesShownTextsExist(keys: Set<String>) {
        for (dir in listOf("values", "values-de")) {
            val texts = textsOf(dir, keys)
            assertEquals("$dir has every key", keys, texts.keys)
            for ((key, items) in texts) {
                assertTrue(
                    "$dir/$key has a text",
                    items.isNotEmpty() && items.all { it.isNotBlank() },
                )
            }
        }
        for (text in textsOf("values-de", keys).values.flatten()) {
            assertTrue("no Telefon in: $text", !text.contains("Telefon"))
            assertTrue("no zurücknehmen in: $text", !text.contains("zurücknehm"))
            assertTrue("no Laden button in: $text", !text.contains("„Laden“"))
        }
    }

    @Test
    fun theTextsOfTheUndoCardExistInBothLanguages() {
        changesShownTextsExist(
            setOf(
                "song_undo_before",
                "song_undo_after",
                "song_undo_cover_before",
                "song_undo_cover_after",
                "song_undo_lyrics_plain",
                "song_undo_explicit_on",
                "song_undo_explicit_off",
                "song_undo_item_lrc",
                "song_undo_earlier",
                "song_undo_maybe_changed",
                "song_undo_no_details",
                "song_undo_nothing_visible",
            ),
        )
    }

    @Test
    fun theTextsOfTheLastRunDialogExistInBothLanguages() {
        changesShownTextsExist(
            setOf(
                "last_run_row_changed",
                "last_run_row_no_details",
                "last_run_row_gone",
                "last_run_loading",
            ),
        )
    }

    @Test
    fun theTextsOfTheModelFailuresExistInBothLanguages() {
        val groups = listOf("missing", "busy", "wrong", "interrupted", "space", "other")
        changesShownTextsExist(
            groups.flatMap { listOf("model_problem_$it", "model_problem_${it}_next") }.toSet(),
        )
        // The next step that names the button uses the word of the word list in German.
        assertTrue(
            textsOf("values-de", setOf("model_problem_wrong_next"))
                .values
                .single()[0]
                .contains("„Herunterladen“"),
        )
        assertTrue(
            textsOf("values", setOf("model_problem_wrong_next"))
                .values
                .single()[0]
                .contains("Tap Download"),
        )
    }

    /** Every placeholder of [text], numbered (%1$d) or not (%d), sorted. */
    private fun placeholdersOf(text: String): List<String> =
        Regex("%(?:\\d\\$)?[sdf]").findAll(text).map { it.value }.sorted().toList()

    @Test
    fun everyStringHasThePlaceholdersOfTheEnglishOneInEveryLanguage() {
        fun placeholders(dir: String): Map<String, List<String>> {
            val file = File("src/main/res/$dir/strings.xml")
            val nodes =
                DocumentBuilderFactory.newInstance()
                    .newDocumentBuilder()
                    .parse(file)
                    .getElementsByTagName("string")
            return (0 until nodes.length).associate {
                val node = nodes.item(it) as Element
                node.getAttribute("name") to placeholdersOf(node.textContent)
            }
        }
        val english = placeholders("values")
        for (dir in PLURAL_FORMS.keys) assertEquals(dir, english, placeholders(dir))
    }

    /**
     * The plurals too (release 8 added plurals with two arguments, such as list_sugg_title_both):
     * every language gives all of its own forms (quantities) for a key and no other, and each form
     * the placeholders of the English one.
     */
    @Test
    fun everyPluralHasTheFormsOfItsLanguageAndThePlaceholdersOfTheEnglishOne() {
        fun forms(dir: String): Map<String, Map<String, List<String>>> {
            val file = File("src/main/res/$dir/strings.xml")
            val nodes =
                DocumentBuilderFactory.newInstance()
                    .newDocumentBuilder()
                    .parse(file)
                    .getElementsByTagName("plurals")
            return (0 until nodes.length).associate {
                val node = nodes.item(it) as Element
                val items = node.getElementsByTagName("item")
                node.getAttribute("name") to
                    (0 until items.length).associate { i ->
                        val item = items.item(i) as Element
                        item.getAttribute("quantity") to placeholdersOf(item.textContent)
                    }
            }
        }
        val english = forms("values")
        assertTrue(english.isNotEmpty())
        for ((dir, quantities) in PLURAL_FORMS) {
            val here = forms(dir)
            assertEquals(dir, english.keys, here.keys)
            for ((key, items) in here) {
                assertEquals("$dir/$key", quantities, items.keys)
                // "The one song" may leave its number out where English does, but only in a
                // language whose form "one" is the number 1 alone: in Ukrainian it is 21 too.
                val one = if (dir in ONE_IS_ONE) "one" else "other"
                val expected = items.mapValues { (form, _) ->
                    english.getValue(key).getValue(if (form == "one") one else "other")
                }
                assertEquals("$dir/$key", expected, items)
            }
        }
    }

    @Test
    fun theNewCardAndBarTextsExistWithTheirArgumentsInEveryLanguage() {
        // The two-number card (the notification keeps list_sugg_title and its one number).
        for (dir in PLURAL_FORMS.keys) {
            val both =
                textsOf(
                    dir,
                    setOf("list_sugg_title_both", "list_sugg_differs", "marks_bar_sentence"),
                )
            assertEquals(3, both.size)
            assertEquals(
                listOf("%1\$d", "%2\$d"),
                placeholdersOf(both.getValue("list_sugg_title_both")[0]),
            )
            assertEquals(listOf("%1\$d"), placeholdersOf(both.getValue("list_sugg_differs")[0]))
            assertEquals(
                listOf("%1\$d"),
                placeholdersOf(textsOf(dir, setOf("list_sugg_title")).values.single()[0]),
            )
        }
    }

    internal companion object {
        /** The app's languages by folder, and the plural forms Unicode's CLDR gives each. */
        val PLURAL_FORMS: Map<String, Set<String>> =
            mapOf(
                "values" to setOf("one", "other"),
                "values-de" to setOf("one", "other"),
                "values-es" to setOf("one", "many", "other"),
                "values-fr" to setOf("one", "many", "other"),
                "values-it" to setOf("one", "many", "other"),
                "values-nl" to setOf("one", "other"),
                "values-pl" to setOf("one", "few", "many", "other"),
                "values-pt" to setOf("one", "many", "other"),
                "values-ro" to setOf("one", "few", "other"),
                "values-tr" to setOf("one", "other"),
                "values-uk" to setOf("one", "few", "many", "other"),
            )

        /** The languages whose form "one" may do without the number. */
        val ONE_IS_ONE = setOf("values", "values-de", "values-nl")
    }
}
