package ng.tshia.tiggidytaggidy.shell.wrapup

import java.io.File
import java.net.URI
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** Which fact a page says, where it comes from and how it is told (SPEC-did-you-know). */
class WrapUpFactsTest {
    @Test
    fun aGenreHasItsFactWhateverItsCapitalsAndHyphens() {
        for (name in listOf("House", "house", "HOUSE")) {
            assertEquals(name, WrapFact.GENRE_HOUSE, genreFact(listOf(name)))
        }
        for (name in listOf("Trip Hop", "Trip-Hop", "trip hop")) {
            assertEquals(name, WrapFact.GENRE_TRIP_HOP, genreFact(listOf(name)))
        }
    }

    @Test
    fun aFineGenreHasTheFactOfTheOneAtTheEndOfItsName() {
        val family =
            mapOf(
                "Deep House" to WrapFact.GENRE_HOUSE,
                "Tech-House" to WrapFact.GENRE_HOUSE,
                "Pop Punk" to WrapFact.GENRE_PUNK,
                "Dance-Pop" to WrapFact.GENRE_POP,
                "Hardcore Hip Hop" to WrapFact.GENRE_HIP_HOP,
                "Technical Death Metal" to WrapFact.GENRE_METAL,
            )
        for ((name, fact) in family) assertEquals(name, fact, genreFact(listOf(name)))
    }

    @Test
    fun aFactOfItsOwnGoesBeforeThatOfTheFamily() {
        assertEquals(WrapFact.GENRE_ACID_HOUSE, genreFact(listOf("Acid House")))
    }

    @Test
    fun aNameWhoseEndMisleadsHasWhatIsTrueOfIt() {
        assertEquals(WrapFact.GENRE_REGGAE, genreFact(listOf("Lovers Rock")))
        assertEquals(WrapFact.GENRE_HIP_HOP, genreFact(listOf("G-Funk")))
        assertEquals(WrapFact.GENRE_RNB, genreFact(listOf("Rhythm & Blues")))
        assertNull(genreFact(listOf("Indian Classical")))
        assertNull(genreFact(listOf("Hindustani Classical")))
    }

    /** "Warehouse" ends in "house" and is no house. */
    @Test
    fun onlyWholeWordsCount() {
        assertNull(genreFact(listOf("Warehouse")))
        assertNull(genreFact(listOf("Deathrock")))
    }

    @Test
    fun theStrongestGenreThatHasAFactIsTaken() {
        assertEquals(
            WrapFact.GENRE_SOUL,
            genreFact(listOf("Indietronica", "Soul", "House")),
        )
    }

    @Test
    fun withoutAFactThereIsNone() {
        assertNull(genreFact(listOf("Indietronica", "Polka")))
        assertNull(genreFact(emptyList()))
    }

    @Test
    fun theTempoHasItsRanges() {
        val ranges =
            listOf(
                59 to WrapFact.TEMPO_METRONOME,
                60 to WrapFact.TEMPO_REST,
                99 to WrapFact.TEMPO_REST,
                100 to WrapFact.TEMPO_PRESS,
                119 to WrapFact.TEMPO_PRESS,
                120 to WrapFact.TEMPO_WALK,
                129 to WrapFact.TEMPO_WALK,
                130 to WrapFact.TEMPO_METRONOME,
                159 to WrapFact.TEMPO_METRONOME,
                160 to WrapFact.TEMPO_RUN,
                210 to WrapFact.TEMPO_RUN,
                211 to WrapFact.TEMPO_METRONOME,
            )
        assertEquals(ranges, ranges.map { (bpm, _) -> bpm to tempoFact(bpm) })
    }

    @Test
    fun theDecadeWithMostSongsIsTold() {
        assertEquals(WrapFact.DECADE_1980, decadeFact(listOf(1970 to 3, 1980 to 9, 2020 to 4)))
    }

    @Test
    fun ofTwoDecadesWithAsManySongsTheEarlierOneIsTold() {
        assertEquals(WrapFact.DECADE_1970, decadeFact(listOf(1970 to 9, 1980 to 9)))
        assertEquals(WrapFact.DECADE_1970, decadeFact(listOf(1980 to 9, 1970 to 9)))
    }

    @Test
    fun everyDecadeFromThe1950sToThe2020sHasAFactAndNoOther() {
        val told = (1900..2100 step 10).filter { decadeFact(listOf(it to 1)) != null }
        assertEquals((1950..2020 step 10).toList(), told)
    }

    @Test
    fun aPageSaysTheFactOfItsOwnNumbers() {
        val up = WrapFixtures.full
        val told = WrapPage.entries.associateWith { up.factOn(it) }.filterValues { it != null }
        assertEquals(
            mapOf(
                WrapPage.SOUND to WrapFact.GENRE_HOUSE,
                WrapPage.PULSE to WrapFact.TEMPO_WALK,
                WrapPage.DECADES to WrapFact.DECADE_2020,
            ),
            told,
        )
    }

