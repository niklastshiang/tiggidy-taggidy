package ng.tshia.tiggidytaggidy.shell.wrapup

import androidx.annotation.StringRes
import ng.tshia.tiggidytaggidy.R

/** What the Wrap-Up knows about genres, tempos and decades (SPEC-did-you-know). */
internal enum class WrapFact(@StringRes val text: Int) {
    GENRE_HOUSE(R.string.wrap_fact_genre_house),
    GENRE_TECHNO(R.string.wrap_fact_genre_techno),
    GENRE_BREAKS(R.string.wrap_fact_genre_breaks),
    GENRE_DUBSTEP(R.string.wrap_fact_genre_dubstep),
    GENRE_DISCO(R.string.wrap_fact_genre_disco),
    GENRE_GABBER(R.string.wrap_fact_genre_gabber),
    GENRE_METAL(R.string.wrap_fact_genre_metal),
    GENRE_SHOEGAZE(R.string.wrap_fact_genre_shoegaze),
    GENRE_HIP_HOP(R.string.wrap_fact_genre_hip_hop),
    GENRE_REGGAE(R.string.wrap_fact_genre_reggae),
    GENRE_JAZZ(R.string.wrap_fact_genre_jazz),
    GENRE_ACID_HOUSE(R.string.wrap_fact_genre_acid_house),
    GENRE_BLUES(R.string.wrap_fact_genre_blues),
    GENRE_BRITPOP(R.string.wrap_fact_genre_britpop),
    GENRE_HARDSTYLE(R.string.wrap_fact_genre_hardstyle),
    GENRE_AMBIENT(R.string.wrap_fact_genre_ambient),
    GENRE_TRIP_HOP(R.string.wrap_fact_genre_trip_hop),
    GENRE_TANGO(R.string.wrap_fact_genre_tango),
    GENRE_FADO(R.string.wrap_fact_genre_fado),
    GENRE_BOSSA_NOVA(R.string.wrap_fact_genre_bossa_nova),
    GENRE_DUB(R.string.wrap_fact_genre_dub),
    GENRE_PUNK(R.string.wrap_fact_genre_punk),
    GENRE_GRUNGE(R.string.wrap_fact_genre_grunge),
    GENRE_ROCK(R.string.wrap_fact_genre_rock),
    GENRE_REGGAETON(R.string.wrap_fact_genre_reggaeton),
    GENRE_FUNK(R.string.wrap_fact_genre_funk),
    GENRE_TRANCE(R.string.wrap_fact_genre_trance),
    GENRE_POP(R.string.wrap_fact_genre_pop),
    GENRE_RNB(R.string.wrap_fact_genre_rnb),
    GENRE_COUNTRY(R.string.wrap_fact_genre_country),
    GENRE_CLASSICAL(R.string.wrap_fact_genre_classical),
    GENRE_ELECTRONIC(R.string.wrap_fact_genre_electronic),
    GENRE_SOUL(R.string.wrap_fact_genre_soul),
    TEMPO_REST(R.string.wrap_fact_tempo_rest),
    TEMPO_PRESS(R.string.wrap_fact_tempo_press),
    TEMPO_WALK(R.string.wrap_fact_tempo_walk),
    TEMPO_RUN(R.string.wrap_fact_tempo_run),
    TEMPO_METRONOME(R.string.wrap_fact_tempo_metronome),
    DECADE_1950(R.string.wrap_fact_decade_1950),
    DECADE_1960(R.string.wrap_fact_decade_1960),
    DECADE_1970(R.string.wrap_fact_decade_1970),
    DECADE_1980(R.string.wrap_fact_decade_1980),
    DECADE_1990(R.string.wrap_fact_decade_1990),
    DECADE_2000(R.string.wrap_fact_decade_2000),
    DECADE_2010(R.string.wrap_fact_decade_2010),
    DECADE_2020(R.string.wrap_fact_decade_2020),
}

/** What the page of [page] tells beside its numbers, if there is something. */
internal fun WrapUp.factOn(page: WrapPage): WrapFact? =
    when (page) {
        WrapPage.SOUND -> sound?.let { sound -> genreFact(sound.genres.map { it.name }) }
        WrapPage.PULSE -> pulse?.let { tempoFact(it.median) }
        WrapPage.DECADES -> decades?.let { decadeFact(it.decades) }
        else -> null
    }

/** The fact of the first of [names] that has one, the strongest genre standing first. */
internal fun genreFact(names: List<String>): WrapFact? = names.firstNotNullOfOrNull(::genreFact)

