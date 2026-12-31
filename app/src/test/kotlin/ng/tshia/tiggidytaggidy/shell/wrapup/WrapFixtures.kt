package ng.tshia.tiggidytaggidy.shell.wrapup

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import ng.tshia.tiggidytaggidy.library.WrapKind
import ng.tshia.tiggidytaggidy.library.WrapShare
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber

/** A made-up half year of a collection, for the tests and the pictures of the Wrap-Up. */
object WrapFixtures {
    fun at(text: String): Long = LocalDateTime.parse(text).toEpochSecond(ZoneOffset.UTC)

    fun song(
        added: String,
        title: String = "Song",
        artist: String? = "Mara Feld",
        genre: String? = "Indietronica",
        mood: String? = "Dream",
        bpm: Int? = 120,
        year: Int? = 2024,
        new: Boolean = true,
    ) = WrapSong(title, artist, genre, mood, bpm, year, at(added), new)

    val finished = WrapSpan(LocalDate.of(2027, 6, 21), finished = true)

    private val months = listOf(12 to 28, 1 to 44, 2 to 34, 3 to 85, 4 to 53, 5 to 41, 6 to 27)
    private val hours = listOf(21, 22, 20, 23, 21, 0, 19, 18, 21, 22, 20, 13, 16, 9, 21, 2, 22, 23)
    private val acts =
        listOf("Mara Feld" to 24, "Kiosk Süd" to 17, "Nordlauf" to 15, "Lio Brandt" to 11)
            .flatMap { (name, songs) -> List(songs) { name } } +
            List(9) { "Die Hafenlichter" } +
            List(236) { "Gast ${it % 118}" }
    private val genres = listOf("Indietronica", "Dream Pop", "Indietronica", "Deep House", "Soul")
    private val years = listOf(2024, 2025, 2016, 1998, 2004, 2022, 1987, 2013, 2025, 1973)

    /** 312 songs from December to June, most of them in March and at night. */
    val songs: List<WrapSong> =
        months
            .flatMap { (month, songs) -> List(songs) { month to it } }
            .mapIndexed { i, (month, n) ->
                val year = if (month == 12) 2026 else 2027
                val day = 1 + n % (if (month == 6) 20 else 28)
                WrapSong(
                    title = if (i == 0) "Ostwind" else if (i == 1) "Juli" else "Song $i",
                    artist = acts[i],
                    genre = if (month in 4..6 && n % 6 == 0) "Synthwave" else genres[i % 5],
                    mood = listOf("Dream", "Calm", "Energetic")[i % 3],
                    bpm = if (i == 0) 176 else if (i == 1) 62 else 124 + (i % 9 - 4) * (i % 7),
                    year = years[i % 10],
                    addedAt =
                        LocalDateTime.of(year, month, day, hours[i % hours.size], 5)
                            .toEpochSecond(ZoneOffset.UTC),
                    new = true,
                )
            }

    val facts =
        WrapFacts(
            songs,
            mapOf(
                WrapKind.LYRICS to 298,
                WrapKind.COVER to 236,
                WrapKind.GENRE_MOOD to 281,
                WrapKind.TAGS to 214,
                WrapKind.BPM to 175,
                WrapKind.LOUDNESS to 160,
            ),
            firstWork = LocalDate.of(2026, 12, 3),
            shares =
                listOf(
                    WrapShare(LocalDate.of(2026, 12, 31), 71, 100),
                    WrapShare(LocalDate.of(2027, 6, 20), 293, 312),
                ),
            releases =
                listOf(
                    ReleaseNumber(7, 0) to LocalDate.of(2026, 12, 21),
                    ReleaseNumber(8, 0) to LocalDate.of(2026, 12, 28),
                    ReleaseNumber(9, 0) to LocalDate.of(2026, 12, 28),
                    ReleaseNumber(10, 0) to LocalDate.of(2026, 12, 29),
                    ReleaseNumber(11, 0) to LocalDate.of(2026, 12, 30),
                    ReleaseNumber(12, 0) to LocalDate.of(2026, 12, 30),
                    ReleaseNumber(12, 1) to LocalDate.of(2026, 12, 30),
                    ReleaseNumber(13, 0) to LocalDate.of(2026, 12, 30),
                    ReleaseNumber(14, 0) to LocalDate.of(2026, 12, 31),
                ),
        )

    val full: WrapUp = wrapUp(finished, LocalDate.of(2027, 6, 21), ZoneOffset.UTC, facts)

    /** What there is a day after an update: five songs, three improvements, one release. */
    val little: WrapUp =
        wrapUp(
            wrapSpanOn(LocalDate.of(2026, 12, 31)),
            LocalDate.of(2026, 12, 31),
            ZoneOffset.UTC,
            WrapFacts(
                listOf("Nordlauf", "Nordlauf", "Kiosk Süd", "Kiosk Süd", "Mara Feld").mapIndexed {
                    i,
                    artist ->
                    song(
                        "2026-12-31T${12 + i}:05:00",
                        "Song $i",
                        artist,
                        genre = listOf("Soul", "Deep House")[i % 2],
                        bpm = 90 + 10 * i,
                        year = 1998 + 9 * i,
                    )
                },
                mapOf(WrapKind.TAGS to 3),
                firstWork = LocalDate.of(2026, 12, 31),
                releases = listOf(ReleaseNumber(14, 0) to LocalDate.of(2026, 12, 31)),
            ),
        )
}
