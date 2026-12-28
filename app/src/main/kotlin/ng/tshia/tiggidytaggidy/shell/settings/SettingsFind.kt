package ng.tshia.tiggidytaggidy.shell.settings

import ng.tshia.tiggidytaggidy.shell.list.foldForSearch

/**
 * What the search looks into for one setting (SPEC-settings-search 7), each folded
 * ([foldForSearch]): its [name], its [choices], the name of its [page], the [words] of its own that
 * no screen shows, and what stands [below] its name. More than one text is one per line.
 */
internal class FindTexts(
    name: String,
    page: String,
    choices: List<String> = emptyList(),
    words: String = "",
    below: List<String> = emptyList(),
) {
    private val page = foldForSearch(page)
    private val weighted =
        listOf(
            foldForSearch(name) to NAME,
            foldForSearch(choices.joinToString("\n")) to CHOICE,
            this.page to PAGE,
            foldForSearch(words) to OWN_WORDS,
            foldForSearch(below.joinToString("\n")) to BELOW,
        )

    /** How well the setting fits [typed]; 0 when one of the words is nowhere in it. */
    fun score(typed: List<String>): Int {
        val best = typed.map { word ->
            weighted.maxOf { (text, weight) -> weight * text.fit(word) }
        }
        return if (0 in best) 0 else best.sum()
    }

    /** Whether the name of the page itself was typed. */
    fun isPage(typed: List<String>): Boolean = typed.all { page.fit(it) > 0 }

    private companion object {
        const val NAME = 10
        const val CHOICE = 6
        const val PAGE = 5
        const val OWN_WORDS = 4
        const val BELOW = 1
    }
}

/** The settings [found] on the page [place], in the page's order. */
internal data class FoundOn<T>(val place: SettingsPlace, val found: List<T>)

/** The words of [typed], folded; signs between them do not count. */
internal fun typedWords(typed: String): List<String> =
    foldForSearch(typed).split(NoLetter).filter { it.isNotEmpty() }

/**
 * Those of [all] that hold every one of [words], by page, the page with the best find first
 * (SPEC-settings-search 8 and 9).
 */
internal fun <T> findSettings(
    words: List<String>,
    all: List<Pair<T, FindTexts>>,
    placeOf: (T) -> SettingsPlace,
): List<FoundOn<T>> =
    all.map { (setting, texts) -> Triple(setting, texts, texts.score(words)) }
        .filter { (_, _, score) -> score > 0 }
        .groupBy { (setting, _, _) -> placeOf(setting) }
        .map { (place, hits) ->
            val best = hits.maxOf { it.third } + if (hits.first().second.isPage(words)) 5 else 0
            best to FoundOn(place, hits.map { it.first })
        }
        .sortedByDescending { it.first }
        .map { it.second }

/**
 * Where the first of [words] that is in [text] stands in it, to be drawn stronger; null when none
 * is. Counted in the text as it is written: "ß" is one letter there and two in what is compared.
 */
internal fun markIn(text: String, words: List<String>): IntRange? {
    val from = mutableListOf<Int>()
    val folded = buildString {
        text.forEachIndexed { index, letter ->
            val plain = foldForSearch(letter.toString())
            append(plain)
            repeat(plain.length) { from += index }
        }
    }
    for (word in words) {
        val at = folded.placeOf(word) ?: continue
        return from[at]..from[at + word.length - 1]
    }
    return null
}

/** 3 when [word] begins a word here, 2 when it is inside one, else 0. */
private fun String.fit(word: String): Int {
    val at = placeOf(word) ?: return 0
    return if (beginsWord(at)) 3 else 2
}

/**
 * Where [word] is: at the start of a word before anywhere else; inside one only from
 * [INSIDE_LETTERS] letters on.
 */
private fun String.placeOf(word: String): Int? {
    val places = generateSequence(indexOf(word)) { indexOf(word, it + 1) }.takeWhile { it >= 0 }
    return places.firstOrNull(::beginsWord)
        ?: places.firstOrNull()?.takeIf { word.length >= INSIDE_LETTERS }
}

private fun String.beginsWord(at: Int): Boolean = at == 0 || !this[at - 1].isLetterOrDigit()

private const val INSIDE_LETTERS = 3

private val NoLetter = Regex("[^\\p{L}\\p{N}]+")
