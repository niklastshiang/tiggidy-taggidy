package ng.tshia.tiggidytaggidy.debug

import android.content.Context
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.content.ContextCompat
import java.io.File
import java.util.Locale
import ng.tshia.tiggidytaggidy.core.ModelBench
import ng.tshia.tiggidytaggidy.core.ModelKind
import ng.tshia.tiggidytaggidy.core.benchModel
import ng.tshia.tiggidytaggidy.core.hearStyles

/** Log tag of the model bench; the result line is read from `adb logcat -s TiggidyModels`. */
const val MODELS_TAG = "TiggidyModels"

private const val BENCH_THREADS = 4u
private const val NANOS_PER_MS = 1_000_000L

/** The two networks the bench can run; the model files are `filesDir/models/<file>`. */
enum class BenchCase(val label: String, val file: String, val kind: ModelKind) {
    MMS("mms", "mms.onnx", ModelKind.MMS),
    DEMUCS("demucs", "htdemucs.onnx", ModelKind.DEMUCS),
}

/**
 * Whether the bench runs with the screen in front, from a WorkManager job, or in a foreground
 * service that the job tries to start.
 */
enum class BenchMode(val label: String) {
    FOREGROUND("foreground"),
    JOB("job"),
    FGS("fgs"),
}

/**
 * The mode of a launch: the `mode` extra by its label wins, then the older `job` flag, else in
 * front.
 */
fun parseBenchMode(mode: String?, job: Boolean): BenchMode =
    BenchMode.entries.firstOrNull { it.label == mode }
        ?: if (job) BenchMode.JOB else BenchMode.FOREGROUND

/** The case named by the intent extra, or null. */
fun parseBenchCase(name: String?): BenchCase? = BenchCase.entries.firstOrNull { it.label == name }

/** The model file of [case] below [filesDir]. */
fun benchModelFile(filesDir: File, case: BenchCase) = File(File(filesDir, "models"), case.file)

/** Runs the model at [path]; the real one goes through the Rust core. */
typealias BenchFunction = (path: String, case: BenchCase, lean: Boolean) -> ModelBench

/** Hears the song open as [fd] with the model at [model]; the real one is the Rust core's. */
typealias HearFunction = (fd: Int, model: String) -> List<Float>

/** What the bench uses; tests replace it so no model is needed. */
object BenchHooks {
    @Volatile
    var bench: BenchFunction = { path, case, lean ->
        benchModel(path, case.kind, lean, BENCH_THREADS)
    }
    @Volatile
    var startService: (Context, Intent) -> Unit = { context, intent ->
        ContextCompat.startForegroundService(context, intent)
    }
    @Volatile var hear: HearFunction = ::hearStyles
    @Volatile var nanos: () -> Long = System::nanoTime
    @Volatile var cpuset: (path: String) -> String? = ::readTrimmed
    @Volatile
    var status: () -> String? = { runCatching { File("/proc/self/status").readText() }.getOrNull() }
}

/** The trimmed text of the file at [path], or null when it cannot be read. */
fun readTrimmed(path: String): String? = runCatching { File(path).readText().trim() }.getOrNull()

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

/** The case that hears a real song with MAEST, as the app will (genre-mood-6). */
const val HEAR_CASE = "maest-song"

/** MAEST's file in `filesDir/models`, by the name it has in the model repository. */
const val MAEST_FILE = "discogs-maest-30s-pw-73e-ts-quantized.onnx"

/**
 * The line of a song that was heard: the whole time, decoding included, and the best style.
 *
 * The time is a cold one: it includes loading the runtime and opening the model. `peak` is the
 * process's high-water mark (`VmHWM`), so it is this run's only when the process is fresh
 * (force-stop before each run). `rss` is read after the model is closed again.
 */
fun formatHearLine(
    mode: BenchMode,
    song: String,
    ms: Long,
    styles: List<Float>,
    status: String?,
): String {
    val best = styles.withIndex().maxByOrNull { it.value }
    val score = best?.let { "${it.index}:${String.format(Locale.ROOT, "%.3f", it.value)}" }
    val peak = status?.let { parseStatusMb(it, "VmHWM") }
    val rss = status?.let { parseStatusMb(it, "VmRSS") }
    return "case=$HEAR_CASE mode=${mode.label} song=$song ms=$ms styles=${styles.size} " +
        "best=${score ?: "none"} peak=${mbOrUnknown(peak)} rss=${mbOrUnknown(rss)}"
}

