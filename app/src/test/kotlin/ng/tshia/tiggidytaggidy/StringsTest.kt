package ng.tshia.tiggidytaggidy

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** English and German define the same texts (SPEC-app-shell, decision 7). */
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
    fun bothLanguagesDefineTheSameStrings() {
        val english = names("values", "string")
        assertTrue(english.isNotEmpty())
        assertEquals(english, names("values-de", "string"))
    }

    @Test
    fun bothLanguagesDefineTheSamePlurals() {
        val english = names("values", "plurals")
        assertTrue(english.isNotEmpty())
        assertEquals(english, names("values-de", "plurals"))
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
    fun noTextAboutLowQualityPromisesAFixOrSaysYetOrInThisVersion() {
        // SPEC-standings 18: the item is not in fillable_items() and will not be; the strings say
        // so, and no text of it says "yet" or "in this version" (a promise in prose is no test).
        val keys =
            setOf(
                "song_mark_low_quality",
                "marks_low_quality",
                "song_bar_low_quality",
                "song_quality_cannot_change",
                "song_quality_damaged_cannot_change",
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

    @Test
    fun everyStringOfTheEnglishFileHasTheSamePlaceholdersInGerman() {
        fun placeholders(dir: String): Map<String, List<String>> {
            val file = File("src/main/res/$dir/strings.xml")
            val nodes =
                DocumentBuilderFactory.newInstance()
                    .newDocumentBuilder()
                    .parse(file)
                    .getElementsByTagName("string")
            return (0 until nodes.length).associate {
                val node = nodes.item(it) as Element
                node.getAttribute("name") to
                    Regex("%\\d\\$[sd]")
                        .findAll(node.textContent)
                        .map { m -> m.value }
                        .sorted()
                        .toList()
            }
        }
        assertEquals(placeholders("values"), placeholders("values-de"))
    }
}
