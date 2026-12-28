package ng.tshia.affinityprobe

import org.junit.Assert.assertTrue
import org.junit.Test

/** The binding's names and types against the Rust library, on the computer. */
class NativeTest {
    @Test
    fun everyCallReachesTheLibrary() {
        assertTrue(Native.cpus().contains("cpu0 max_freq:"))
        val runtime = requireNotNull(System.getenv("ORT_DYLIB_PATH")) { "ORT_DYLIB_PATH is not set" }
        val opened = Native.open(runtime)
        assertTrue(opened, opened.contains("(matches: true)"))
        val sample = Native.sample(100)
        assertTrue(sample, sample.contains("work: runs="))
        val closed = Native.close()
        assertTrue(closed, closed.contains("Ok(())"))
    }
}
