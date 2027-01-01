package ng.tshia.tiggidytaggidy.shell.wrapup

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt
import ng.tshia.tiggidytaggidy.library.WrapKind
import ng.tshia.tiggidytaggidy.library.WrapShare
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber
import ng.tshia.tiggidytaggidy.shell.song.valuesOf

/** What the Wrap-Up needs of a song of the index. */
data class WrapSong(
    val title: String,
    val artist: String?,
    val genre: String?,
    val mood: String?,
    val bpm: Int?,
    val year: Int?,
    /** When the file came to the phone, in seconds. */
    val addedAt: Long,
    /** False for a song that was there when the app was set up. */
    val new: Boolean,
)

/** A name and how many songs have it. */
data class Counted(val name: String, val songs: Int)

data class MonthCount(val month: YearMonth, val songs: Int)

/** The month with most new songs, and the way there. */
data class NewSongs(val songs: Int, val months: List<MonthCount>, val best: MonthCount?)

/** When the new songs came: [perHour] has 24 numbers. */
data class Hours(
    val perHour: List<Int>,
    /** The first of the six hours in a row with most songs, and their share in percent. */
    val from: Int,
    val percent: Int,
    val part: DayPart,
    val best: Int,
    /** The longest stretch of two to twelve hours without a song: first hour and length. */
    val quiet: Pair<Int, Int>?,
) {
    fun strong(hour: Int): Boolean = Math.floorMod(hour - from, HOURS_A_DAY) < STRONG_HOURS
}

/** The artists with most new songs; [percent] is the share of all new songs they have together. */
data class Acts(val acts: List<Counted>, val percent: Int)

/** A genre of which there was nothing until [since]. */
data class NewGenre(val name: String, val since: YearMonth, val songs: Int)

/** Genres with their share in percent, and the commonest moods as the files have them. */
data class Sound(val genres: List<Counted>, val moods: List<String>, val new: NewGenre?)

/** The tempo of the new songs; [spread] counts them in steps of ten BPM from [SPREAD_FIRST]. */
data class Pulse(
    val median: Int,
    val spread: List<Int>,
    val fastest: Pair<String, Int>,
    val calmest: Pair<String, Int>,
) {
    /** How long a beat of the median is; the bars bounce with it (SPEC-wrap-up 10). */
    val beatMs: Int
        get() = MINUTE_MS / median
}

/** Songs per decade (1970, 1980 …), the oldest song and the share of the decade it is now. */
data class Decades(
    /** The last ones, as many as the page has room for. */
    val decades: List<Pair<Int, Int>>,
    /** How many there are, those without room included. */
    val count: Int,
    val oldest: Pair<String, Int>,
    val percentNow: Int?,
)

/** What the app improved, and the complete songs in percent then and now. */
data class StudioWork(val kinds: List<Pair<WrapKind, Int>>, val complete: Pair<Int, Int>?) {
    val total: Int
        get() = kinds.sumOf { it.second }
}

/** A piece of the studio's ring in degrees, the first from the top. */
data class RingPiece(val kind: WrapKind, val from: Float, val sweep: Float)

/** A few improvements are a piece each, more of them a piece for each kind (SPEC-wrap-up 17). */
fun StudioWork.ring(): List<RingPiece> {
    val pieces =
        if (total <= SINGLY) kinds.flatMap { (kind, n) -> List(n) { kind to 1 } } else kinds
    var before = 0
    return pieces.map { (kind, n) ->
        RingPiece(kind, 360f * before / total, 360f * n / total).also { before += n }
    }
}

/** Up to so many improvements each one is seen in the ring. */
internal const val SINGLY = 12

/** When someone's songs come (SPEC-wrap-up 9); [ANY]: at no time more than at another. */
enum class DayPart {
    NIGHT,
    MORNING,
    DAY,
    EVENING,
    ANY,
}

/** How someone's songs sound (SPEC-wrap-up 9); [OPEN]: nothing is known of their moods. */
enum class Taste(vararg val moods: String) {
    DREAMY("Dream", "Deep", "Meditative", "Calm", "Soft", "Relaxing", "Relaxed", "Cool"),
    LIVELY(
        "Energetic",
        "Party",
        "Powerful",
        "Upbeat",
        "Groovy",
        "Fun",
        "Motivational",
        "Heavy",
        "Epic",
        "Aggressive",
    ),
    SUNNY("Happy", "Positive", "Hopeful", "Uplifting", "Inspiring", "Funny"),
    TENDER("Love", "Romantic", "Sexy", "Emotional"),
    DARK("Dark", "Melancholic", "Sad", "Dramatic"),
    OPEN,
}