    /** The rows of docs/wrap-up-facts.md: name, text, sources. */
    private fun rows(): Map<String, Pair<String, List<URI>>> =
        File("../docs/wrap-up-facts.md")
            .readLines()
            .filter { it.startsWith("| `") }
            .associate { line ->
                val (name, text, sources) = line.trim('|', ' ').split(" | ")
                name.trim('`') to
                    (text to
                        Regex("<(https?://[^>]+)>").findAll(sources).toList().map {
                            URI(it.groupValues[1])
                        })
            }

    @Test
    fun everyFactStandsInTheListWithItsSources() {
        val rows = rows()
        assertEquals(WrapFact.entries.map { it.name.lowercase() }, rows.keys.toList())
        for ((name, row) in rows) {
            val places = row.second.map { it.host }.toSet().size
            assertTrue("$name: $places", places >= if (name.startsWith("genre_")) 2 else 1)
        }
    }

    private fun texts(dir: String): Map<String, String> {
        val nodes =
            DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(File("src/main/res/$dir/strings.xml"))
                .getElementsByTagName("string")
        return (0 until nodes.length)
            .map { nodes.item(it) as Element }
            .filter { it.getAttribute("name").startsWith(PREFIX) }
            .associate {
                it.getAttribute("name").removePrefix(PREFIX) to it.textContent.replace("\\'", "'")
            } - "title"
    }

    @Test
    fun theAppSaysWhatTheListSays() {
        assertEquals(rows().mapValues { it.value.first }, texts("values"))
    }

    /** The numbers of a text, "6,400", "6.400" and "6 400" being the same. */
    private fun numbers(text: String): List<String> =
        Regex("\\d+")
            .findAll(text.replace(Regex("(?<=\\d)[.,\u00a0](?=\\d)"), ""))
            .map { it.value }
            .sorted()
            .toList()

    @Test
    fun everyLanguageHasTheNumbersOfTheEnglishText() {
        val english = texts("values").mapValues { numbers(it.value) }
        assertEquals(WrapFact.entries.size, english.size)
        for (dir in LANGUAGES) {
            assertEquals(dir, english, texts(dir).mapValues { numbers(it.value) })
        }
    }

    @Test
    fun everyLanguageHasTheNamesOfTheEnglishText() {
        val english = texts("values")
        val missing = mutableListOf<String>()
        for ((fact, names) in NAMES) {
            for (name in names) {
                for (dir in LANGUAGES + "values") {
                    val text = texts(dir).getValue(fact)
                    if (!text.contains(name, ignoreCase = true)) missing += "$dir/$fact: $name"
                }
            }
        }
        assertEquals(emptyList<String>(), missing)
        assertEquals("every fact is checked", english.keys, NAMES.keys)
    }

    @Test
    fun everyLanguageHasThePlacesOfTheEnglishText() {
        val missing = mutableListOf<String>()
        for ((place, words) in PLACES) {
            assertEquals(place, LANGUAGES.size, words.size)
            val facts = texts("values").filterValues { place in it }.keys
            assertTrue("$place is in a text", facts.isNotEmpty())
            for ((dir, word) in LANGUAGES.zip(words)) {
                val texts = texts(dir)
                missing += facts.filter { word !in texts.getValue(it) }.map { "$dir/$it: $word" }
            }
        }
        assertEquals(emptyList<String>(), missing)
    }

    /** There is no room for more on a page. */
    @Test
    fun aTextHasTwoSentencesAtMostAndIsShort() {
        for (dir in LANGUAGES + "values") {
            for ((fact, text) in texts(dir)) {
                assertTrue("$dir/$fact: ${text.length}", text.length <= LONGEST)
            }
        }
    }

