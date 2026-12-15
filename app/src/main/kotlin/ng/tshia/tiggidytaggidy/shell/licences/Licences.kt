package ng.tshia.tiggidytaggidy.shell.licences

import org.json.JSONArray
import org.json.JSONObject

/**
 * A library built into the app, as `scripts/licences.py` wrote it: [licence] is the one the app
 * takes, [url] the project's page, [texts] the files with its licence text and notices; none when
 * the project publishes none.
 */
data class Library(
    val name: String,
    val version: String,
    val licence: String,
    val url: String,
    val texts: List<String>,
    /**
     * For a source whose code was ported into the app: what was taken from it, by language code;
     * none for a library.
     */
    val taken: Map<String, String> = emptyMap(),
) {
    /** What was taken, in [language] (a code such as "de"), else in English; null: nothing. */
    fun takenIn(language: String): String? = taken[language] ?: taken[ENGLISH]

    /** Names the library; two versions of one library are two. */
    val id: String
        get() = "$name $version".trim()
}

private const val ENGLISH = "en"

/** What the app shows under "Licences": the file of its own licence, and its libraries. */
data class Licences(val app: String, val libraries: List<Library>)

/** The app's licences; [read] gives the text of a file of `assets/licences/`. */
class LicenceSource(private val read: (String) -> String) {
    /** The index, read once. */
    val licences: Licences by lazy {
        val index = JSONObject(read("index.json"))
        Licences(index.getString("app"), index.getJSONArray("libraries").objects().map(::library))
    }

    /** The library [id] names; null when there is none (an id saved by an older version). */
    fun library(id: String): Library? = licences.libraries.firstOrNull { it.id == id }

    /** The paragraphs of [files], one file after the other. */
    fun paragraphs(files: List<String>): List<String> = files.flatMap { paragraphsOf(read(it)) }

    private fun library(json: JSONObject): Library {
        val texts = json.getJSONArray("texts")
        return Library(
            name = json.getString("name"),
            version = json.getString("version"),
            licence = json.getString("licence"),
            url = json.getString("url"),
            texts = List(texts.length()) { texts.getString(it) },
            taken =
                json
                    .optJSONObject("taken")
                    ?.let { words -> words.keys().asSequence().associateWith(words::getString) }
                    .orEmpty(),
        )
    }

    private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
}

/**
 * The paragraphs of a licence text. The texts are broken for a terminal's width, which is wider
 * than a phone: a line that was only broken because the next word did not fit goes on in the same
 * line. Every other break stays, and no word is changed.
 */
internal fun paragraphsOf(text: String): List<String> =
    text.split(BlankLines).map(::unwrapped).filter { it.isNotEmpty() }

private fun unwrapped(block: String): String {
    val lines = block.lines().map { it.trimEnd() }.filter { it.isNotEmpty() }
    // An indentation counts: it took its room from the line.
    val width = (lines.maxOfOrNull { it.length } ?: 0).coerceIn(NARROWEST_WRAP, WIDEST_WRAP)
    return buildString {
        lines.forEachIndexed { index, indented ->
            val line = indented.trimStart()
            if (index > 0) {
                val full = lines[index - 1].length + 1 + line.substringBefore(' ').length > width
                val own = line.contains(OwnLine) || indented.length - line.length >= CENTRED
                append(if (full && !own) ' ' else '\n')
            }
            append(line)
        }
    }
}

private val BlankLines = Regex("""\n\s*\n""")

/** A line that begins something of its own: a copyright, an address, or an item of a list. */
private val OwnLine = Regex("""^(Copyright\b|https?://|[-*•]\s|\(?\w{1,3}[.)]\s)""")

/** No licence text is wrapped narrower: shorter lines end where their author ended them. */
private const val NARROWEST_WRAP = 50

/** Nor wider than a terminal: a longer line is one its author did not wrap. */
private const val WIDEST_WRAP = 80

/** A line indented this far is centred: a heading. */
private const val CENTRED = 16