/** The pages, in their order. */
enum class WrapPage {
    OPENING,
    NEW_SONGS,
    HOURS,
    ACTS,
    SOUND,
    PULSE,
    DECADES,
    STUDIO,
    TOUR,
    FINALE,
}

/** One Wrap-Up: what each page says; a page without enough to say is null (SPEC-wrap-up 7). */
data class WrapUp(
    val span: WrapSpan,
    /** The first day of the span the app knows something of. */
    val since: LocalDate,
    val newSongs: NewSongs?,
    val hours: Hours?,
    val acts: Acts?,
    val sound: Sound?,
    val pulse: Pulse?,
    val decades: Decades?,
    val studio: StudioWork?,
    /** The app's releases in the span, the oldest first. */
    val tour: List<ReleaseNumber>,
    val taste: Taste,
) {
    val songs: Int
        get() = newSongs?.songs ?: 0

    val improvements: Int
        get() = studio?.total ?: 0

    val dayPart: DayPart
        get() = hours?.part ?: DayPart.ANY

    /** Whether there is enough to be worth a card and a notification (SPEC-wrap-up 13, 15). */
    val worthALook: Boolean
        get() = songs >= WORTH_A_LOOK || improvements >= WORTH_A_LOOK

    val pages: List<WrapPage>
        get() =
            WrapPage.entries.filter {
                when (it) {
                    WrapPage.OPENING,
                    WrapPage.FINALE -> true
                    WrapPage.NEW_SONGS -> newSongs != null
                    WrapPage.HOURS -> hours != null
                    WrapPage.ACTS -> acts != null
                    WrapPage.SOUND -> sound != null
                    WrapPage.PULSE -> pulse != null
                    WrapPage.DECADES -> decades != null
                    WrapPage.STUDIO -> studio != null
                    WrapPage.TOUR -> tour.isNotEmpty()
                }
            }
}

/** Everything a Wrap-Up is worked out from. */
data class WrapFacts(
    val songs: List<WrapSong>,
    val work: Map<WrapKind, Int> = emptyMap(),
    val firstWork: LocalDate? = null,
    val shares: List<WrapShare> = emptyList(),
    /** The app's releases with their day, up to the one that runs. */
    val releases: List<Pair<ReleaseNumber, LocalDate>> = emptyList(),
)

/** Works out the Wrap-Up of [span] as it stands on [today], with the days of [zone]. */
fun wrapUp(span: WrapSpan, today: LocalDate, zone: ZoneId, facts: WrapFacts): WrapUp {
    val end = minOf(span.day, today.plusDays(1))
    val songs =
        facts.songs
            .filter { it.new }
            .map { it to Instant.ofEpochSecond(it.addedAt).atZone(zone) }
            .filter { (_, at) -> at.toLocalDate() >= span.from && at.toLocalDate() < end }
    val added = songs.map { it.first }
    val since =
        listOfNotNull(songs.minOfOrNull { it.second.toLocalDate() }, facts.firstWork).minOrNull()
            ?: today
    return WrapUp(
        span = span,
        since = since,
        newSongs = newSongs(songs.map { YearMonth.from(it.second) }, since, end.minusDays(1)),
        hours = hours(songs.map { it.second.hour }),
        acts = acts(added),
        sound = sound(added, facts.songs, zone),
        pulse = pulse(added),
        decades = decades(added, today.year),
        studio = studio(facts),
        tour =
            facts.releases
                .filter { it.second >= since && it.second < end }
                .map { it.first }
                .sorted(),
        taste = taste(added),
    )
}

