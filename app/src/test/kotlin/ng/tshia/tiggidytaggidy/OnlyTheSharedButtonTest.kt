package ng.tshia.tiggidytaggidy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * No screen builds a button of its own (SPEC-buttons, the last task): a button's look comes from
 * its weight alone. The exceptions of rule 8 stand here by name, with how many they are.
 */
class OnlyTheSharedButtonTest {
    private val exceptions =
        mapOf(
            // The shared button itself.
            "parts/Buttons.kt" to 1,
            // The tile that fetches a cover.
            "song/SongSwipe.kt" to 1,
            // ÷2 and ×2.
            "song/SongTempo.kt" to 1,
            // The Wrap-Up has colours of its own.
            "wrapup/WrapUpCards.kt" to 1,
        )

    private val call = Regex("""(?<!fun )\b(Text|Outlined|Elevated|FilledTonal|Main)?Button\(""")

    @Test
    fun everyScreenTakesTheSharedButton() {
        val shell =
            listOf("", "app/")
                .map { File("${it}src/main/kotlin/ng/tshia/tiggidytaggidy/shell") }
                .first { it.isDirectory }
        val files = shell.walk().filter { it.extension == "kt" }.toList()
        assertTrue("${files.size} files", files.size > 50)
        val own =
            files
                .associate { file ->
                    val code = file.readLines().filterNot { it.trimStart().startsWith("*") }
                    file.relativeTo(shell).invariantSeparatorsPath to
                        code.sumOf { call.findAll(it).count() }
                }
                .filterValues { it > 0 }
        assertEquals(exceptions, own)
    }
}
