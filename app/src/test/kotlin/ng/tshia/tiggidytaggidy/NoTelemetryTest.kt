package ng.tshia.tiggidytaggidy

import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * ONNX Runtime's Android package brings a content provider that starts Microsoft's telemetry client
 * when the app starts (`ai.onnxruntime.TelemetryInitializer`, seen in 1.31.1). The app uses only
 * the package's native library, and it sends nothing about its use to anyone: the merged manifest
 * must not carry that provider, nor any other provider from the runtime.
 */
@RunWith(RobolectricTestRunner::class)
class NoTelemetryTest {
    @Test
    fun theMergedManifestHasNoProviderOfOnnxRuntime() {
        val app = RuntimeEnvironment.getApplication()
        val providers =
            app.packageManager
                .getPackageInfo(app.packageName, PackageManager.GET_PROVIDERS)
                .providers
                .orEmpty()
                .map { it.name }
        assertEquals(emptyList<String>(), providers.filter { "onnxruntime" in it })
    }
}