private fun newSongs(months: List<YearMonth>, since: LocalDate, last: LocalDate): NewSongs? {
    if (months.isEmpty()) return null
    val counts = months.groupingBy { it }.eachCount()
    // One month with songs has nothing to be compared with, however many empty ones lie around it.
    val only = counts.keys.singleOrNull()
    val all =
        generateSequence(only ?: YearMonth.from(since)) { it.plusMonths(1) }
            .takeWhile { it <= (only ?: YearMonth.from(last)) }
            .map { MonthCount(it, counts[it] ?: 0) }
            .toList()
    val best = all.maxByOrNull { it.songs }.takeIf { all.size > 1 }
    return NewSongs(months.size, all, best)
}

private fun hours(hours: List<Int>): Hours? {
    if (hours.size < ENOUGH || hours.distinct().size < HABIT_HOURS) return null
    val perHour = List(HOURS_A_DAY) { hour -> hours.count { it == hour } }
    val strong = { from: Int ->
        (0 until STRONG_HOURS).sumOf { perHour[(from + it) % HOURS_A_DAY] }
    }
    // Of windows with the same songs the middle one, so that the hours lie in its middle.
    val most = (0 until HOURS_A_DAY).maxOf(strong)
    val from = middleOf((0 until HOURS_A_DAY).filter { strong(it) == most })
    val percent = percent(most, hours.size)
    val middle = (from + STRONG_HOURS / 2) % HOURS_A_DAY
    val part =
        when {
            percent < STRONG_PERCENT -> DayPart.ANY
            middle in 5..9 -> DayPart.MORNING
            middle in 10..15 -> DayPart.DAY
            middle in 16..20 -> DayPart.EVENING
            else -> DayPart.NIGHT
        }
    val best = perHour.indexOf(perHour.max())
    return Hours(perHour, from, percent, part, best, quiet(perHour))
}

/** The middle of the first stretch of [starts] that follow each other around the clock. */
private fun middleOf(starts: List<Int>): Int {
    val set = starts.toSet()
    val first = starts.firstOrNull { (it - 1).mod(HOURS_A_DAY) !in set } ?: return starts.first()
    val length = (0 until HOURS_A_DAY).takeWhile { (first + it) % HOURS_A_DAY in set }.size
    return (first + (length - 1) / 2) % HOURS_A_DAY
}

private fun quiet(perHour: List<Int>): Pair<Int, Int>? =
    (0 until HOURS_A_DAY)
        .map { from ->
            from to (0 until HOURS_A_DAY).takeWhile { perHour[(from + it) % HOURS_A_DAY] == 0 }.size
        }
        .maxBy { it.second }
        .takeIf { it.second in 2..LONGEST_SILENCE }

/** [names] counted without regard to capitals, the commonest first, each as it is written most. */
private fun counted(names: List<String>): List<Counted> =
    names
        .groupBy { it.trim().lowercase(Locale.ROOT) }
        .filterKeys { it.isNotEmpty() }
        .values
        .map { same ->
            val written = same.groupingBy { it.trim() }.eachCount().maxBy { it.value }.key
            Counted(written, same.size)
        }
        .sortedWith(compareByDescending<Counted> { it.songs }.thenBy { it.name })

private fun acts(songs: List<WrapSong>): Acts? {
    val acts = counted(songs.mapNotNull { it.artist }).take(SHOWN)
    if (acts.size < 2 || acts.first().songs < 2) return null
    return Acts(acts, percent(acts.sumOf { it.songs }, songs.size))
}

private fun WrapSong.firstGenre(): String? = genre?.let { valuesOf(it).firstOrNull() }

private fun sound(songs: List<WrapSong>, all: List<WrapSong>, zone: ZoneId): Sound? {
    val genres = songs.mapNotNull { it.firstGenre() }
    if (genres.size < ENOUGH) return null
    val moods = counted(songs.flatMap { it.mood?.let(::valuesOf).orEmpty() }).map { it.name }
    return Sound(
        counted(genres).take(SHOWN).map { it.copy(songs = percent(it.songs, genres.size)) },
        moods.take(2),
        newGenre(songs, all, zone),
    )
}

