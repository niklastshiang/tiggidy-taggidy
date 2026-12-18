package ng.tshia.tiggidytaggidy.library

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Background code never sends a write request (SPEC-write-grants 1, ADR 0012): the system blocks it
 * there, and a ten-second retry loop for it is what made the owner's library stand still. This test
 * reads the sources, in the manner of [LibraryCallersTest]: the request itself
 * (`createWriteRequest`, `requestWriteAccess`) is named only where it is made or where the owner's
 * own tap sends it, and nowhere the job, the service, the sink or the gate live.
 */
class WriteRequestersTest {
    private val source: File =
        listOf(File("src/main/kotlin"), File("app/src/main/kotlin"))
            .first { it.isDirectory }
            .resolve("ng/tshia/tiggidytaggidy")

    /** The file without its comments and its string literals. */
    private fun code(file: File): String =
        file
            .readText()
            .replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
            .replace(Regex("//[^\\n]*"), " ")
            .replace(Regex("\"(?:[^\"\\\\\n]|\\\\.)*\""), "\"\"")

    private fun filesWith(pattern: String): Set<String> {
        val regex = Regex(pattern)
        return source
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" && regex.containsMatchIn(code(it)) }
            .map { it.relativeTo(source).path }
            .toSortedSet()
    }

    @Test
    fun theRequestIsNamedOnlyWhereItIsMadeOrWhereTheOwnersTapSendsIt() {
        assertEquals(
            setOf(
                // The definition (MediaFiles, MediaStoreFiles) and the one caller for the app's
                // work.
                "library/Library.kt",
                "library/GrantTaker.kt",
                // The owner's undo and the repair at start still send it themselves; library-38
                // (the owner's paths) and pipeline-32 (the settling) move them behind the taker.
                "library/UndoTaker.kt",
                "library/WriteGuard.kt",
            ),
            filesWith("createWriteRequest|requestWriteAccess"),
        )
    }

    @Test
    fun theTakerIsTheOnlyCallerInTheLibraryFileThatDefinesTheRequest() {
        val text = code(source.resolve("library/Library.kt"))
        // The interface and its one implementation define it; no call is made there.
        assertFalse(Regex("\\.requestWriteAccess\\(").containsMatchIn(text))
        assertTrue(Regex("grants\\.take\\(").containsMatchIn(text))
        val taker = code(source.resolve("library/GrantTaker.kt"))
        assertEquals(1, Regex("\\.requestWriteAccess\\(").findAll(taker).count())
        // And it asks whether a window is visible before it sends a batch.
        assertTrue(taker.indexOf("visible()") in 0 until taker.indexOf(".requestWriteAccess("))
    }

    @Test
    fun theJobTheServiceTheSinkAndTheGateNeverNameTheRequestNorBuildATaker() {
        val background =
            listOf(
                "library/LibraryRun.kt",
                "library/LibraryWorker.kt",
                "library/SongSink.kt",
                "pipeline/Pipeline.kt",
                "pipeline/AlignmentLoop.kt",
                "pipeline/AlignmentService.kt",
                "pipeline/AfterRun.kt",
                "pipeline/SelfWrites.kt",
                "pipeline/SongLookup.kt",
                "pipeline/LookupWiring.kt",
                "shell/owner/AcceptAll.kt",
                "shell/owner/AcceptAllWiring.kt",
            )
        for (name in background) {
            val text = code(source.resolve(name))
            assertFalse(
                "$name sends a request",
                Regex("requestWriteAccess|createWriteRequest").containsMatchIn(text),
            )
            assertFalse(
                "$name builds a taker",
                Regex("GrantTaker\\(|appGrantTaker").containsMatchIn(text),
            )
        }
    }

    @Test
    fun aTakerIsBuiltOnlyByTheLibraryAndThePassAndNeverTakesAnotherCallersPlace() {
        assertEquals(
            setOf("library/GrantTaker.kt", "library/Library.kt", "shell/owner/GrantPass.kt"),
            filesWith("GrantTaker\\(|appGrantTaker"),
        )
    }

    @Test
    fun theGateIsGivenTheSystemsAnswerAboutTheGrantWhenItIsBuiltForTheApp() {
        val text = code(source.resolve("pipeline/ExtrasWiring.kt"))
        assertTrue(Regex("hasWriteGrant").containsMatchIn(text))
    }
}