/**
 * Hears the first song (by name) of `filesDir/bench` with MAEST, through the core's own decoding,
 * and returns the result line; a missing file or any failure is an error line.
 *
 * The time is a cold one (see [formatHearLine]): it includes loading the runtime and opening the
 * model. `peak` is the process's high-water mark (`VmHWM`), so it is this run's only when the
 * process is fresh (force-stop before each run); `rss` is read after the model is closed again.
 */
fun runHearLine(filesDir: File, mode: BenchMode): String {
    fun failed(why: String) = formatBenchLine(HEAR_CASE, false, mode, null, why, null)
    val model = File(File(filesDir, "models"), MAEST_FILE)
    if (!model.isFile) return failed("model file missing: ${model.path}")
    val songs = File(filesDir, "bench")
    val song =
        songs.listFiles()?.filter { it.isFile }?.minByOrNull { it.name }
            ?: return failed("no song in ${songs.path}")
    return try {
        val start = BenchHooks.nanos()
        val styles =
            ParcelFileDescriptor.open(song, ParcelFileDescriptor.MODE_READ_ONLY).use {
                BenchHooks.hear(it.fd, model.path)
            }
        val ms = (BenchHooks.nanos() - start) / NANOS_PER_MS
        formatHearLine(mode, song.name, ms, styles, BenchHooks.status())
    } catch (e: Exception) {
        failed(e.message?.removePrefix("v1=") ?: e.javaClass.simpleName)
    } catch (e: LinkageError) {
        failed(e.message ?: e.javaClass.simpleName)
    }
}

/** Runs one bench and returns its result line; a missing model or any failure is an error line. */
fun runBenchLine(
    filesDir: File,
    caseName: String?,
    lean: Boolean,
    mode: BenchMode,
): String {
    if (caseName == HEAR_CASE) return runHearLine(filesDir, mode)
    val case = parseBenchCase(caseName)
    val name = caseName ?: "none"
    fun failed(why: String) = formatBenchLine(name, lean, mode, null, why, null)
    if (case == null) return failed("unknown case (use mms, demucs or maest-song)")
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

/** The line a job logs when it starts: which variant ran (battery optimisation) and where. */
fun formatJobStartLine(mode: BenchMode, ignoringBatteryOptimizations: Boolean, cpuset: String?) =
    "mode=${mode.label} job-start ignoringBatteryOptimizations=$ignoringBatteryOptimizations " +
        "cpuset=${cpuset ?: "unknown"}"

/** The line a job logs after it tried to start the service; [failure] is null on success. */
fun formatFgsStartLine(failure: Throwable?): String =
    if (failure == null) {
        "mode=fgs start=ok"
    } else {
        val text = "${failure.javaClass.simpleName}: ${failure.message.orEmpty()}"
        "mode=fgs start=failed reason=${text.replace('\n', ' ')}"
    }

/** The cpuset of one thread and of the process; [phase] is `begin` or `end` of the run. */
fun formatCpusetLine(phase: String, tid: Int, thread: String?, process: String?) =
    "mode=fgs cpuset phase=$phase tid=$tid thread=${thread ?: "unknown"} " +
        "process=${process ?: "unknown"}"

/** Reads the cpuset of the calling thread [tid] and of the process through [BenchHooks]. */
fun readCpusetLine(phase: String, tid: Int): String =
    formatCpusetLine(
        phase,
        tid,
        BenchHooks.cpuset("/proc/self/task/$tid/cpuset"),
        BenchHooks.cpuset("/proc/self/cpuset"),
    )

/** The service's run on the calling thread: cpuset, the bench, cpuset again; all logged. */
fun runFgsBench(filesDir: File, caseName: String?, lean: Boolean, tid: Int) {
    Log.i(MODELS_TAG, readCpusetLine("begin", tid))
    runAndLogBench(filesDir, caseName, lean, BenchMode.FGS)
    Log.i(MODELS_TAG, readCpusetLine("end", tid))
}