/** The genre with most songs that began a month after the span's first song (SPEC-wrap-up 8). */
private fun newGenre(songs: List<WrapSong>, all: List<WrapSong>, zone: ZoneId): NewGenre? {
    val begun = songs.minOf { it.addedAt } + SETTLED_SECONDS
    val first =
        all.groupBy { it.firstGenre()?.lowercase(Locale.ROOT) }
            .mapValues { (_, same) ->
                // One that was there at the setup was always there.
                if (same.any { !it.new }) Long.MIN_VALUE else same.minOf { it.addedAt }
            }
    return counted(songs.mapNotNull { it.firstGenre() })
        .firstOrNull {
            it.songs >= NEW_GENRE_SONGS && first.getValue(it.name.lowercase(Locale.ROOT)) >= begun
        }
        ?.let {
            val since = Instant.ofEpochSecond(first.getValue(it.name.lowercase(Locale.ROOT)))
            NewGenre(it.name, YearMonth.from(since.atZone(zone)), it.songs)
        }
}

private fun pulse(songs: List<WrapSong>): Pulse? {
    val timed = songs.mapNotNull { song ->
        song.bpm?.takeIf { it in BPM_HEARD }?.let { song.title to it }
    }
    if (timed.size < ENOUGH) return null
    val sorted = timed.map { it.second }.sorted()
    val spread = IntArray(SPREAD_STEPS)
    for (bpm in sorted) {
        val step = (bpm - SPREAD_FIRST + SPREAD_WIDTH / 2).floorDiv(SPREAD_WIDTH)
        spread[step.coerceIn(0, SPREAD_STEPS - 1)]++
    }
    return Pulse(
        median(sorted),
        spread.toList(),
        fastest = timed.maxBy { it.second },
        calmest = timed.minBy { it.second },
    )
}

/** The middle one of [sorted]; of an even number the mean of the middle two. */
internal fun median(sorted: List<Int>): Int {
    val middle = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[middle]
    else ((sorted[middle - 1] + sorted[middle]) / 2.0).roundToInt()
}

private fun decades(songs: List<WrapSong>, thisYear: Int): Decades? {
    val dated = songs.mapNotNull { song ->
        song.year?.takeIf { it in FIRST_YEAR..thisYear + 1 }?.let { song.title to it }
    }
    val decades = dated.groupingBy { it.second / 10 * 10 }.eachCount().toSortedMap().toList()
    if (dated.size < ENOUGH || decades.size < 2) return null
    val now = decades.firstOrNull { it.first == thisYear / 10 * 10 }
    return Decades(
        decades.takeLast(DECADES_SHOWN),
        minOf(decades.size, DECADES_SHOWN),
        dated.minBy { it.second },
        now?.let { percent(it.second, dated.size) },
    )
}

private fun studio(facts: WrapFacts): StudioWork? {
    val kinds = WrapKind.entries.mapNotNull { kind -> facts.work[kind]?.let { kind to it } }
    if (kinds.isEmpty()) return null
    val shares = facts.shares.sortedBy { it.day }.map { percent(it.done, it.total) }
    return StudioWork(kinds, if (shares.size < 2) null else shares.first() to shares.last())
}

private fun taste(songs: List<WrapSong>): Taste {
    val tastes =
        songs
            .flatMap { it.mood?.let(::valuesOf).orEmpty() }
            .mapNotNull { mood ->
                Taste.entries.firstOrNull { taste ->
                    taste.moods.any { it.equals(mood, ignoreCase = true) }
                }
            }
            .groupingBy { it }
            .eachCount()
    return Taste.entries.filter { it in tastes }.maxByOrNull { tastes.getValue(it) } ?: Taste.OPEN
}

private fun percent(part: Int, whole: Int): Int =
    if (whole == 0) 0 else (part * 100.0 / whole).roundToInt()

internal const val HOURS_A_DAY = 24
internal const val STRONG_HOURS = 6
private const val HABIT_HOURS = 3
private const val LONGEST_SILENCE = 12
private const val STRONG_PERCENT = 40

/** How many songs a page needs that speaks of what is usual. */
private const val ENOUGH = 5
private const val WORTH_A_LOOK = 5
private const val SHOWN = 5
private const val DECADES_SHOWN = 7
private const val FIRST_YEAR = 1900
private const val NEW_GENRE_SONGS = 3
private const val SETTLED_SECONDS = 30L * 24 * 60 * 60

/** The first step of the spread of the tempo is around this many BPM, the last around 190. */
internal const val SPREAD_FIRST = 60
internal const val SPREAD_WIDTH = 10
private const val SPREAD_STEPS = 14
private const val MINUTE_MS = 60_000
private val BPM_HEARD = 20..400
