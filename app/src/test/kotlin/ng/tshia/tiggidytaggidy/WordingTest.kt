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
        setOf("settings_requirement_done", "song_sugg_done", "notification_progress_text")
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
                re("(?-i:\\b(laden|geladen|Laden|Geladen|Lädt)\\b)|lädt die App"),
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
            Rule("2: time, not align", "en", re("\\balign")),
            Rule("5: Undo, not take back", "en", re("\\b(take|taken|taking)\\b.{0,25}\\bback\\b")),
            Rule("6: Start over, not Retry", "en", re("\\bretry\\b")),
            Rule(
                "1 and 3: Work on songs now and synced lyrics, never synchronise",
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

    private val languages = mapOf("en" to "values", "de" to "values-de")

    /** "language:key" to what is wrong with it. */
    private fun violations(): Map<String, List<String>> {
        val found = mutableMapOf<String, MutableList<String>>()
        for ((language, dir) in languages) {
            val all = texts(dir)
            for (rule in rules.filter { it.language == language }) {
                for ((key, items) in all) {
                    if (rule.allows(key)) continue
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
        val KNOWN_VIOLATIONS: Set<String> =
            setOf(
                "de:channel_alignment",
                "de:clean_up_take_back",
                "de:clean_up_undo_hint",
                "de:cover_change_why_picture",
                "de:last_run_button",
                "de:last_run_confirm",
                "de:last_run_done",
                "de:last_run_done_not",
                "de:last_run_text",
                "de:last_run_title",
                "de:licences_gm_hint",
                "de:licences_models_hint",
                "de:list_accept_note_run_not_last",
                "de:list_accept_song_behind",
                "de:list_accept_why_battery_low",
                "de:list_accept_why_no_room",
                "de:list_accept_why_unreadable",
                "de:list_download",
                "de:list_genre_mood_text",
                "de:list_progress_label",
                "de:list_progress_title",
                "de:notice_battery_text",
                "de:notice_battery_waiting",
                "de:notice_models_title",
                "de:notification_aligning",
                "de:notification_aligning_song",
                "de:notification_battery_title",
                "de:notification_low_battery_title",
                "de:notification_models_title",
                "de:row_lyrics_taken_back",
                "de:row_lyrics_waiting",
                "de:search_hint",
                "de:settings_bar_hint",
                "de:settings_consent_text",
                "de:settings_consent_title",
                "de:settings_delete_text",
                "de:settings_gm_consent_text",
                "de:settings_gm_consent_title",
                "de:settings_gm_delete_text",
                "de:settings_model_aligner",
                "de:settings_model_missing",
                "de:settings_model_partial",
                "de:settings_sub_lyrics",
                "de:settings_sub_mood",
                "de:settings_undo_delete_text",
                "de:settings_undo_none",
                "de:settings_undo_room",
                "de:settings_work_check_sub",
                "de:setup_battery_text",
                "de:setup_genre_mood_text",
                "de:setup_mode_title",
                "de:setup_models_action",
                "de:setup_models_state_downloading",
                "de:setup_models_state_off",
                "de:setup_models_state_on",
                "de:setup_models_text",
                "de:setup_models_title",
                "de:setup_notifications_text",
                "de:song_check_not_yet",
                "de:song_genre_cannot_be_heard",
                "de:song_genre_heard",
                "de:song_lyrics_aligning",
                "de:song_lyrics_taken_back",
                "de:song_lyrics_waiting",
                "de:song_mood_cannot_be_heard",
                "de:song_sugg_foot",
                "de:song_sugg_undo_offered",
                "de:song_undo_action",
                "de:song_undo_changed",
                "de:song_undo_confirm",
                "de:song_undo_done",
                "de:song_undo_failed",
                "de:song_undo_title",
                "de:sync_button",
                "de:sync_low_battery",
                "de:sync_no_battery",
                "de:sync_no_models",
                "de:sync_none",
                "de:sync_running",
                "de:sync_title",
                "de:sync_waiting",
                "de:sync_what",
                "en:channel_alignment",
                "en:clean_up_take_back",
                "en:clean_up_undo_hint",
                "en:last_run_button",
                "en:last_run_confirm",
                "en:last_run_done",
                "en:last_run_text",
                "en:last_run_title",
                "en:list_accept_note_run_not_last",
                "en:list_accept_why_unreadable",
                "en:list_progress_label",
                "en:list_progress_title",
                "en:notice_battery_text",
                "en:notice_battery_waiting",
                "en:notification_aligning",
                "en:notification_aligning_song",
                "en:notification_battery_title",
                "en:notification_low_battery_title",
                "en:notification_models_title",
                "en:row_lyrics_taken_back",
                "en:row_lyrics_waiting",
                "en:settings_bar_hint",
                "en:settings_delete_text",
                "en:settings_interval_title",
                "en:settings_model_aligner",
                "en:settings_undo_delete_text",
                "en:settings_undo_none",
                "en:settings_undo_room",
                "en:settings_work_check_sub",
                "en:setup_battery_text",
                "en:setup_notifications_text",
                "en:song_lyrics_aligning",
                "en:song_lyrics_taken_back",
                "en:song_lyrics_waiting",
                "en:song_sugg_foot",
                "en:song_sugg_lyrics_synced",
                "en:song_sugg_undo_offered",
                "en:song_undo_action",
                "en:song_undo_changed",
                "en:song_undo_confirm",
                "en:song_undo_done",
                "en:song_undo_failed",
                "en:song_undo_no_room",
                "en:song_undo_title",
                "en:sync_button",
                "en:sync_low_battery",
                "en:sync_no_battery",
                "en:sync_no_models",
                "en:sync_none",
                "en:sync_running",
                "en:sync_title",
                "en:sync_waiting",
                "en:sync_what",
            )
    }
}
