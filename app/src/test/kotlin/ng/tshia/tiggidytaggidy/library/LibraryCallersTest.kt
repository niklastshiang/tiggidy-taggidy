package ng.tshia.tiggidytaggidy.library

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every place that holds the library's own write (SPEC-suggestions, "Testing Strategy"; plan of
 * release 7, "One gate"): `Library`, `MediaLibrary` and the wrappers that sit on it. A file that
 * names one of them has to be classified here, so that a new caller says which side of
 * SPEC-suggestions 6 it is on:
 *
 * - [Side.OWNERS_TAP]: writes for the owner's own tap (the cover swipe, half and double BPM, the
 *   explicit mark, the lyrics clean-up, "Accept"), which is consent in both modes.
 * - [Side.GATE]: builds the one gate in front of the app's own writes.
 * - [Side.SELF_WIRING]: hands a library to the job or the service, only through the gate.
 * - [Side.BELOW_THE_GATE]: a wrapper that adds bookkeeping to a library's write; it is only ever
 *   given to the gate or to an owner's tap, never to the job or the service.
 * - [Side.READS_ONLY]: holds a library to read songs, never to write.
 * - [Side.DEFINITION]: where the types are made.
 * - [Side.OTHER_TYPE]: a type that only has the same name.
 *
 * The job's `Pipeline` and the service's `AlignmentLoop` are on no list: they are given a
 * `SelfLibrary`, and a file of theirs that names a `Library` fails this test.
 */
class LibraryCallersTest {
    private enum class Side {
        OWNERS_TAP,
        GATE,
        SELF_WIRING,
        BELOW_THE_GATE,
        READS_ONLY,
        DEFINITION,
        OTHER_TYPE,
    }

    private val classified =
        mapOf(
            "library/Library.kt" to Side.DEFINITION,
            "library/LibraryWorker.kt" to Side.SELF_WIRING,
            "pipeline/AlignmentService.kt" to Side.SELF_WIRING,
            // The owner's "Look for suggestions": the job's step, given the gate like the job's.
            "pipeline/LookupWiring.kt" to Side.SELF_WIRING,
            "pipeline/ExtrasWiring.kt" to Side.GATE,
            "pipeline/SelfWrites.kt" to Side.GATE,
            "pipeline/FollowingLibrary.kt" to Side.BELOW_THE_GATE,
            "shell/index/SongIndexer.kt" to Side.BELOW_THE_GATE,
            "shell/index/IndexWiring.kt" to Side.READS_ONLY,
            "shell/song/SongWiring.kt" to Side.OWNERS_TAP,
            "shell/song/CoverSource.kt" to Side.OWNERS_TAP,
            "shell/cleanup/CleanUpWiring.kt" to Side.OWNERS_TAP,
            "shell/cleanup/LyricsCleanUp.kt" to Side.OWNERS_TAP,
            "shell/owner/AcceptSuggestions.kt" to Side.OWNERS_TAP,
            // The text the owner pasted; the service times it and hands it to this write.
            "shell/owner/OwnLyrics.kt" to Side.OWNERS_TAP,
            // The way back for a declined item reads the file's stamp and writes nothing.
            "shell/owner/TakeBack.kt" to Side.READS_ONLY,
            // Start over reads the file's stamp under the claim and writes nothing.
            "shell/song/SongRetry.kt" to Side.READS_ONLY,
            "shell/licences/Licences.kt" to Side.OTHER_TYPE,
            "shell/licences/LicencesScreen.kt" to Side.OTHER_TYPE,
        )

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
            .replace(Regex("\"(?:[^\"\\\\\\n]|\\\\.)*\""), "\"\"")

    private val holder = Regex("(^|[^A-Za-z])(Media|Following|Indexing)?Library\\b")

    private fun holders(): Set<String> =
        source
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { holder.containsMatchIn(code(it)) }
            .map { it.relativeTo(source).path }
            .toSortedSet()

    @Test
    fun everyFileThatHoldsTheLibraryIsClassifiedAndNoClassifiedFileHoldsNothing() {
        assertEquals(classified.keys.toSortedSet(), holders())
    }

    @Test
    fun theJobAndTheServiceNeverHoldTheLibraryItself() {
        for (name in listOf("pipeline/Pipeline.kt", "pipeline/AlignmentLoop.kt")) {
            val text = code(source.resolve(name))
            assertTrue("$name holds a Library", !holder.containsMatchIn(text))
            assertTrue("$name takes no SelfLibrary", "SelfLibrary" in text)
        }
    }

