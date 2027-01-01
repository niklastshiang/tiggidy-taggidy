package ng.tshia.tiggidytaggidy.shell.wrapup

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.hypot
import ng.tshia.tiggidytaggidy.library.WrapKind
import ng.tshia.tiggidytaggidy.library.WrapShare
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber
import ng.tshia.tiggidytaggidy.shell.wrapup.WrapFixtures.song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the pages say (SPEC-wrap-up 2, 7 to 9). */
class WrapUpTest {
    private val span = WrapFixtures.finished

    private fun of(
        songs: List<WrapSong>,
        today: String = "2027-06-21",
        zone: ZoneId = ZoneOffset.UTC,
        facts: WrapFacts = WrapFacts(songs),
    ) = LocalDate.parse(today).let { wrapUp(wrapSpanOn(it), it, zone, facts) }

    @Test
    fun onlySongsThatCameInTheSpanAndWereNotThereBeforeAreCounted() {
        val songs =
            listOf(
                song("2026-06-20T23:59:59"),
                song("2026-06-21T00:00:00"),
                song("2027-06-20T23:59:59"),
                song("2027-06-21T00:00:00"),
                song("2027-01-01T10:00:00", new = false),
            )
        assertEquals(2, of(songs).songs)
        assertEquals(LocalDate.parse("2026-06-21"), of(songs).since)
        // An hour further east the first two are of the 21st, and so are the last two; an
        // hour further west the first two are of the 20th.
        val east = of(songs, zone = ZoneOffset.ofHours(1))
        assertEquals(2, east.songs)
        assertEquals(LocalDate.parse("2026-06-21"), east.since)
        val west = of(songs, zone = ZoneOffset.ofHours(-1))
        assertEquals(2, west.songs)
        assertEquals(LocalDate.parse("2027-06-20"), west.since)
    }

    @Test
    fun theInterimResultGoesUpToToday() {
        val songs = listOf(song("2027-01-10T10:00:00"), song("2027-02-10T10:00:00"))
        val now = of(songs, today = "2027-02-10")
        assertFalse(now.span.finished)
        assertEquals(2, now.songs)
        assertEquals(listOf(1, 2), now.newSongs!!.months.map { it.month.monthValue })
        assertEquals(1, of(songs, today = "2027-02-09").songs)
    }

    @Test
    fun theMonthsHaveNoGapAndTheStrongestIsNamedFromTwoMonthsOn() {
        val songs = listOf("2026-12-05", "2027-02-01", "2027-02-02").map { song("${it}T10:00:00") }
        val new = of(songs, today = "2027-03-15").newSongs!!
        assertEquals(listOf(1, 0, 2, 0), new.months.map { it.songs })
        assertEquals(MonthCount(YearMonth.of(2027, 2), 2), new.best)
        assertNull(of(songs.take(1), today = "2026-12-20").newSongs!!.best)
    }

    @Test
    fun theSongsOfOneMonthStayOneMonthWhenTheNextOneBegins() {
        val songs = List(3) { song("2026-12-2${it}T10:00:00") }
        val new = of(songs, today = "2027-01-01").newSongs!!
        assertEquals(listOf(MonthCount(YearMonth.of(2026, 12), 3)), new.months)
        assertNull(new.best)
    }

    @Test
    fun aNightOwlIsToldApartFromAnEarlyBirdAndFromSomeoneWithoutAnHour() {
        fun hours(vararg hours: Int) =
            of(hours.map { song("2027-01-10T%02d:00:00".format(it)) }).hours!!
        val night = hours(21, 22, 22, 23, 0, 1, 12)
        assertEquals(DayPart.NIGHT, night.part)
        assertEquals(86, night.percent)
        assertEquals(22, night.best)
        assertTrue(night.strong(1) && night.strong(21) && !night.strong(12))
        // From 2 to 11: ten hours; from 13 to 20 there are only eight.
        assertEquals(2 to 10, night.quiet)
        assertEquals(DayPart.MORNING, hours(6, 7, 7, 8, 9).part)
        assertEquals(DayPart.DAY, hours(12, 13, 13, 14, 11).part)
        assertEquals(DayPart.EVENING, hours(18, 17, 19, 18, 18).part)
        val any = hours(*IntArray(24) { it })
        assertEquals(DayPart.ANY, any.part)
        assertNull(any.quiet)
        assertNull(of(List(4) { song("2027-01-10T10:00:00") }).hours)
    }