    private companion object {
        const val PREFIX = "wrap_fact_"
        const val LONGEST = 165

        val LANGUAGES =
            listOf("de", "es", "fr", "it", "nl", "pl", "pt", "ro", "tr", "uk").map { "values-$it" }

        /** What is written the same in every language. */
        val NAMES: Map<String, List<String>> =
            """
            genre_house: Warehouse, Frankie Knuckles
            genre_techno: Juan Atkins, Derrick May, Kevin Saunderson
            genre_breaks: Amen, Brother; The Winstons
            genre_dubstep: Big Apple Records
            genre_disco: discothèque
            genre_gabber:
            genre_metal: Tony Iommi, Black Sabbath
            genre_shoegaze:
            genre_hip_hop: DJ Kool Herc
            genre_reggae: Do the Reggay, Toots and the Maytals
            genre_jazz: Livery Stable Blues, Jass
            genre_acid_house: TB-303
            genre_blues: Crazy Blues, Mamie Smith
            genre_britpop: Blur, Oasis
            genre_hardstyle: BPM
            genre_ambient: Brian Eno, Music for Airports
            genre_trip_hop: Mixmag
            genre_tango:
            genre_fado: fatum
            genre_bossa_nova:
            genre_dub: King Tubby
            genre_punk: Ramones
            genre_grunge: Nirvana, Bleach
            genre_rock:
            genre_reggaeton: Dem Bow, Shabba Ranks
            genre_funk: Funky Drummer, James Brown, Clyde Stubblefield
            genre_trance:
            genre_pop: Auto-Tune, Andy Hildebrand, Cher, Believe
            genre_rnb: R&B, rhythm and blues, Jerry Wexler, Billboard
            genre_country: Carter Family, Jimmie Rodgers
            genre_classical: Bartolomeo Cristofori, piano e forte
            genre_electronic:
            genre_soul: Berry Gordy, Motown
            tempo_rest:
            tempo_press:
            tempo_walk:
            tempo_run:
            tempo_metronome:
            decade_1950: Billboard Hot 100, Poor Little Fool, Ricky Nelson
            decade_1960: Philips
            decade_1970: Walkman
            decade_1980: 52nd Street, Billy Joel
            decade_1990: Fraunhofer
            decade_2000: Apple, iPod
            decade_2010: Gangnam Style, Psy, YouTube
            decade_2020:
            """
                .trimIndent()
                .lines()
                .associate { line ->
                    val (fact, names) = line.split(":")
                    // "Amen, Brother" has a comma of its own.
                    val between = if (";" in names) ";" else ","
                    fact to names.split(between).map { it.trim() }.filter { it.isNotEmpty() }
                }

        /**
         * What has a name of its own in a language: its unchanging part, as [LANGUAGES]; * for the
         * first nine.
         */
        val PLACES: Map<String, List<String>> =
            """
            Chicago: *, Чикаго
            Detroit: *, Детрой
            London: London, Londres, Londres, Londra, Londen, Londyn, Londres, Londr, Londra, Лондон
            Croydon: *, Кройдон
            Rotterdam: Rotterdam, Róterdam, Rotterdam, Rotterdam, Rotterdam, Rotterdam, Roterdão, Rotterdam, Rotterdam, Роттердам
            Bronx: Bronx, Bronx, Bronx, Bronx, Bronx, Bronks, Bronx, Bronx, Bronx, Бронкс
            New York: New York, Nueva York, New York, New York, New York, Nowym Jorku, Nova Iorque, New York, New York, Нью-Йорк
            Bristol: *, Бристо
            Buenos Aires: *, Буенос-Айрес
            Montevideo: Montevideo, Montevideo, Montevideo, Montevideo, Montevideo, Montevideo, Montevideu, Montevideo, Montevideo, Монтевідео
            UNESCO: *, ЮНЕСКО
            Lisbon: Lissabon, Lisboa, Lisbonne, Lisbona, Lissabon, Lizbona, Lisboa, Lisabona, Lizbon, Лісабон
            Rio de Janeiro: Rio de Janeiro, Río de Janeiro, Rio de Janeiro, Rio de Janeiro, Rio de Janeiro, Rio de Janeiro, Rio de Janeiro, Rio de Janeiro, Rio de Janeiro, Ріо-де-Жанейро
            Jamaica: Jamaika, Jamaica, Jamaïque, Giamaica, Jamaica, Jamaj, Jamaica, Jamaica, Jamaika, Яма
            Cleveland: *, Клівленд
            Frankfurt: Frankfurt, Fráncfort, Francfort, Francoforte, Frankfurt, Frankfurt, Frankfurt, Frankfurt, Frankfurt, Франкфурт
            Tennessee: *, Теннессі
            Florence: Florenz, Florencia, Florence, Firenze, Florence, Florencj, Florença, Florența, Floransa, Флоренці
            Berlin: Berlin, Berlín, Berlin, Berlino, Berlijn, Berlin, Berlim, Berlin, Berlin, Берлін
            Japan: Japan, Japón, Japon, Giappone, Japan, Japonii, Japão, Japonia, Japonya, Японії
            Germany: Deutschland, Alemania, Allemagne, Germania, Duitsland, Niemczech, Alemanha, Germania, Almanya, Німеччині
            Netherlands: Niederlande, Países Bajos, Pays-Bas, Paesi Bassi, Nederland, Holandii, Países Baixos, Țările de Jos, Hollanda, Нідерланд
            USA: USA, EE. UU., États-Unis, USA, VS, USA, EUA, SUA, ABD, США
            """
                .trimIndent()
                .lines()
                .associate { line ->
                    val (place, words) = line.split(": ")
                    place to words.replace("*", List(9) { place }.joinToString()).split(", ")
                }
    }
}
