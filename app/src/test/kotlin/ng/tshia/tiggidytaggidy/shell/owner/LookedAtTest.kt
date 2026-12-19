package ng.tshia.tiggidytaggidy.shell.owner

import android.net.Uri
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The set the pass at a run's end keeps (SPEC-write-grants, "R1 and R2 of the review of
 * 2026-12-19"): a pass's replace must never be undone by a run's end that read the set before it. A
 * bounded stress test with two threads, both joined before the test goes on.
 */
@RunWith(RobolectricTestRunner::class)
class LookedAtTest {
    private fun uri(id: String) = Uri.parse("content://media/external/audio/media/$id")

    @Test
    fun aReplaceIsNeverLostToARunsEndThatReadTheOldSet() {
        val looked = LookedAt()
        val base = (1..3000).map { uri("b$it") }
        val lost = AtomicInteger()
        val rounds = 3000
        val ends = Thread {
            for (i in 0 until rounds) looked.takeNew(listOf(uri("w$i")))
        }
        val passes = Thread {
            for (i in 0 until rounds) {
                val mine = uri("p$i")
                looked.replace(base + mine)
                // Whatever the run's end added, the pass's own list is in the set.
                if (looked.takeNew(listOf(mine)).isNotEmpty()) lost.incrementAndGet()
            }
        }
        ends.start()
        passes.start()
        ends.join(60_000)
        passes.join(60_000)
        assertEquals(0, lost.get())
    }
}
