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
                // The definition (MediaFiles, MediaStoreFiles) and the one caller, the taker:
                // no direct caller is left (the owner's undo goes through `take`, the repair at
                // start only asks `hasWriteGrant`).
                "library/Library.kt",
                "library/GrantTaker.kt",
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
                "library/WriteGuard.kt",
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
            setOf(
                "library/GrantTaker.kt",
                "library/Library.kt",
                "library/UndoTaker.kt",
                "shell/owner/GrantPass.kt",
                // "Save and time": the owner's tap for one song, timed after the page is left
                // (SPEC-own-lyrics 5); the taker sends nothing when no window is visible.
                "shell/owner/OwnLyrics.kt",
            ),
            filesWith("GrantTaker\\(|appGrantTaker"),
        )
    }

    @Test
    fun theTapsTakerOfAcceptAllIsCalledOnlyByTheStartersWiringAndNeverByBackgroundCode() {
        // takeGrantsAtTheTap builds a taker for a caller that is not a window: only the tap's
        // wiring may name it (the taker itself sends nothing when no window is visible).
        assertEquals(
            setOf("library/GrantTaker.kt", "shell/owner/AcceptAllWiring.kt"),
            filesWith("takeGrantsAtTheTap"),
        )
    }

    @Test
    fun theOwnersUndoSendsItsRequestOnlyThroughTheTakerAndTheRepairAsksOnly() {
        val undo = code(source.resolve("library/UndoTaker.kt"))
        assertFalse(Regex("\\.requestWriteAccess\\(").containsMatchIn(undo))
        assertTrue(Regex("grants\\.take\\(").containsMatchIn(undo))
        val guard = code(source.resolve("library/WriteGuard.kt"))
        assertTrue(Regex("\\.hasWriteGrant\\(").containsMatchIn(guard))
    }

    @Test
    fun thePassIsStartedByTheAppsOwnHooksAndTheEndOfARunAndNeverByTheLoopOrTheRepair() {
        // "Triggers" (CLAUDE.md): the loop's own write and the pass must not start one another.
        // The pass starts where the app is visible (the activity, the first scan) and at the end of
        // a run of the job or the service (`noticeRunEnded`, below), which asks and never sends a
        // request; it asks for one charging run; the loop only checks grants.
        // The list's "Try again" (SPEC-write-grants, "Found on the phone on 2026-12-18", rule 5) is
        // the owner's tap: ListWiring hands it the pass, ListController calls it in one place.
        // The status card's reader only reads the pass's state (`GrantPassOutcome`, app-shell-92);
        // the next lines say that it names nothing else of the pass.
        assertEquals(
            setOf(
                "MainActivity.kt",
                "shell/list/ListController.kt",
                "shell/list/ListWiring.kt",
                "shell/owner/GrantPass.kt",
                "shell/owner/SuggestionNoticeWiring.kt",
                "shell/setup/SetupWiring.kt",
                "shell/status/StatusReader.kt",
            ),
            filesWith("GrantPass|GrantWork|grantPass"),
        )
        val reads = code(source.resolve("shell/status/StatusReader.kt"))
        assertFalse(Regex("GrantWork|GrantPass\\b|grantPass|startGrantPass").containsMatchIn(reads))
        assertTrue(Regex("GrantPassOutcome::state").containsMatchIn(reads))
        // The end of a run (app-shell-95, SPEC-write-grants, "R1 and R2 of the review of
        // 2026-12-19") is the one place the background names a pass, and it asks, never starts:
        // `GrantWork.runEnded` checks the window, the permission and what the last pass looked at.
        val ends = code(source.resolve("shell/owner/SuggestionNoticeWiring.kt"))
        assertEquals(1, Regex("grantPassAtRunEnd").findAll(ends).count())
        assertFalse(Regex("GrantWorks|\\.visible\\(\\)").containsMatchIn(ends))
        val pass = code(source.resolve("shell/owner/GrantPass.kt"))
        assertFalse(Regex("AlignmentService|AlignmentLoop|alignmentStep").containsMatchIn(pass))
        // The card's button is the only way the list starts a pass: the one call is the function
        // the button calls, never a build of the state.
        val controller = code(source.resolve("shell/list/ListController.kt"))
        assertEquals(2, Regex("startGrantPass").findAll(controller).count())
        assertTrue(
            Regex("fun tryGrantsAgain\\(\\) = startGrantPass\\(\\)").containsMatchIn(controller),
        )
    }

    @Test
    fun theEndOfARunIsCalledOnlyByTheJobsEndAndTheServicesEnd() {
        // R2 (SPEC-write-grants, "R1 and R2 of the review of 2026-12-19"): `noticeRunEnded` may
        // start a pass, so who calls it is a fixed list: the job's finally, the service's end. A
        // call from inside the alignment loop (or anywhere else) must fail here.
        assertEquals(
            setOf(
                "library/LibraryWorker.kt",
                "pipeline/AlignmentService.kt",
                "shell/owner/SuggestionNoticeWiring.kt",
            ),
            filesWith("noticeRunEnded"),
        )
        val job = code(source.resolve("library/LibraryWorker.kt"))
        assertEquals(1, Regex("noticeRunEnded\\(").findAll(job).count())
        val service = code(source.resolve("pipeline/AlignmentService.kt"))
        assertEquals(1, Regex("noticeRunEnded\\(").findAll(service).count())
        // The service's seam is called once, after its loop has ended.
        assertEquals(1, Regex("\\brunEnded\\(\\)").findAll(service).count() - 1)
    }

    @Test
    fun theGateIsGivenTheSystemsAnswerAboutTheGrantWhenItIsBuiltForTheApp() {
        val text = code(source.resolve("pipeline/ExtrasWiring.kt"))
        assertTrue(Regex("hasWriteGrant").containsMatchIn(text))
    }
}