/** "Deep House" has the fact of "House": the longest end of the name that is known counts. */
private fun genreFact(name: String): WrapFact? {
    val words = name.lowercase().split(' ', '-')
    val known = words.indices.map { words.drop(it).joinToString(" ") }.firstOrNull { it in Genres }
    return Genres[known]
}

internal fun tempoFact(bpm: Int): WrapFact =
    when (bpm) {
        in 60..99 -> WrapFact.TEMPO_REST
        in 100..119 -> WrapFact.TEMPO_PRESS
        in 120..129 -> WrapFact.TEMPO_WALK
        in 160..210 -> WrapFact.TEMPO_RUN
        else -> WrapFact.TEMPO_METRONOME
    }

/** The fact of the decade with most songs, the earlier one of two with as many. */
internal fun decadeFact(decades: List<Pair<Int, Int>>): WrapFact? =
    when (decades.sortedBy { it.first }.maxByOrNull { it.second }?.first) {
        1950 -> WrapFact.DECADE_1950
        1960 -> WrapFact.DECADE_1960
        1970 -> WrapFact.DECADE_1970
        1980 -> WrapFact.DECADE_1980
        1990 -> WrapFact.DECADE_1990
        2000 -> WrapFact.DECADE_2000
        2010 -> WrapFact.DECADE_2010
        2020 -> WrapFact.DECADE_2020
        else -> null
    }

/** Genres by their names in small letters, a space for a hyphen; null: the end misleads. */
private val Genres: Map<String, WrapFact?> =
    mapOf(
        "house" to WrapFact.GENRE_HOUSE,
        "techno" to WrapFact.GENRE_TECHNO,
        "drum and bass" to WrapFact.GENRE_BREAKS,
        "drum & bass" to WrapFact.GENRE_BREAKS,
        "drum n bass" to WrapFact.GENRE_BREAKS,
        "jungle" to WrapFact.GENRE_BREAKS,
        "dubstep" to WrapFact.GENRE_DUBSTEP,
        "disco" to WrapFact.GENRE_DISCO,
        "gabber" to WrapFact.GENRE_GABBER,
        "metal" to WrapFact.GENRE_METAL,
        "shoegaze" to WrapFact.GENRE_SHOEGAZE,
        "hip hop" to WrapFact.GENRE_HIP_HOP,
        "rap" to WrapFact.GENRE_HIP_HOP,
        "trap" to WrapFact.GENRE_HIP_HOP,
        "boom bap" to WrapFact.GENRE_HIP_HOP,
        "g funk" to WrapFact.GENRE_HIP_HOP,
        "reggae" to WrapFact.GENRE_REGGAE,
        "lovers rock" to WrapFact.GENRE_REGGAE,
        "jazz" to WrapFact.GENRE_JAZZ,
        "acid house" to WrapFact.GENRE_ACID_HOUSE,
        "blues" to WrapFact.GENRE_BLUES,
        "britpop" to WrapFact.GENRE_BRITPOP,
        "hardstyle" to WrapFact.GENRE_HARDSTYLE,
        "ambient" to WrapFact.GENRE_AMBIENT,
        "trip hop" to WrapFact.GENRE_TRIP_HOP,
        "tango" to WrapFact.GENRE_TANGO,
        "fado" to WrapFact.GENRE_FADO,
        "bossa nova" to WrapFact.GENRE_BOSSA_NOVA,
        "dub" to WrapFact.GENRE_DUB,
        "punk" to WrapFact.GENRE_PUNK,
        "grunge" to WrapFact.GENRE_GRUNGE,
        "rock" to WrapFact.GENRE_ROCK,
        "rock and roll" to WrapFact.GENRE_ROCK,
        "rock & roll" to WrapFact.GENRE_ROCK,
        "reggaeton" to WrapFact.GENRE_REGGAETON,
        "funk" to WrapFact.GENRE_FUNK,
        "trance" to WrapFact.GENRE_TRANCE,
        "psytrance" to WrapFact.GENRE_TRANCE,
        "pop" to WrapFact.GENRE_POP,
        "r&b" to WrapFact.GENRE_RNB,
        "rhythm & blues" to WrapFact.GENRE_RNB,
        "rhythm and blues" to WrapFact.GENRE_RNB,
        "country" to WrapFact.GENRE_COUNTRY,
        "classical" to WrapFact.GENRE_CLASSICAL,
        "indian classical" to null,
        "hindustani classical" to null,
        "electronic" to WrapFact.GENRE_ELECTRONIC,
        "soul" to WrapFact.GENRE_SOUL,
    )
