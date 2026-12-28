package ng.tshia.tiggidytaggidy.emulator

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Keeps what the screen showed when a test failed: a picture and the texts on it.
 * scripts/emulator.sh fetches both from the test app's files.
 */
class Evidence(private val app: App) : TestWatcher() {
    override fun failed(e: Throwable, description: Description) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val folder = File(instrumentation.context.filesDir, "evidence").apply { mkdirs() }
        device.takeScreenshot(File(folder, "${description.methodName}.png"))
        val screen = ByteArrayOutputStream().also(device::dumpWindowHierarchy).toString()
        app.tell("${description.methodName} failed; on the screen: ${textsOf(screen)}")
        app.end()
    }

    private fun textsOf(screen: String): String =
        Regex("(?:text|content-desc)=\"([^\"]+)\"")
            .findAll(screen)
            .joinToString(" | ") { it.groupValues[1] }
            .ifEmpty { "no text at all" }
}
