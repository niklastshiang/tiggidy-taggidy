package ng.tshia.tiggidytaggidy.pipeline

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongSink
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The steps [work] tells of while [song] is in hand, as they stand at its end. */
internal fun SongAtWork.during(song: Song, work: () -> Unit): Map<WorkStep, StepState> {
    var steps = emptyMap<WorkStep, StepState>()
    val sink = SongSink {
        work()
        steps = current.value?.steps.orEmpty()
        SinkResult.DONE
    }
    runBlocking { showing(sink).process(song) }
    return steps
}

/** What the job tells the view behind the status card (SPEC-studio-view 3, 5). */
@RunWith(RobolectricTestRunner::class)
class SongAtWorkTest {
    private var clock = 100L
    private val atWork = SongAtWork { clock }

    private fun song(id: Int) = Song(TestRows.uri(id), "Music/", "$id.mp3", "audio/mpeg", 1, 1)

    private fun end(id: Int, result: SinkResult = SinkResult.DONE, outcome: Outcome? = null) =
        runBlocking {
            atWork
                .showing {
                    outcome?.let(atWork::file)
                    clock++
                    result
                }
                .process(song(id))
        }

    @Test
    fun theStepsStandInTheOrderOfTheWorkWhateverTheOrderTheyWereToldIn() {
        val steps =
            atWork.during(song(1)) {
                atWork.plan(WorkStep.COVER)
                atWork.begin(WorkStep.BPM)
                atWork.plan(WorkStep.LYRICS)
            }
        assertEquals(listOf(WorkStep.BPM, WorkStep.LYRICS, WorkStep.COVER), steps.keys.toList())
    }

    @Test
    fun aStepThatHasBegunIsNotPlannedAgainAndOnlyAPlannedOneIsDropped() {
        val steps =
            atWork.during(song(1)) {
                atWork.end(WorkStep.LYRICS, StepState.FOUND)
                atWork.plan(WorkStep.LYRICS)
                atWork.drop(WorkStep.LYRICS)
                atWork.plan(WorkStep.GENRE)
                atWork.drop(WorkStep.GENRE)
            }
        assertEquals(mapOf(WorkStep.LYRICS to StepState.FOUND), steps)
    }

    @Test
    fun aStepToldWhileNoSongIsInHandIsDropped() {
        atWork.begin(WorkStep.COVER)
        atWork.file(Outcome.WRITTEN)
        assertNull(atWork.current.value)
        assertEquals(emptyMap<WorkStep, StepState>(), atWork.during(song(1)) {})
    }

    @Test
    fun aSongIsNoLongerInHandHoweverItsTurnEnds() {
        val endings = listOf(CancellationException("stopped"), IllegalStateException("broken"))
        for (ending in endings) {
            assertThrows(ending::class.java) {
                runBlocking { atWork.showing { throw ending }.process(song(1)) }
            }
            assertNull(atWork.current.value)
        }
        assertEquals(emptyList<EndedSong>(), atWork.ended.value)
    }

    @Test
    fun theLastFiveEndedSongsAreKeptNewestFirstAndEachOnce() {
        for (id in 1..6) end(id)
        end(4, outcome = Outcome.WRITTEN)
        assertEquals(
            listOf(4, 6, 5, 3, 2).map(TestRows::uri),
            atWork.ended.value.map { it.song.uri },
        )
        assertEquals(EndedSong(song(4), 106, 107, Outcome.WRITTEN), atWork.ended.value.first())
    }

    @Test
    fun onlyASongTheRunIsThroughWithIsEnded() {
        val through =
            SinkResult.entries.filter { result ->
                val fresh = atWork.ended.value.size
                end(result.ordinal + 10, result)
                atWork.ended.value.size > fresh
            }
        assertEquals(setOf(SinkResult.DONE, SinkResult.SKIPPED), through.toSet())
    }

    @Test
    fun aSongWhoseLookupsWaitIsEndedOnlyWhenSomethingWentIntoIt() {
        end(1, SinkResult.WAITS_FOR_NETWORK)
        assertEquals(emptyList<EndedSong>(), atWork.ended.value)
        end(1, SinkResult.WAITS_FOR_NETWORK, Outcome.WRITTEN)
        assertEquals(Outcome.WRITTEN, atWork.ended.value.single().outcome)
    }

    @Test
    fun aLookupWithoutAnAnswerSaysWhetherTheServiceOrTheNetworkIsMissing() {
        assertEquals(StepState.FOUND, StepState.of(true, "LRCLIB: HTTP 503"))
        assertEquals(StepState.NOTHING, StepState.of(false, null))
        assertEquals(StepState.LATER, StepState.of(false, "LRCLIB: HTTP 503"))
        for (reason in listOf(ServiceBreaker.NO_CONNECTION, ServiceBreaker.WAITS_FOR_NETWORK)) {
            assertEquals(StepState.NO_NETWORK, StepState.of(false, "LRCLIB: $reason"))
        }
    }
}