    @Test
    fun theHoursAreThoseOfThePhonesZone() {
        val songs = listOf(20, 21, 22, 22, 22).map { song("2027-01-10T$it:30:00") }
        assertEquals(23, of(songs, zone = ZoneId.of("Europe/Berlin")).hours!!.best)
    }

    @Test
    fun theHeadlinersAreCountedWithoutRegardToCapitals() {
        val names = listOf("Nordlauf", "NORDLAUF", "Nordlauf", "Mara Feld", null, " ")
        val acts = of(names.map { song("2027-01-10T10:00:00", artist = it) }).acts!!
        assertEquals(listOf(Counted("Nordlauf", 3), Counted("Mara Feld", 1)), acts.acts)
        assertEquals(67, acts.percent)
        assertNull(of(listOf("A", "B").map { song("2027-01-10T10:00:00", artist = it) }).acts)
        assertNull(of(List(9) { song("2027-01-10T10:00:00", artist = "A") }).acts)
    }

    @Test
    fun theTempoIsTheMedianAndNotTheMean() {
        fun pulse(vararg bpm: Int?) =
            of(bpm.mapIndexed { i, it -> song("2027-01-10T10:00:00", "S$i", bpm = it) }).pulse
        val odd = pulse(60, 62, 100, 190, 380, null, 0)!!
        assertEquals(100, odd.median)
        assertEquals("S4" to 380, odd.fastest)
        assertEquals("S0" to 60, odd.calmest)
        // 60 and 62 are around 60, 380 is in the last step.
        assertEquals(2, odd.spread.first())
        assertEquals(2, odd.spread.last())
        assertEquals(1, odd.spread[4])
        assertEquals(5, odd.spread.sum())
        assertEquals(101, pulse(60, 62, 100, 101, 190, 300)!!.median)
        assertNull(pulse(60, 62, 100, 101))
    }

    @Test
    fun decadesWithoutRoomOnThePageAreCountedToo() {
        val years = List(8) { 1955 + 10 * it }
        val decades = of(years.map { song("2027-01-10T10:00:00", "S$it", year = it) }).decades!!
        assertEquals(8, decades.count)
        assertEquals((1960..2020 step 10).map { it to 1 }, decades.decades)
        assertEquals("S1955" to 1955, decades.oldest)
    }

    @Test
    fun theDecadesLeaveOutYearsThatCannotBe() {
        val years = listOf(1973, 1979, 1998, 2024, 2025, 2026, 0, 3000, null)
        val decades = of(years.map { song("2027-01-10T10:00:00", "S$it", year = it) }).decades!!
        assertEquals(listOf(1970 to 2, 1990 to 1, 2020 to 3), decades.decades)
        assertEquals("S1973" to 1973, decades.oldest)
        assertEquals(50, decades.percentNow)
        assertNull(of(List(9) { song("2027-01-10T10:00:00") }).decades)
    }

    @Test
    fun aGenreIsNewOnlyWhenNothingOfItWasThereInTheFirstMonth() {
        val old = List(5) { song("2026-12-01T10:00:00", genre = "Soul; Funk") }
        val late = List(3) { song("2027-03-0${it + 1}T10:00:00", genre = "Synthwave", mood = null) }
        val sound = of(old + late).sound!!
        assertEquals(listOf(Counted("Soul", 63), Counted("Synthwave", 38)), sound.genres)
        assertEquals(listOf("Dream"), sound.moods)
        assertEquals(NewGenre("Synthwave", YearMonth.of(2027, 3), 3), sound.new)
        val known = song("2020-01-01T10:00:00", genre = "synthwave", new = false)
        assertNull(of(old + late + known).sound!!.new)
        assertNull(of(old + late.take(2)).sound!!.new)
        assertNull(of(late.take(2)).sound)
    }

    @Test
    fun theStudioSaysThenAndNowOnlyWithTwoDays() {
        val day = LocalDate.parse("2027-01-01")
        val one =
            WrapFacts(emptyList(), mapOf(WrapKind.BPM to 7), day, listOf(WrapShare(day, 1, 2)))
        val studio = of(emptyList(), facts = one).studio!!
        assertEquals(7, studio.total)
        assertNull(studio.complete)
        val two = one.copy(shares = one.shares + WrapShare(day.plusDays(1), 9, 10))
        assertEquals(50 to 90, of(emptyList(), facts = two).studio!!.complete)
        assertNull(of(emptyList()).studio)
    }

