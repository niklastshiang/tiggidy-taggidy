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
            "pipeline/ExtrasWiring.kt" to Side.GATE,
            "pipeline/SelfWrites.kt" to Side.GATE,
            "pipeline/FollowingLibrary.kt" to Side.BELOW_THE_GATE,
            "shell/index/SongIndexer.kt" to Side.BELOW_THE_GATE,
            "shell/index/IndexWiring.kt" to Side.READS_ONLY,
            "shell/song/SongWiring.kt" to Side.OWNERS_TAP,
            "shell/song/CoverSource.kt" to Side.OWNERS_TAP,
            "shell/cleanup/CleanUpWiring.kt" to Side.OWNERS_TAP,
            "shell/cleanup/LyricsCleanUp.kt" to Side.OWNERS_TAP,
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
        for (name in listOf("library/LibraryWorker.kt", "pipeline/AlignmentService.kt")) {
            val text = code(source.resolve(name))
            // The library is made inside the gate's call, and the gate is what Pipeline and
            // AlignmentLoop receive.
            assertTrue(
                name,
                Regex("(Pipeline|AlignmentLoop)\\(\\s*selfLibrary\\(").containsMatchIn(text),
            )
        }
    }

    @Test
    fun theOwnersTapsAreTheOnlyCallersOfTheWriteThatSayTheyAreNotTheGate() {
        val taps = classified.filterValues { it == Side.OWNERS_TAP }.keys
        // No file of the job or the service is among them.
        assertTrue(taps.none { it.startsWith("pipeline/") || it == "library/LibraryWorker.kt" })
    }
}
