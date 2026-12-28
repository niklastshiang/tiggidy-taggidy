package ng.tshia.tiggidytaggidy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A test class that builds the list's or the song's controller on the real wiring takes its scope
 * from [ControllerScopeRule], so a new one that forgets it fails here and does not hang some later
 * class.
 */
class RealControllersEndWithTheirTestTest {
    @Test
    fun everyTestClassThatBuildsARealControllerEndsItsScope() {
        // From the module's folder (Gradle) or the repository's.
        val root =
            listOf(File("src/test/kotlin"), File("app/src/test/kotlin")).first { it.isDirectory }
        val call = Regex("""\b(listController|songController)\(""")
        val users =
            root
                .walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .map { it to it.readText() }
                .filter { (_, text) -> call.containsMatchIn(text) }
                .toList()
        assertTrue("no test class builds a real controller: wrong folder?", users.size >= 3)
        val forgetful =
            users
                .filter { (_, text) ->
                    "ControllerScopeRule()" !in text || "CoroutineScope(" in text
                }
                .map { it.first.name }
        assertEquals(emptyList<String>(), forgetful)
    }
}
