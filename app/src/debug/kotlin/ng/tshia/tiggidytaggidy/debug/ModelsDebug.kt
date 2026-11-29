package ng.tshia.tiggidytaggidy.debug

import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import ng.tshia.tiggidytaggidy.core.ModelBench
import ng.tshia.tiggidytaggidy.core.ModelKind
import ng.tshia.tiggidytaggidy.core.runModel
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.ModelDownloadScheduler
import ng.tshia.tiggidytaggidy.models.ModelStore
import ng.tshia.tiggidytaggidy.models.Progress
import ng.tshia.tiggidytaggidy.models.parseProgress

/** What the models debug screen can do; the label is the value of the intent extra `action`. */
enum class ModelsAction(val label: String) {
    CONSENT("consent"),
    DOWNLOAD("download"),
    DOWNLOAD_NOW("download_now"),
    DELETE("delete"),
    RUN("run"),
    STATE("state"),
}

/** The action named by the intent extra, or null. */
fun parseModelsAction(name: String?): ModelsAction? =
    ModelsAction.entries.firstOrNull { it.label == name }

/** The usage text for an unknown action. */
val MODELS_ACTION_USAGE = ModelsAction.entries.joinToString("|") { it.label }

/** One file's state for people. */
fun formatFileState(state: FileState): String =
    when (state) {
        FileState.Missing -> "Missing"
        is FileState.Partial -> "Partial ${state.bytes} B"
        FileState.Ready -> "Ready"
        is FileState.Failed -> "Failed: ${state.reason}"
    }

private fun oneToken(text: String) = text.replace(Regex("\\s+"), "_")

/** One file's state as a log token without spaces: `ready`, `partial:123`, `failed:HTTP_503`. */
fun logToken(state: FileState): String =
    when (state) {
        FileState.Missing -> "missing"
        is FileState.Partial -> "partial:${state.bytes}"
        FileState.Ready -> "ready"
        is FileState.Failed -> "failed:${oneToken(state.reason)}"
    }

/** The state of every file, one `<name>: <state>` line each. */
fun formatStateText(files: Map<String, FileState>): String =
    files.entries.joinToString("\n") { (name, state) -> "$name: ${formatFileState(state)}" }

private fun megabytes(bytes: Long) = "%.1f".format(java.util.Locale.ROOT, bytes / 1_000_000.0)

/** The download job's state and progress for people. */
fun formatJob(state: WorkInfo.State?, progress: Progress?): String {
    if (state == null) return "Job: none"
    if (progress == null) return "Job: $state"
    val percent = if (progress.total > 0) progress.done * 100 / progress.total else 0
    return "Job: $state ${megabytes(progress.done)} of ${megabytes(progress.total)} MB ($percent%)"
}

/** The log line of one model run; [error] replaces the timings when set. */
fun formatRunLine(model: String, bench: ModelBench?, error: String?): String =
    if (bench == null) {
        "action=run model=$model error=${error.orEmpty().replace('\n', ' ')}"
    } else {
        "action=run model=$model open=${bench.openMs} run=${bench.runMs} " +
            "shapes=${bench.outputShapes.joinToString(",")}"
    }

/** Runs the stored model at [path] once; the real one goes through the Rust core. */
fun interface ModelRunner {
    fun run(path: String, kind: ModelKind): ModelBench
}

/** What the screen uses; tests replace it so no model is needed. */
object ModelsDebugHooks {
    @Volatile var runner = ModelRunner { path, kind -> runModel(path, kind, false, RUN_THREADS) }
}

private const val RUN_THREADS = 4u

/**
 * Performs the actions of the models debug screen and logs one line per result with `Log.i` (tag
 * [MODELS_TAG]); the lines are also returned.
 */
class ModelsDebugController(
    private val store: ModelStore,
    private val manager: WorkManager,
    private val runner: ModelRunner,
) {
    private val scheduler = ModelDownloadScheduler(manager, store)

    /** Does [action] and returns what it logged. */
    fun perform(action: ModelsAction): List<String> {
        val lines =
            when (action) {
                ModelsAction.CONSENT -> {
                    store.consent()
                    listOf("action=consent consent=true")
                }
                ModelsAction.DOWNLOAD ->
                    listOf(
                        enqueued("download", "unmetered", scheduler.enqueue()),
                    )
                ModelsAction.DOWNLOAD_NOW ->
                    listOf(
                        enqueued(
                            "download_now",
                            "any",
                            scheduler.enqueue(NetworkType.CONNECTED, ExistingWorkPolicy.REPLACE),
                        ),
                    )
                ModelsAction.DELETE -> {
                    manager.cancelUniqueWork(ModelDownloadScheduler.WORK).result.get()
                    store.delete()
                    listOf("action=delete ${fileTokens()}")
                }
                ModelsAction.RUN -> runModels()
                ModelsAction.STATE ->
                    listOf(
                        "action=state consent=${store.hasConsent} " +
                            "job=${job()?.state ?: "none"} ${fileTokens()}",
                    )
            }
        lines.forEach { Log.i(MODELS_TAG, it) }
        return lines
    }

    /** The job's info, or null when none was ever enqueued. */
    fun job(): WorkInfo? =
        manager.getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK).get().firstOrNull()

    private fun enqueued(action: String, network: String, done: Boolean) =
        if (done) "action=$action enqueued=true network=$network"
        else "action=$action enqueued=false reason=no-consent"

    private fun fileTokens() =
        store.state().entries.joinToString(" ") { (name, state) -> "$name=${logToken(state)}" }

    private fun runModels(): List<String> =
        BenchCase.entries.map { case ->
            val path = store.readyPath(case.file)
            if (path == null) {
                formatRunLine(case.label, null, "not ready")
            } else {
                try {
                    formatRunLine(case.label, runner.run(path.path, case.kind), null)
                } catch (e: Exception) {
                    // UniFFI writes the text of a tuple variant as "v1=<text>".
                    formatRunLine(
                        case.label,
                        null,
                        e.message?.removePrefix("v1=") ?: e.javaClass.simpleName,
                    )
                } catch (e: LinkageError) {
                    formatRunLine(case.label, null, e.message ?: e.javaClass.simpleName)
                }
            }
        }
}

/** The progress of [info], or null. */
fun progressOf(info: WorkInfo?): Progress? = info?.let { parseProgress(it.progress) }
