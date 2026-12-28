package ng.tshia.tiggidytaggidy.shell.parts

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/** The letter case of the texts' names (SPEC-languages 5). */
class NamesTest {
    private fun locale(tag: String) = Locale.forLanguageTag(tag)

    @Test
    fun aLabelStartsWithTheCapitalOfItsLanguage() {
        assertEquals("Track number", asLabel("track number", locale("en")))
        assertEquals("İsim", asLabel("isim", locale("tr")))
        assertEquals("Обкладинка", asLabel("обкладинка", locale("uk")))
    }

    @Test
    fun insideASentenceOnlyGermanNounsAndAbbreviationsKeepTheirCapital() {
        assertEquals("lyrics", inSentence("Lyrics", locale("en")))
        assertEquals("Songtext", inSentence("Songtext", locale("de")))
        assertEquals("paroles", inSentence("Paroles", locale("fr")))
        assertEquals("isim", inSentence("İsim", locale("tr")))
        assertEquals("обкладинка", inSentence("Обкладинка", locale("uk")))
        for (tag in listOf("en", "de", "fr", "tr")) {
            assertEquals("BPM", inSentence("BPM", locale(tag)))
        }
    }
}