    @Test
    fun theTourHasTheReleasesSinceTheAppKnowsSomething() {
        val facts =
            WrapFacts(
                emptyList(),
                mapOf(WrapKind.BPM to 7),
                LocalDate.parse("2026-12-25"),
                releases = WrapFixtures.facts.releases,
            )
        val tour = of(emptyList(), facts = facts).tour
        assertEquals(ReleaseNumber(8, 0), tour.first())
        assertEquals(8, tour.size)
        assertEquals(
            1,
            of(emptyList(), today = "2026-12-28", facts = facts).tour.count {
                it.major == 9
            },
        )
        assertEquals(0, of(emptyList(), today = "2026-12-27", facts = facts).tour.size)
    }

    @Test
    fun aPageWithoutEnoughToSayIsLeftOutAndTheFirstAndTheLastStay() {
        val nothing = of(emptyList())
        assertEquals(listOf(WrapPage.OPENING, WrapPage.FINALE), nothing.pages)
        assertFalse(nothing.worthALook)
        assertEquals(Taste.OPEN, nothing.taste)
        assertEquals(DayPart.ANY, nothing.dayPart)
        val few = of(List(4) { song("2027-01-10T10:00:00") })
        assertEquals(listOf(WrapPage.OPENING, WrapPage.NEW_SONGS, WrapPage.FINALE), few.pages)
        assertFalse(few.worthALook)
        assertTrue(of(List(5) { song("2027-01-10T10:00:00") }).worthALook)
        assertEquals(WrapPage.entries, WrapFixtures.full.pages)
    }

    @Test
    fun theTypeFollowsTheCommonestMoods() {
        fun taste(vararg moods: String?) =
            of(moods.map { song("2027-01-10T10:00:00", mood = it) }).taste
        assertEquals(Taste.DREAMY, taste("Dream; Calm", "Energetic", null))
        assertEquals(Taste.LIVELY, taste("energetic", "Party", "Sad"))
        assertEquals(Taste.OPEN, taste("Schön", null))
    }

    @Test
    fun theFiveCommonestActsAndGenresAndTheTwoCommonestMoodsAreNamed() {
        fun many(prefix: String) = (1..6).flatMap { n -> List(8 - n) { "$prefix$n" } }
        val names = many("A").zip(many("G"))
        val songs = names.mapIndexed { i, (artist, genre) ->
            val mood = if (i < 9) "Calm" else if (i < 17) "Party" else "Sad; Epic"
            song("2027-01-10T10:00:00", artist = artist, genre = "$genre; Other", mood = mood)
        }
        val up = of(songs)
        assertEquals(listOf("A1", "A2", "A3", "A4", "A5"), up.acts!!.acts.map { it.name })
        assertEquals(listOf("G1", "G2", "G3", "G4", "G5"), up.sound!!.genres.map { it.name })
        assertEquals(listOf("Epic", "Sad"), up.sound.moods)
    }

    @Test
    fun fourSongsWithAGenreOrAYearAndASingleDecadeAreTooFew() {
        fun genres(n: Int) =
            List(9) { song("2027-01-10T10:00:00", genre = if (it < n) "Soul" else null) }
        assertNull(of(genres(4)).sound)
        assertEquals(1, of(genres(5)).sound!!.genres.size)
        fun years(vararg years: Int?) =
            of(years.map { song("2027-01-10T10:00:00", year = it) }).decades
        assertNull(years(1998, 2024, 2024, 2024, null))
        assertEquals(2, years(1998, 2024, 2024, 2024, 2024)!!.decades.size)
        assertNull(years(2020, 2024, 2024, 2024, 2029))
    }

    @Test
    fun aGenreIsNewFromTheThirtiethDayAfterTheFirstSongOn() {
        val old = List(5) { song("2026-12-01T10:00:00", genre = "Soul") }
        fun late(first: String) =
            of(
                    old +
                        listOf(first, "2027-03-01T10:00:00", "2027-03-02T10:00:00").map {
                            song(it, genre = "Synthwave")
                        },
                )
                .sound!!
                .new
        assertNull(late("2026-12-31T09:59:59"))
        assertEquals("Synthwave", late("2026-12-31T10:00:00")!!.name)
    }

    @Test
    fun theHoursMakeATypeFromFortyPercentOn() {
        fun hours(vararg hours: Int) =
            of(hours.map { song("2027-01-10T%02d:00:00".format(it)) }).hours!!
        val enough = hours(0, 0, 0, 0, 8, 10, 12, 14, 16, 18)
        assertEquals(40, enough.percent)
        assertEquals(DayPart.NIGHT, enough.part)
        val fewer = hours(0, 0, 0, 0, 7, 8, 10, 12, 14, 16, 18)
        assertEquals(36, fewer.percent)
        assertEquals(DayPart.ANY, fewer.part)
    }

