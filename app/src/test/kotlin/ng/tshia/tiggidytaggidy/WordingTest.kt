package ng.tshia.tiggidytaggidy

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * The word list of release 8 (docs/wording.md, last section) as a test: a table of banned words per
 * language, each with the concept of the list it belongs to and the keys where the word is allowed,
 * and the names that one text quotes of another's button. A failing run names the key and the
 * concept, so it says which row of the list is violated.
 *
 * [KNOWN_VIOLATIONS] holds the keys of the old texts that still break a rule, as "language:key".
 * Each part of the pass over the old strings (app-shell-146 to 149) removes its keys from it; a key
 * is never added to it (a new text is written with the list's words from the start). The test fails
 * when a key breaks a rule and is not in the list, and when a key is in the list and no longer
 * breaks a rule, so the list can only get shorter.
 */
class WordingTest {
    private class Rule(
        val concept: String,
        val language: String,
        val banned: Regex,
        val allowedKeys: Set<String> = emptySet(),
        /** Keys that begin so are allowed too (the status card's strings, SPEC-status). */
        val allowedPrefixes: Set<String> = emptySet(),
    ) {
        fun allows(key: String) = key in allowedKeys || allowedPrefixes.any { key.startsWith(it) }
    }

    private fun re(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

    /**
     * "done" / "fertig" is for what the app has finished handling, never for the bar (concept 10).
     */
    private val finished =
        setOf(
            "settings_requirement_done",
            "song_sugg_done",
            "notification_progress_text",
            // quotes the status card's "x of y songs done" (a run's progress)
            "news_8_1_text",
            // the songs a run is through with (SPEC-studio-view 5)
            "studio_finished",
        )
    private val statusCard = setOf("status_")

    private val rules =
        listOf(
            Rule(
                "3 and 2: synchronise only the result, time the lyrics",
                "de",
                re("synchronisier"),
                setOf("bar_item_synced_lyrics", "sync_no_lyrics", "song_sugg_lyrics_synced"),
            ),
            Rule("5: Rückgängig, not zurücknehmen", "de", re("zurücknehm|zurückgenommen")),
            Rule("13: Handy, not Telefon", "de", re("Telefon")),
            Rule("14: Interpret, not Künstler", "de", re("Künstler")),
            Rule("15: Ladegerät, not Ladekabel", "de", re("Ladekabel")),
            Rule(
                "6 and 7: Nochmal versuchen is only the try again of a failure",
                "de",
                re("Nochmal versuchen"),
                setOf("list_grants_try_again"),
            ),
            Rule(
                "23: herunterladen for the download, laden only for the battery",
                "de",
                re(
                    "(?-i:\\b(laden|geladen|Laden|Geladen|Lädt)\\b)|lädt die App(?![^.:;]*herunter)",
                ),
            ),
            Rule("voice: die App, never ich", "de", re("\\bich\\b")),
            Rule(
                "10: fertig / erledigt is not the word for the bar",
                "de",
                re("\\b(fertig|erledigt)\\b"),
                finished +
                    setOf(
                        "list_accept_cancelling", // the app finishes the song it is writing
                        "list_accept_why_done", // every song of a run has been dealt with
                        "settings_mode_note_manual", // a song in the middle of a write is finished
                        "settings_mode_note_manual_run",
                    ),
                statusCard,
            ),
            Rule("1: Jetzt loslegen, not Jetzt bearbeiten", "de", re("Jetzt bearbeiten")),
            Rule("1: Start now, not Work on songs now", "en", re("Work on songs now")),
            Rule("2: time, not align", "en", re("\\balign")),
            Rule("5: Undo, not take back", "en", re("\\b(take|taken|taking)\\b.{0,25}\\bback\\b")),
            Rule("6: Start over, not Retry", "en", re("\\bretry\\b")),
            Rule(
                "1 and 3: Start now and synced lyrics, never synchronise",
                "en",
                re("synchronis"),
            ),
            Rule(
                "25: Also look for new songs, not check for new songs",
                "en",
                re("check for new songs"),
            ),
            Rule(
                "10: done is not the word for the bar",
                "en",
                re("\\bdone\\b"),
                finished,
                statusCard,
            ),
        )

    /** A text that quotes the name of another text's button: it holds that button's text. */
    private val quotes =
        listOf(
            "song_sugg_foot" to "song_undo_action",
            "song_sugg_undo_offered" to "song_undo_action",
            "clean_up_take_back" to "last_run_button",
            "last_run_text" to "song_retry",
            "settings_work_check_sub" to "sync_title",
            "settings_work_metered" to "sync_title",
            "status_asks_other" to "sync_title",
            "status_work_now" to "sync_title",
            "sync_button" to "sync_title",
            "news_9_2_text" to "sync_title",
            "news_10_2_text" to "settings_bar_title",
            "news_10_4_text" to "settings_cover_title",
            "news_10_5_text" to "place_songs",
            "news_11_4_text" to "settings_about_title",
            "news_11_4_text" to "settings_report_title",
            "news_12_0_2_text" to "tile_backup",
            "news_12_0_3_text" to "place_suggestions",
            "news_12_1_1_text" to "tile_look",
            "news_12_1_1_text" to "settings_thickness_light",
            "news_12_1_1_text" to "settings_thickness_medium",
            "news_12_1_1_text" to "settings_thickness_bold",
            "news_13_0_3_text" to "status_working_title",
            "news_14_0_1_text" to "own_text_title",
            "news_14_0_3_text" to "sync_title",
            "news_14_0_4_text" to "settings_thickness_bold",
            "news_15_0_2_text" to "place_log",
            "news_15_0_2_text" to "wrap_card_soon_look",
            "news_15_0_3_text" to "wrap_share",
            "news_16_0_1_text" to "settings_about_title",
            "news_16_0_1_text" to "updates_switch",
            "news_16_0_2_text" to "updates_look",
            "news_16_0_3_title" to "wrap_fact_title",
            "news_16_1_2_text" to "news_settings_open",
            "news_16_1_2_text" to "settings_about_title",
            "news_16_1_3_text" to "status_working_title",
            "settings_cover_limit_note" to "settings_cover_shrink",
            "settings_search_none_songs" to "place_songs",
            "backup_folder_open_sub" to "mode_manual_title",
            "backup_open_note" to "mode_manual_title",
            "backup_out_undo" to "settings_undo_title",
        )

    private fun texts(dir: String): Map<String, List<String>> {
        val file = File("src/main/res/$dir/strings.xml")
        assertTrue("$file exists", file.exists())
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val found = mutableMapOf<String, List<String>>()
        for (tag in listOf("string", "plurals")) {
            val nodes = root.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val node = nodes.item(i) as Element
                found[node.getAttribute("name")] =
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

    /** The rules are English and German; the quoted names are checked in every language. */
    private val languages =
        mapOf("en" to "values", "de" to "values-de") +
            listOf("es", "fr", "it", "nl", "pl", "pt", "ro", "tr", "uk").associateWith {
                "values-$it"
            }

    /** "language:key" to what is wrong with it. */
    private fun violations(): Map<String, List<String>> {
        val found = mutableMapOf<String, MutableList<String>>()
        for ((language, dir) in languages) {
            val all = texts(dir)
            for (rule in rules.filter { it.language == language }) {
                for ((key, items) in all) {
                    // Words the owner may type in the settings' search; no screen shows them.
                    if (rule.allows(key) || key.startsWith("find_")) continue
                    val hit = items.firstOrNull { rule.banned.containsMatchIn(it) } ?: continue
                    found
                        .getOrPut("$language:$key") { mutableListOf() }
                        .add("concept ${rule.concept}: $hit")
                }
            }
            for ((host, button) in quotes) {
                val name = all.getValue(button).single()
                if (all.getValue(host).none { name in it }) {
                    found
                        .getOrPut("$language:$host") { mutableListOf() }
                        .add("quotes the name of $button, \"$name\", wrongly")
                }
            }
        }
        return found
    }

    @Test
    fun noTextBreaksTheWordListExceptTheKnownViolations() {
        val found = violations()
        val fresh = found.keys - KNOWN_VIOLATIONS
        assertTrue(
            "New violations of docs/wording.md (write the text with the list's words, never add " +
                "a key to KNOWN_VIOLATIONS):\n" +
                fresh.sorted().joinToString("\n") { "  $it: ${found.getValue(it)}" },
            fresh.isEmpty(),
        )
        val mended = KNOWN_VIOLATIONS - found.keys
        assertTrue(
            "Keys in KNOWN_VIOLATIONS that break no rule any more (remove them):\n" +
                mended.sorted().joinToString("\n") { "  $it" },
            mended.isEmpty(),
        )
    }

    @Test
    fun everyKeyOfTheListsExists() {
        val allKeys = languages.mapValues { texts(it.value).keys }
        for (rule in rules) {
            for (key in rule.allowedKeys) {
                assertTrue(
                    "${rule.concept}: allowed key $key is not in ${rule.language}",
                    key in allKeys.getValue(rule.language),
                )
            }
        }
        for (entry in KNOWN_VIOLATIONS) {
            val (language, key) = entry.split(":", limit = 2)
            assertTrue("$entry is not a key", key in allKeys.getValue(language))
        }
        for ((host, button) in quotes) {
            for (keys in allKeys.values) {
                assertTrue("$host and $button exist", host in keys && button in keys)
            }
        }
    }

    private companion object {
        /** Empty since app-shell-149: every text passes the list; a key is never added. */
        val KNOWN_VIOLATIONS: Set<String> = emptySet()
    }
}
