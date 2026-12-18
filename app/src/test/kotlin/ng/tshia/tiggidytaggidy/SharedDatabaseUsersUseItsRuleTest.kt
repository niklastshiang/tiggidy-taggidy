package ng.tshia.tiggidytaggidy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A test class that names `QueueDatabase.shared` uses `SharedDatabaseRule`, so a new one that
 * forgets it fails here and not in some later class whose order changed.
 */
class SharedDatabaseUsersUseItsRuleTest {
    @Test
    fun everyTestClassThatNamesTheSharedDatabaseUsesItsRule() {
        // From the module's folder (Gradle) or the repository's: a folder that is not found would
        // leave nothing to check and pass.
        val root =
            listOf(File("src/test/kotlin"), File("app/src/test/kotlin")).first { it.isDirectory }
        val users =
            root
                .walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .filter {
                    it.name !in
                        setOf("SharedDatabaseRule.kt", "SharedDatabaseUsersUseItsRuleTest.kt")
                }
                .map { it to it.readText() }
                .filter { (_, text) -> "QueueDatabase.shared" in text }
                .toList()
        assertTrue("no test class names the shared database: wrong folder?", users.size > 5)
        val forgetful =
            users.filter { (_, text) -> "SharedDatabaseRule" !in text }.map { it.first.name }
        assertEquals(emptyList<String>(), forgetful)
    }
}