    @Test
    fun silenceIsNamedFromTwoHoursOn() {
        fun without(vararg quiet: Int) =
            of((0..23).filter { it !in quiet }.map { song("2027-01-10T%02d:00:00".format(it)) })
                .hours!!
                .quiet
        assertNull(without(4))
        assertEquals(4 to 2, without(4, 5))
        assertEquals(23 to 2, without(23, 0, 12))
    }

    @Test
    fun songsOfOneDownloadMakeNoHoursAndALongSilenceIsNotNamed() {
        fun hours(vararg hours: Int) =
            of(hours.map { song("2027-01-10T%02d:00:00".format(it)) }).hours
        assertNull(hours(14, 14, 14, 14, 14))
        assertNull(hours(14, 14, 14, 15, 15))
        assertEquals(DayPart.DAY, hours(13, 14, 14, 15, 15)!!.part)
        assertNull(hours(13, 14, 14, 15, 15)!!.quiet)
        assertEquals(12 to 12, hours(*IntArray(12) { it })!!.quiet)
        assertNull(hours(*IntArray(11) { it })!!.quiet)
    }

    @Test
    fun upToTwelveImprovementsAreAPieceOfTheRingEach() {
        fun ring(vararg work: Pair<WrapKind, Int>) =
            of(emptyList(), facts = WrapFacts(emptyList(), mapOf(*work))).studio!!.ring()
        val three = ring(WrapKind.TAGS to 3)
        assertEquals(List(3) { WrapKind.TAGS }, three.map { it.kind })
        assertEquals(listOf(0f, 120f, 240f), three.map { it.from })
        assertEquals(listOf(120f, 120f, 120f), three.map { it.sweep })
        val mixed = ring(WrapKind.COVER to 11, WrapKind.BPM to 1)
        assertEquals(List(11) { WrapKind.COVER } + WrapKind.BPM, mixed.map { it.kind })
        val many = ring(WrapKind.COVER to 12, WrapKind.BPM to 4)
        assertEquals(listOf(WrapKind.COVER, WrapKind.BPM), many.map { it.kind })
        assertEquals(listOf(270f, 90f), many.map { it.sweep })
    }

    @Test
    fun everyRecordHasItsPlaceInTheFieldAndNoneCoversAnother() {
        for (n in listOf(1, 2, 3, 5, 12, 40)) {
            for ((wide, high) in listOf(412f to 500f, 412f to 90f)) {
                val places = recordPlaces(n, wide, high)
                assertEquals("$n", n, places.size)
                for ((i, one) in places.withIndex()) {
                    val r = one.side / 2
                    assertTrue("$n: $i", one.side > 8f)
                    assertTrue("$n: $i, across", one.x - r >= -0.1f && one.x + r <= wide + 0.1f)
                    assertTrue("$n: $i, down", one.y - r >= -0.1f && one.y + r <= high + 0.1f)
                    for (other in places.drop(i + 1)) {
                        val apart = hypot(one.x - other.x, one.y - other.y)
                        assertTrue("$n: $i", apart >= one.side - 0.1f)
                    }
                }
            }
        }
        // More songs than records: the number above says how many.
        assertEquals(40, recordPlaces(300, 412f, 500f).size)
    }

    @Test
    fun everyGroupOfMoodsHasItsType() {
        fun taste(mood: String) = of(listOf(song("2027-01-10T10:00:00", mood = mood))).taste
        assertEquals(Taste.DREAMY, taste("Meditative"))
        assertEquals(Taste.LIVELY, taste("Groovy"))
        assertEquals(Taste.SUNNY, taste("Happy"))
        assertEquals(Taste.TENDER, taste("Romantic"))
        assertEquals(Taste.DARK, taste("Melancholic"))
    }

    @Test
    fun fiveImprovementsAreWorthALookWithoutANewSong() {
        fun worth(n: Int) =
            of(emptyList(), facts = WrapFacts(emptyList(), mapOf(WrapKind.COVER to n))).worthALook
        assertFalse(worth(4))
        assertTrue(worth(5))
    }

    @Test
    fun theBarsBounceOncePerBeatOfTheMedian() {
        val songs = listOf(60, 60, 120, 380, 380).map { song("2027-01-10T10:00:00", bpm = it) }
        assertEquals(500, of(songs).pulse!!.beatMs)
    }
}
