package ng.tshia.tiggidytaggidy.shell.song

import java.util.Locale
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodRecalled
import ng.tshia.tiggidytaggidy.genremood.GenreSource

/** Why a song has no genre or no mood the app could add (SPEC-genre-mood 12). */
enum class NoneBecause {
    /** A format without a decoder (Opus). */
    CANNOT_BE_HEARD,

    /** A damaged file, or a song under 3 s. */
    NOTHING_HEARD,

    /** The mood models are not on the phone (the mood only). */
    NEEDS_MODELS,
}

/**
 * What the rows Genre and Mood say beyond the file's values (SPEC-genre-mood 16): where the genre
 * the app wrote came from, and why a field on the bar is empty when the reason is known.
 */
data class GenreMoodView(
    val genreSource: GenreSource? = null,
    val genreWhy: NoneBecause? = null,
    val moodWhy: NoneBecause? = null,
)

/** The separator the app writes between several values of one tag (SPEC-genre-mood 7). */
private const val JOINED = "; "

/** The values of a tag as the file has them: split at ";" with or without spaces around it. */
private val SEPARATOR = Regex("\\s*;\\s*")

internal fun valuesOf(text: String): List<String> =
    text.split(SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }

/**
 * The view of the genre [inFile] and the mood [moodInFile] by what [recalled] says of the file as
 * it is. [genreMissing] says whether the bar reads the genre as empty (nothing, or a top category
 * alone); [genreOnBar] and [moodOnBar] whether the items are on the bar and [modelsReady] whether
 * the mood models are on the phone.
 */
internal fun genreMoodView(
    recalled: GenreMoodRecalled,
    inFile: String?,
    moodInFile: String?,
    genreMissing: Boolean,
    genreOnBar: Boolean,
    moodOnBar: Boolean,
    modelsReady: Boolean,
): GenreMoodView {
    val genre = inFile?.takeIf { it.isNotBlank() }
    val mood = moodInFile?.takeIf { it.isNotBlank() }
    return GenreMoodView(
        genreSource = genre?.let { recalled.genre.sourceOf(it) },
        genreWhy = if (genreMissing && genreOnBar) recalled.genre.why() else null,
        moodWhy =
            if (mood == null && moodOnBar) {
                recalled.mood.why() ?: NoneBecause.NEEDS_MODELS.takeUnless { modelsReady }
            } else {
                null
            },
    )
}

/** What the app wrote, by the memory: a genre written or found, while the file holds just it. */
private fun Field.sourceOf(inFile: String): GenreSource? =
    when (state) {
        FieldState.Written,
        FieldState.Found -> source.takeIf { valuesOf(inFile) == values }
        else -> null
    }

private fun Field.why(): NoneBecause? =
    when (state) {
        FieldState.CannotBeHeard -> NoneBecause.CANNOT_BE_HEARD
        FieldState.NothingHeard -> NoneBecause.NOTHING_HEARD
        else -> null
    }

/**
 * The 30 moods (SPEC-genre-mood 6) and "Aggressive" and "Relaxed", the five older moods' two that
 * are not among them, as the file has them, and the text of each.
 */
internal val MOOD_WORDS: Map<String, Int> =
    mapOf(
        "Calm" to R.string.mood_calm,
        "Cool" to R.string.mood_cool,
        "Dark" to R.string.mood_dark,
        "Deep" to R.string.mood_deep,
        "Dramatic" to R.string.mood_dramatic,
        "Dream" to R.string.mood_dream,
        "Emotional" to R.string.mood_emotional,
        "Energetic" to R.string.mood_energetic,
        "Epic" to R.string.mood_epic,
        "Fun" to R.string.mood_fun,
        "Funny" to R.string.mood_funny,
        "Groovy" to R.string.mood_groovy,
        "Happy" to R.string.mood_happy,
        "Heavy" to R.string.mood_heavy,
        "Hopeful" to R.string.mood_hopeful,
        "Inspiring" to R.string.mood_inspiring,
        "Love" to R.string.mood_love,
        "Meditative" to R.string.mood_meditative,
        "Melancholic" to R.string.mood_melancholic,
        "Motivational" to R.string.mood_motivational,
        "Party" to R.string.mood_party,
        "Positive" to R.string.mood_positive,
        "Powerful" to R.string.mood_powerful,
        "Relaxing" to R.string.mood_relaxing,
        "Romantic" to R.string.mood_romantic,
        "Sad" to R.string.mood_sad,
        "Sexy" to R.string.mood_sexy,
        "Soft" to R.string.mood_soft,
        "Upbeat" to R.string.mood_upbeat,
        "Uplifting" to R.string.mood_uplifting,
        "Aggressive" to R.string.mood_aggressive,
        "Relaxed" to R.string.mood_relaxed,
    )

private val MOODS_BY_LOWER_CASE: Map<String, Int> = MOOD_WORDS.mapKeys {
    it.key.lowercase(Locale.ROOT)
}

/**
 * The moods of [inFile] (several joined by ";", with or without spaces around it), each in the
 * phone's language when it is one of the 32 in any case, as the file has it otherwise; [word] gives
 * a string's text.
 */
internal inline fun moodsShown(inFile: String?, word: (Int) -> String): List<String> =
    inFile?.let(::valuesOf)?.map { mood -> moodWordFor(mood)?.let(word) ?: mood }.orEmpty()

internal fun moodWordFor(mood: String): Int? = MOODS_BY_LOWER_CASE[mood.lowercase(Locale.ROOT)]
