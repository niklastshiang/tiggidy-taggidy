package ng.tshia.tiggidytaggidy.update

import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The news a release carries (SPEC-update-sheet, "Where the words come from"). */
@RunWith(RobolectricTestRunner::class)
class ReleaseNewsTest {
    private val number = ReleaseNumber(99, 1)

    private fun news(language: String = "en", json: String = NEWS_991) =
        readNews(json, number, language)

    @Test
    fun theFileOfTheReleaseScriptIsReadWithItsPointsAndLists() {
        assertEquals(
            ReleaseNews(
                listOf(NewsText("A sheet", "It's new."), NewsText("A record", "It turns.")),
                mapOf(
                    ChangeKind.NEW to
                        listOf(
                            NewsText(
                                "The sheet",
                                "says what a version brings, in two lines. See the page.",
                            ),
                            NewsText("A record", "in place of an icon."),
                        ),
                    // Nothing under "changed", so no list.
                    ChangeKind.FIXED to listOf(NewsText("A tap", "counts once.")),
                ),
            ),
            news(),
        )
    }

    @Test
    fun aLanguageTheFileHasIsTakenAndEnglishElse() {
        assertEquals("Eine Leiste", news("de")?.points?.first()?.title)
        assertEquals("Die Leiste", news("de")?.changes?.get(ChangeKind.NEW)?.first()?.title)
        assertEquals(news("en"), news("fr"))
        // Points in every language, lists in two.
        val french = NEWS_991.replaceFirst("\"de\"", "\"fr\"")
        assertEquals("Eine Leiste", news("fr", french)?.points?.first()?.title)
        assertEquals("The sheet", news("fr", french)?.changes?.get(ChangeKind.NEW)?.first()?.title)
    }

    @Test
    fun whatCannotBeUsedIsNoNews() {
        val cases =
            mapOf(
                "nothing" to "",
                "no JSON" to "<html>",
                "a list" to "[]",
                "no fields" to "{}",
                "a later format" to NEWS_991.replace("\"format\": 1", "\"format\": 2"),
                "another release" to NEWS_991.replace("99.1", "99.0"),
                "no English" to NEWS_991.replace("\"en\"", "\"xx\""),
                "a list that is none" to NEWS_991.replace("\"changed\": []", "\"changed\": 3"),
                "a point without its text" to NEWS_991.replace("\"text\"", "\"t\""),
            )
        for ((what, json) in cases) assertNull(what, news(json = json))
    }

    @Test
    fun noMoreIsTakenThanAPageCanHold() {
        val one = """{"title":"${"t".repeat(3_000)}","text":"${"x".repeat(3_000)}"}"""
        val many = List(150) { one }.joinToString()
        val json =
            """{"format":1,"number":"99.1","points":{"en":[$many]},
            "changes":{"en":{"new":[],"changed":[],"fixed":[]}}}"""
        val points = news(json = json)!!.points
        assertEquals(100, points.size)
        assertEquals(2_000, points.first().title.length)
        assertEquals(2_000, points.first().text.length)
    }

    private fun file(asset: String) =
        readNewsFile(answerOf(releaseOf("99.1"), more = asset), number)

    @Test
    fun theFileIsFoundAtItsOwnAddressOnly() {
        assertNotNull(file(newsAsset("99.1", NEWS_991)))
        val cases =
            mapOf(
                "none" to "",
                "another number" to newsAsset("99.0", NEWS_991),
                "two" to newsAsset("99.1", NEWS_991) + newsAsset("99.1", NEWS_991),
                "another host" to
                    newsAsset("99.1", NEWS_991, url = "https://example.org/v99.1/news-99.1.json"),
                "another file" to newsAsset("99.1", NEWS_991, url = "${DOWNLOADS}v99.1/x.json"),
                "no size" to newsAsset("99.1", NEWS_991, size = 0),
                "too large" to newsAsset("99.1", NEWS_991, size = 200_001),
                "no hash" to newsAsset("99.1", NEWS_991, digest = "null"),
                "another kind of hash" to newsAsset("99.1", NEWS_991, digest = "\"sha1:ab\""),
            )
        for ((what, asset) in cases) assertNull(what, file(asset))
        assertNull(readNewsFile("<html>", number))
    }

    @Test
    fun theBeginningIsWholeSentencesAndTheRestComesAfter() {
        assertEquals("Short. Very short." to "", beginning("Short. Very short."))
        assertEquals("One two. Three." to "Four five.", beginning("One two. Three. Four five.", 16))
        // Never less than one sentence, and a text that is one sentence is not cut.
        assertEquals("One two three." to "Four.", beginning("One two three. Four.", 5))
        assertEquals("One two three four" to "", beginning("One two three four", 5))
        // An abbreviation ends no sentence.
        assertEquals(
            "Tags, z. B. Das Cover." to "Mehr.",
            beginning("Tags, z. B. Das Cover. Mehr.", 12),
        )
    }
}