    @Test
    fun theWiringOfTheJobAndTheServiceGivesThemOnlyTheGate() {
        for (name in
            listOf(
                "library/LibraryWorker.kt",
                "pipeline/AlignmentService.kt",
                "pipeline/LookupWiring.kt",
            )) {
            val text = code(source.resolve(name))
            // The library is made inside the gate's call, and the gate is what Pipeline and
            // AlignmentLoop receive.
            assertTrue(
                name,
                Regex("(Pipeline|AlignmentLoop)\\(\\s*selfLibrary\\(").containsMatchIn(text),
            )
        }
    }

    private fun filesWith(pattern: String): Set<String> {
        val regex = Regex(pattern)
        return source
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" && regex.containsMatchIn(code(it)) }
            .map { it.relativeTo(source).path }
            .toSortedSet()
    }

    @Test
    fun theWaysToChangeAFileAreOnlyInsideTheLibraryPackage() {
        // The primitives of a write: nothing outside `library/` may open a file for writing, ask
        // for write access, touch the `.lrc`, make a safety copy or insert into the media index.
        val primitives =
            "openWrite|createWriteRequest|requestWriteAccess|createLrc|updateLrc|SafetyCopies|" +
                "(resolver|contentResolver)\\.insert"
        // The updater's one `openWrite` is the method of Android's installer session with the same
        // name: it takes the app's own APK (SPEC-auto-update) and reaches no song.
        val updater = "update/PlatformInstaller.kt"
        assertEquals(
            listOf("session.openWrite"),
            Regex("\\w*\\.?($primitives)")
                .findAll(code(source.resolve(updater)))
                .map { it.value }
                .toList(),
        )
        val all = filesWith(primitives) - updater
        val outside = all.filterNot { it.startsWith("library/") }
        assertEquals(emptyList<String>(), outside)
        // And inside it, only the files that make a write what it is.
        assertEquals(
            setOf(
                "library/GrantTaker.kt",
                "library/Library.kt",
                "library/SafetyCopies.kt",
                "library/Undo.kt",
                "library/UndoTaker.kt",
                "library/WriteGuard.kt",
            ),
            all,
        )
    }

    @Test
    fun theGuardAndTheUndoAreHeldOnlyByTheWiringOfTheOwnersTapsAndOfTheGate() {
        assertEquals(
            setOf(
                "library/Library.kt",
                "library/LibraryWorker.kt",
                "library/UndoTaker.kt",
                "library/WriteGuard.kt",
                "pipeline/AlignmentService.kt",
                "pipeline/LookupWiring.kt",
                "shell/cleanup/CleanUpWiring.kt",
                "shell/index/IndexWiring.kt",
                "shell/owner/OwnLyrics.kt",
                "shell/song/SongWiring.kt",
            ),
            filesWith("WriteGuard|writeGuard"),
        )
        assertEquals(
            setOf("library/UndoTaker.kt", "shell/list/ListWiring.kt", "shell/song/SongWiring.kt"),
            filesWith("UndoTaker|undoTaker"),
        )
    }

    @Test
    fun noWiringFileCallsAWriteItself() {
        // The wiring that builds the job's and the service's library, and the gate's, only builds.
        for (name in
            listOf(
                "library/LibraryWorker.kt",
                "pipeline/AlignmentService.kt",
                "pipeline/ExtrasWiring.kt",
                "pipeline/LookupWiring.kt",
            )) {
            val text = code(source.resolve(name))
            assertTrue("$name calls a write", !Regex("\\.write\\(").containsMatchIn(text))
        }
    }

    @Test
    fun theCallsOfAWriteAreWhereTheyAreKnownToBe() {
        // The job and the service call the gate's write; the owner's taps the library's.
        assertEquals(
            setOf(
                "pipeline/AlignmentLoop.kt",
                "pipeline/FollowingLibrary.kt",
                "pipeline/Pipeline.kt",
                "pipeline/SelfWrites.kt",
                "shell/cleanup/LyricsCleanUp.kt",
                "shell/index/SongIndexer.kt",
                "shell/owner/AcceptSuggestions.kt",
                "shell/owner/OwnLyrics.kt",
                "shell/song/SongWiring.kt",
            ),
            filesWith("(library|inner|lib)\\.write\\("),
        )
        val taps = classified.filterValues { it == Side.OWNERS_TAP }.keys
        assertTrue(taps.none { it.startsWith("pipeline/") || it == "library/LibraryWorker.kt" })
    }
}
