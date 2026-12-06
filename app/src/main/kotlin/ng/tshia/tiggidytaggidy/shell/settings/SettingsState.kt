package ng.tshia.tiggidytaggidy.shell.settings

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.identify.KeyStanding
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource

/** One switch of the bar: whether [item] belongs to it. */
data class BarSwitch(val item: BarItem, val on: Boolean)

/** The two models the screen lists; each is one or more files of the manifest. */
enum class ModelGroup {
    /** `mms.onnx` and its vocabulary. */
    ALIGNER,

    /** `htdemucs.onnx`. */
    SEPARATION,
}

/** How a model stands on the disk and in the download. */
sealed interface ModelCondition {
    /** Every file of the model is ready. */
    data object Ready : ModelCondition

    /** Nothing is on the disk and no download was agreed to. */
    data object Missing : ModelCondition

    /**
     * The user agreed to the download; it waits for an unmetered network (or runs, the store does
     * not say).
     */
    data object Waiting : ModelCondition

    /** [done] of [total] bytes of the model's files are on the disk. */
    data class Partial(val done: Long, val total: Long) : ModelCondition

    /** The last attempt failed with [reason]. */
    data class Failed(val reason: String) : ModelCondition
}

/** A model with its size in bytes and its [condition]. */
data class ModelRow(val group: ModelGroup, val bytes: Long, val condition: ModelCondition)

/** Why a pasted AcoustID key was not kept. */
enum class PasteProblem {
    /** AcoustID does not call it approved. */
    NOT_ACCEPTED,

    /** AcoustID did not answer. */
    NO_ANSWER,
}

/**
 * The section "AcoustID" (SPEC-identify, app-shell): where the owner's key [standing]s, how many
 * songs not found got a new chance when it was connected ([newChances], until the settings are
 * left), why a pasted key was not kept ([paste]), and whether asking for a link got no answer
 * ([unreachable]).
 */
data class AcoustIdView(
    val standing: KeyStanding,
    val newChances: Int = 0,
    val paste: PasteProblem? = null,
    val unreachable: Boolean = false,
)

/** Everything the settings screen draws (SPEC-app-shell, *Settings*). */
data class SettingsState(
    val bar: List<BarSwitch>,
    val grouping: Grouping,
    val coverQuality: CoverQuality,
    val colours: ColourSource,
    /** The own colour's block, kept while another source is chosen. */
    val colourBlock: Int,
    val workOnExisting: Boolean,
    /** LRCLIB's synced lyrics are checked on the phone. */
    val checkLyrics: Boolean,
    val interval: CheckInterval,
    val models: List<ModelRow>,
    /** The user agreed to the model download. */
    val modelsConsented: Boolean,
    /** The total size of all model files, for the consent. */
    val modelBytes: Long,
    /** At least one model file (or part of one) is on the disk, so "Delete models" has work. */
    val modelsOnDisk: Boolean,
    /** The requirements of the setup (without the models) with their state and fix. */
    val requirements: List<StepStatus>,
    /** How many writes can still be taken back; 0: there is no undo data. */
    val undoSteps: Int = 0,
    /** The room the undo data takes. */
    val undoBytes: Long = 0,
    /** The section "AcoustID"; null in a build without the app's key. */
    val acoustId: AcoustIdView? = null,
)

/** The values one [SettingsState] is built from; none of them needs Android. */
data class SettingsInput(
    val settings: SettingsSnapshot,
    val interval: CheckInterval,
    val files: Map<String, FileState>,
    val consented: Boolean,
    val manifest: Manifest,
    val steps: List<StepStatus>,
    val undoSteps: Int = 0,
    val undoBytes: Long = 0,
    /** Where the owner's AcoustID key stands; null in a build without the app's key. */
    val acoustId: KeyStanding? = null,
)

private fun groupOf(file: String) =
    if (file == "htdemucs.onnx") ModelGroup.SEPARATION else ModelGroup.ALIGNER

/**
 * The state of the settings screen from [input]: a switch for every item of the bar in its order,
 * the models grouped as the screen lists them (a failure beats everything, then "all ready", then
 * bytes already on the disk, then the consent), and the setup's requirements without the models.
 */
fun buildSettingsState(input: SettingsInput): SettingsState {
    val models =
        ModelGroup.entries.mapNotNull { group ->
            val files = input.manifest.files.filter { groupOf(it.name) == group }
            if (files.isEmpty()) return@mapNotNull null
            val states = files.map { input.files[it.name] ?: FileState.Missing }
            val total = files.sumOf { it.size }
            val onDisk =
                files.zip(states).sumOf { (file, state) ->
                    when (state) {
                        FileState.Ready -> file.size
                        is FileState.Partial -> state.bytes
                        else -> 0L
                    }
                }
            val failed = states.filterIsInstance<FileState.Failed>().firstOrNull()
            val condition =
                when {
                    failed != null -> ModelCondition.Failed(failed.reason)
                    states.all { it == FileState.Ready } -> ModelCondition.Ready
                    onDisk > 0 -> ModelCondition.Partial(onDisk, total)
                    input.consented -> ModelCondition.Waiting
                    else -> ModelCondition.Missing
                }
            ModelRow(group, total, condition)
        }
    return SettingsState(
        bar = BarItem.entries.map { BarSwitch(it, it in input.settings.barItems) },
        grouping = input.settings.grouping,
        coverQuality = input.settings.coverQuality,
        colours = input.settings.colours,
        colourBlock = input.settings.colourBlock,
        workOnExisting = input.settings.workOnExisting,
        checkLyrics = input.settings.checkLyrics,
        interval = input.interval,
        models = models,
        modelsConsented = input.consented,
        modelBytes = input.manifest.totalSize,
        modelsOnDisk =
            input.manifest.files.any {
                when (input.files[it.name]) {
                    FileState.Ready,
                    is FileState.Partial -> true
                    else -> false
                }
            },
        requirements = input.steps.filter { it.step != SetupStep.MODELS },
        undoSteps = input.undoSteps,
        undoBytes = input.undoBytes,
        acoustId = input.acoustId?.let { AcoustIdView(it) },
    )
}
