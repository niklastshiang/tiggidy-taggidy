package ng.tshia.tiggidytaggidy.update

import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber
import org.json.JSONException
import org.json.JSONObject

/** One point or one change of a release: its name and what is said about it. */
data class NewsText(val title: String, val text: String)

/** The lists of changes, in the order of their tabs; [key] is their name in the file. */
enum class ChangeKind(val key: String) {
    NEW("new"),
    CHANGED("changed"),
    FIXED("fixed"),
}

/** What a release brings: the [points] of its news and every change; an empty list is left out. */
data class ReleaseNews(
    val points: List<NewsText>,
    val changes: Map<ChangeKind, List<NewsText>>,
)

/** Where the news of a release lie: [bytes] long with [sha256] (hex) at [url]. */
internal data class NewsFile(val url: String, val bytes: Long, val sha256: String)

/** The name of a release's news, as the release workflow gives it (ADR 0016). */
internal fun newsName(number: ReleaseNumber) = "news-$number.json"

/**
 * The news file in GitHub's answer [json] about the release [number]; null when there is none the
 * app would read (SPEC-update-sheet, "Where the words come from").
 */
internal fun readNewsFile(json: String, number: ReleaseNumber): NewsFile? =
    try {
        val assets = JSONObject(json).getJSONArray("assets")
        (0 until assets.length())
            .map { assets.getJSONObject(it) }
            .singleOrNull { it.getString("name") == newsName(number) }
            ?.let { asset ->
                val sha256 = DIGEST.matchEntire(asset.getString("digest"))?.groupValues?.get(1)
                NewsFile(
                        asset.getString("browser_download_url"),
                        asset.getLong("size"),
                        sha256.orEmpty().lowercase(),
                    )
                    .takeIf {
                        it.url == "${DOWNLOADS}v$number/${newsName(number)}" &&
                            it.bytes in 1..MAX_NEWS_BYTES &&
                            it.sha256.isNotEmpty()
                    }
            }
    } catch (_: JSONException) {
        // The same as no file: the update itself does not need it.
        null
    }

/**
 * The news in the file [json] of the release [number], in [language] (a code of two letters) where
 * the file has it and in English where not; null when it cannot be used. The text comes from
 * outside: no more of it is taken than a page can hold.
 */
fun readNews(json: String, number: ReleaseNumber, language: String): ReleaseNews? =
    try {
        val file = JSONObject(json)
        if (file.getInt("format") != NEWS_FORMAT || file.getString("number") != "$number") {
            null
        } else {
            val points = file.getJSONObject("points")
            val changes = file.getJSONObject("changes")
            val lists = changes.optJSONObject(language) ?: changes.getJSONObject(ENGLISH)
            ReleaseNews(
                texts(points, if (points.has(language)) language else ENGLISH),
                ChangeKind.entries
                    .associateWith { texts(lists, it.key) }
                    .filterValues { it.isNotEmpty() },
            )
        }
    } catch (_: JSONException) {
        null
    }

private fun texts(of: JSONObject, key: String): List<NewsText> {
    val list = of.getJSONArray(key)
    return (0 until minOf(list.length(), MAX_TEXTS)).map {
        val one = list.getJSONObject(it)
        NewsText(one.getString("title").take(MAX_TEXT), one.getString("text").take(MAX_TEXT))
    }
}

/**
 * [text] as what is seen at once and what comes after a tap on "More": whole sentences, as many as
 * fit into [room] letters and at least one.
 */
internal fun beginning(text: String, room: Int = 150): Pair<String, String> {
    if (text.length <= room) return text to ""
    val ends = SENTENCE_END.findAll(text).map { it.range.first }.toList()
    val end = ends.lastOrNull { it <= room } ?: ends.firstOrNull() ?: return text to ""
    return text.take(end) to text.drop(end).trim()
}

/** A space after the end of a sentence; "e. g." and "z. B." end none. */
private val SENTENCE_END = Regex("(?<=[\\p{L}\\d\\p{Pe}\\p{Pf}\"“]{2}[.!?]) (?=[\\p{Lu}„“\"«])")

private const val NEWS_FORMAT = 1
private const val ENGLISH = "en"

/** The file of release 15.0 would have 15 KB. */
internal const val MAX_NEWS_BYTES = 200_000L
private const val MAX_TEXTS = 100
private const val MAX_TEXT = 2_000
