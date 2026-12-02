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
