package ng.tshia.tiggidytaggidy.models

import org.junit.Assert.assertEquals
import org.junit.Test

/** The groups of SPEC-changes-shown 20, every row of the table of rule 18. */
class ModelProblemTest {
    private fun group(reason: String) = ModelProblem.of(reason)

    @Test
    fun aStatusThatIsNotBusyMeansTheServerHasNoSuchFile() {
        for (status in listOf(300, 304, 400, 403, 404, 410, 416, 499)) {
            assertEquals("HTTP $status", ModelProblem.MISSING, group("HTTP $status"))
        }
    }

    @Test
    fun aBusyServerIs408429OrAny5xx() {
        for (status in listOf(408, 429, 500, 502, 503, 504, 599)) {
            assertEquals("HTTP $status", ModelProblem.BUSY, group("HTTP $status"))
        }
    }

    @Test
    fun theRedirectTextsAndARefusalAreTheMissingGroupToo() {
        assertEquals(ModelProblem.MISSING, group("redirect 302 without a Location"))
        assertEquals(ModelProblem.MISSING, group("redirect 307 without a Location"))
        assertEquals(ModelProblem.MISSING, group("too many redirects"))
        assertEquals(ModelProblem.MISSING, group("refusing http to example.test"))
    }

    @Test
    fun aWrongFileIsTheWrongGroupAndOnlyThoseTwoArePermanent() {
        assertEquals(ModelProblem.WRONG, group(TOO_LARGE))
        assertEquals(ModelProblem.WRONG, group(HASH_MISMATCH))
        // The worker's rule is untouched: the groups do not decide who is retried.
        val permanent =
            listOf(
                    "HTTP 404",
                    "too many redirects",
                    "incomplete",
                    NETWORK_REASON,
                    NO_SPACE_REASON,
                    "x",
                )
                .filter { FileState.Failed(it).permanent }
        assertEquals(emptyList<String>(), permanent)
        assertEquals(true, FileState.Failed(TOO_LARGE).permanent)
        assertEquals(true, FileState.Failed(HASH_MISMATCH).permanent)
    }

    @Test
    fun anInterruptedDownloadAndANetworkErrorAreTheInterruptedGroup() {
        assertEquals(ModelProblem.INTERRUPTED, group("incomplete"))
        assertEquals(ModelProblem.INTERRUPTED, group(NETWORK_REASON))
    }

    @Test
    fun aFullDiskIsTheNoSpaceGroup() {
        assertEquals(ModelProblem.NO_SPACE, group(NO_SPACE_REASON))
    }

    @Test
    fun everythingElseIsTheOtherGroupWithoutAnError() {
        val strange =
            listOf(
                "",
                " ",
                "HTTP",
                "HTTP ",
                "HTTP x",
                "HTTP 99999999999",
                "HTTP 99",
                "HTTP 600",
                "HTTP -404",
                "HTTP 404 Not Found",
                "http 404",
                "http://example.test/secret",
                "No space left on device",
                "connection reset",
                "no route",
                "SocketTimeoutException",
                "redirect without a Location",
                0.toChar().toString(),
            )
        for (reason in strange) assertEquals(reason, ModelProblem.OTHER, group(reason))
    }

    @Test
    fun theFunctionIsTotalOverInventedStrings() {
        val alphabet = "HTTP 0123456789redirectfusing-e"
        var seed = 12345L
        repeat(30) {
            seed = seed * 6364136223846793005L + 1442695040888963407L
            val length = ((seed ushr 33) % 24).toInt()
            val text = buildString {
                var s = seed
                repeat(length) {
                    s = s * 6364136223846793005L + 1442695040888963407L
                    append(alphabet[((s ushr 33) % alphabet.length).toInt()])
                }
            }
            // Any answer is a group; nothing throws.
            group(text)
        }
        assertEquals(ModelProblem.OTHER, group("HTTP " + "9".repeat(5_000)))
    }
}
