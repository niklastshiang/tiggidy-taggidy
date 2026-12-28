package ng.tshia.tiggidytaggidy.pipeline

import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The door in front of LRCLIB makes its own "try later" out of a failure (SPEC-pipeline, "A service
 * that does not answer"); what the whole artist tag found, which the job needs after three runs
 * (SPEC-lyrics-artist-fallback 9), must go through it, and must not be made up when the door itself
 * is closed.
 */
@RunWith(RobolectricTestRunner::class)
class LyricsGuardKeepsWholeTest {
    private fun ask(guarded: Lookup) = guarded.lookup("Song", "Band", null, 200_000, null)

    @Test
    fun theWholeTagsResultOfAFailedFurtherRequestGoesThroughTheDoor() {
        val guarded =
            ServiceBreaker().guardingLyrics { _, _, _, _, _ ->
                LookupResult.TryLater("HTTP 503", Found.Plain("words"))
            }
        val answer = ask(guarded) as LookupResult.TryLater
        assertEquals("LRCLIB: HTTP 503", answer.reason)
        assertEquals(Found.Plain("words"), answer.whole)
    }

    @Test
    fun aFailureOfTheWholeTagCarriesNothingAndTheNextAnswerNothingOfTheLast() {
        var next: LookupResult = LookupResult.TryLater("HTTP 503")
        val breaker = ServiceBreaker()
        val guarded = breaker.guardingLyrics { _, _, _, _, _ -> next }
        assertEquals(null, (ask(guarded) as LookupResult.TryLater).whole)
        breaker.reset()
        next = LookupResult.TryLater("HTTP 503", Found.NotFound)
        assertEquals(Found.NotFound, (ask(guarded) as LookupResult.TryLater).whole)
        breaker.reset()
        next = LookupResult.TryLater("HTTP 503")
        assertEquals(null, (ask(guarded) as LookupResult.TryLater).whole)
    }

    @Test
    fun aClosedDoorMakesATryLaterWithoutTheWholeResult() {
        var asked = 0
        val guarded =
            ServiceBreaker().guardingLyrics { _, _, _, _, _ ->
                asked++
                LookupResult.TryLater("HTTP 503", Found.Plain("words"))
            }
        // The failure closes the door; the next lookup never reaches the client.
        assertEquals(Found.Plain("words"), (ask(guarded) as LookupResult.TryLater).whole)
        val closed = ask(guarded) as LookupResult.TryLater
        assertEquals(1, asked)
        assertEquals(null, closed.whole)
    }

    @Test
    fun anAnswerPassesThroughUnchanged() {
        val guarded =
            ServiceBreaker().guardingLyrics { _, _, _, _, _ ->
                LookupResult.Answer(Found.Plain("words"))
            }
        assertEquals(LookupResult.Answer(Found.Plain("words")), ask(guarded))
    }
}
