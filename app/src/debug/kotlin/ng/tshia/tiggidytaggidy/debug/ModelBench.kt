package ng.tshia.tiggidytaggidy.debug

import android.util.Log
import java.io.File
import ng.tshia.tiggidytaggidy.core.ModelBench
import ng.tshia.tiggidytaggidy.core.ModelKind
import ng.tshia.tiggidytaggidy.core.benchModel

/** Log tag of the model bench; the result line is read from `adb logcat -s TiggidyModels`. */
const val MODELS_TAG = "TiggidyModels"

private const val BENCH_THREADS = 4u

/** The two networks the bench can run; the model files are `filesDir/models/<file>`. */
enum class BenchCase(val label: String, val file: String, val kind: ModelKind) {
    MMS("mms", "mms.onnx", ModelKind.MMS),
    DEMUCS("demucs", "htdemucs.onnx", ModelKind.DEMUCS),
}

/** Whether the bench runs with the screen in front or from a WorkManager job. */
enum class BenchMode(val label: String) {
    FOREGROUND("foreground"),
    JOB("job"),
}

/** The case named by the intent extra, or null. */
fun parseBenchCase(name: String?): BenchCase? = BenchCase.entries.firstOrNull { it.label == name }

/** The model file of [case] below [filesDir]. */
fun benchModelFile(filesDir: File, case: BenchCase) = File(File(filesDir, "models"), case.file)

/** Runs the model at [path]; the real one goes through the Rust core. */
typealias BenchFunction = (path: String, case: BenchCase, lean: Boolean) -> ModelBench

/** What the bench uses; tests replace it so no model is needed. */
object BenchHooks {
    @Volatile
    var bench: BenchFunction = { path, case, lean ->
        benchModel(path, case.kind, lean, BENCH_THREADS)
    }
    @Volatile
    var status: () -> String? = { runCatching { File("/proc/self/status").readText() }.getOrNull() }
}

private fun mbOrUnknown(mb: Long?) = mb?.toString() ?: "unknown"

/** The one result line; [error] replaces the timings when set. */
fun formatBenchLine(
    caseName: String,
    lean: Boolean,
    mode: BenchMode,
    bench: ModelBench?,
    error: String?,
    status: String?,
): String {
    val head = "case=$caseName lean=$lean mode=${mode.label}"
    if (bench == null) return "$head error=${error.orEmpty().replace('\n', ' ')}"
    val peak = status?.let { parseStatusMb(it, "VmHWM") }
    val rss = status?.let { parseStatusMb(it, "VmRSS") }
    return "$head open=${bench.openMs} run=${bench.runMs} " +
        "shapes=${bench.outputShapes.joinToString(",")} peak=${mbOrUnknown(peak)} " +
        "rss=${mbOrUnknown(rss)}"
}

/** Runs one bench and returns its result line; a missing model or any failure is an error line. */
fun runBenchLine(
    filesDir: File,
    caseName: String?,
    lean: Boolean,
    mode: BenchMode,
): String {
    val case = parseBenchCase(caseName)
    val name = caseName ?: "none"
    fun failed(why: String) = formatBenchLine(name, lean, mode, null, why, null)
    if (case == null) return failed("unknown case (use mms or demucs)")
    val file = benchModelFile(filesDir, case)
    if (!file.isFile) return failed("model file missing: ${file.path}")
    return try {
        val bench = BenchHooks.bench(file.path, case, lean)
        formatBenchLine(name, lean, mode, bench, null, BenchHooks.status())
    } catch (e: Exception) {
        // UniFFI writes the text of a tuple variant as "v1=<text>".
        failed(e.message?.removePrefix("v1=") ?: e.javaClass.simpleName)
    } catch (e: LinkageError) {
        failed(e.message ?: e.javaClass.simpleName)
    }
}

/** [runBenchLine], logged as the single line of the run. */
fun runAndLogBench(filesDir: File, caseName: String?, lean: Boolean, mode: BenchMode): String =
    runBenchLine(filesDir, caseName, lean, mode).also { Log.i(MODELS_TAG, it) }
