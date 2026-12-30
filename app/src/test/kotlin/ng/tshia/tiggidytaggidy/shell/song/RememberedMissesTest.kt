package ng.tshia.tiggidytaggidy.shell.song

import java.time.LocalDate
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodRecalled
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoRecalled
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Every memory state the song view can read (SPEC-standings 23): each miss offers "Start over",
 * each other state does not.
 */
class RememberedMissesTest {
    private fun misses(
        line: LyricsLine? = null,
        takenBack: Boolean = false,
        identity: Recalled = Recalled.New,
        cover: CoverRecalled = CoverRecalled.New,
        tempo: TempoRecalled = TempoRecalled(),
        genreMood: GenreMoodRecalled = GenreMoodRecalled(),
    ) = RememberedMisses.of(line, takenBack, identity, cover, tempo, genreMood)

    @Test
    fun nothingRememberedOffersNothing() {
        assertEquals(false, misses())
    }

    @Test
    fun theLyricLinesThatAreMissesOfferItAndTheOthersDoNot() {
        val offered =
            listOf(
                LyricsLine.NothingFound(null),
                LyricsLine.NothingFound(LocalDate.of(2026, 12, 29)),
                LyricsLine.Failed,
                LyricsLine.TakenBack,
                // The owner's own text that could not be timed (SPEC-own-lyrics 11).
                LyricsLine.OwnMisfit,
                LyricsLine.OwnCannot,
            )
        val notOffered =
            listOf(
                null,
                LyricsLine.WaitingForAlignment,
                LyricsLine.Queued,
                LyricsLine.OwnWaiting,
            )
        offered.forEach { assertEquals(it.toString(), true, misses(line = it)) }
        notOffered.forEach { assertEquals(it.toString(), false, misses(line = it)) }
    }

    @Test
    fun aWriteTheOwnerTookBackOffersItWithoutAnyLine() {
        assertEquals(true, misses(takenBack = true))
    }

    @Test
    fun identifyMissesOfferItFoundAndNewDoNot() {
        assertEquals(true, misses(identity = Recalled.NotFound(1u, 20_000)))
        assertEquals(true, misses(identity = Recalled.Unsure("why")))
        assertEquals(false, misses(identity = Recalled.New))
        assertEquals(false, misses(identity = found()))
    }

    private fun found(): Recalled.Found =
        Recalled.Found(
            Identity("r", "Song", "Band", null, Via.FINGERPRINT, emptyList()),
        )

    @Test
    fun aCoverNoneWasFoundForOffersItEveryOtherCoverStateDoesNot() {
        assertEquals(true, misses(cover = CoverRecalled.NoneFound(1u, 20_000)))
        assertEquals(false, misses(cover = CoverRecalled.New))
        assertEquals(false, misses(cover = CoverRecalled.Done(null)))
        assertEquals(false, misses(cover = CoverRecalled.Done("old")))
        assertEquals(false, misses(cover = CoverRecalled.StandIn("r")))
        assertEquals(false, misses(cover = CoverRecalled.FromAnotherRelease("r")))
        assertEquals(false, misses(cover = CoverRecalled.KeptByOwner))
    }

    @Test
    fun aTempoNoBeatWasFoundForOffersItAndNoOtherTempoStateDoes() {
        assertEquals(true, misses(tempo = TempoRecalled(Heard.NoTempo)))
        assertEquals(false, misses(tempo = TempoRecalled(Heard.NotYet)))
        assertEquals(false, misses(tempo = TempoRecalled(Heard.Measured(98.0))))
        // A format the core does not decode stays so (like the quality's "cannot be checked").
        assertEquals(false, misses(tempo = TempoRecalled(Heard.Unsupported)))
        assertEquals(false, misses(tempo = TempoRecalled(Heard.Measured(98.0), owners = 196u)))
    }

    @Test
    fun aGenreOrMoodNothingWasHeardForOrThatCannotBeHeardOffersItEveryOtherFieldStateDoesNot() {
        val misses = setOf(FieldState.NothingHeard, FieldState.CannotBeHeard)
        for (state in FieldState.entries) {
            val expected = state in misses
            assertEquals(
                "genre $state",
                expected,
                misses(genreMood = GenreMoodRecalled(Field(state))),
            )
            assertEquals(
                "mood $state",
                expected,
                misses(genreMood = GenreMoodRecalled(mood = Field(state))),
            )
        }
    }

    @Test
    fun oneMissAmongOtherwiseGoodMemoriesIsEnough() {
        assertEquals(
            true,
            misses(
                identity = found(),
                cover = CoverRecalled.Done(null),
                tempo = TempoRecalled(Heard.Measured(98.0)),
                genreMood =
                    GenreMoodRecalled(Field(FieldState.Written), Field(FieldState.NothingHeard)),
            ),
        )
    }
}
