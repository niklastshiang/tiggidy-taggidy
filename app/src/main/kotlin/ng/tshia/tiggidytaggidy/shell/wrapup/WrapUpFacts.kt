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

internal fun genreFact(names: List<String>): WrapFact? = null

internal fun tempoFact(bpm: Int): WrapFact? = null

internal fun decadeFact(decades: List<Pair<Int, Int>>): WrapFact? = null

internal fun WrapUp.factOn(page: WrapPage): WrapFact? = null
