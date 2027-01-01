package ng.tshia.tiggidytaggidy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * No two notifications share an id: the later one would replace the earlier one, and taking one
 * away would take the other. Two branches built side by side both took 9 (the Wrap-Up and the
 * updater, 2026-12-31).
 */
class NotificationIdsTest {
    private val id = Regex("""const val ([A-Z_]*ID) = (\d+)""")

    @Test
    fun everyNotificationHasAnIdOfItsOwn() {
        val ids =
            File("src/main/kotlin")
                .walkTopDown()
                .filter { it.extension == "kt" }
                .map { it.name to it.readText() }
                .filter { (_, text) -> "manager.notify(" in text }
                .flatMap { (name, text) ->
                    id.findAll(text).map {
                        it.groupValues[2].toInt() to "$name ${it.groupValues[1]}"
                    }
                }
                .toList()
        assertTrue("found only $ids", ids.size >= 10)
        val twice = ids.groupBy({ it.first }, { it.second }).filterValues { it.size > 1 }
        assertEquals(emptyMap<Int, List<String>>(), twice)
    }
}
