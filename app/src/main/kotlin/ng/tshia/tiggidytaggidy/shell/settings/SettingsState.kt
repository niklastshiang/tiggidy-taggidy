package ng.tshia.tiggidytaggidy.shell.settings

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.identify.KeyStanding
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TextThickness
import ng.tshia.tiggidytaggidy.shell.update.UpdateState

/** One switch of the bar: whether [item] belongs to it. */
data class BarSwitch(val item: BarItem, val on: Boolean)

/** The models the screen lists; each is one or more files of a manifest. */
enum class ModelGroup {
    /** `mms.onnx` and its vocabulary. */
    ALIGNER,

    /** `htd_16k.onnx`. */
    SEPARATION,

    /** EffNet and the mood head: they hear the mood. */
    MOOD,

    /** MAEST: it hears the genre. */
    GENRE,
}

/** How a model stands on the disk and in the download. */
sealed interface ModelCondition {
    /** Every file of the model is ready. */
    data object Ready : ModelCondition

    /** Nothing is on the disk and no download was agreed to. */
    data object Missing : ModelCondition

    /**
     * The user agreed to the download; it waits for a network, an unmetered one unless
     * [ModelRow.metered] (or runs, the store does not say).
     */
    data object Waiting : ModelCondition

    /** [done] of [total] bytes of the model's files are on the disk. */
    data class Partial(val done: Long, val total: Long) : ModelCondition

    /** The last attempt failed with [reason]. */
    data class Failed(val reason: String) : ModelCondition
}

/** A model with its size in bytes and its [condition]. */
data class ModelRow(
    val group: ModelGroup,
    val bytes: Long,
    val condition: ModelCondition,
    /** The download may use a network with a data limit, so it waits for any network. */
    val metered: Boolean = false,
)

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

/**
 * The section "Genre and mood models" (SPEC-genre-mood 10): its own [rows], its own consent, the
 * [bytes] of all its files for the consent, and whether any file is on the disk ([onDisk]), so that
 * "Delete models" has work.
 */
data class ModelSection(
    val rows: List<ModelRow> = emptyList(),
    val consented: Boolean = false,
    val bytes: Long = 0L,
    val onDisk: Boolean = false,
)

/** Everything the settings screen draws (SPEC-app-shell, *Settings*). */
data class SettingsState(
    val bar: List<BarSwitch>,
    val grouping: Grouping,
    val coverQuality: CoverQuality,
    val colours: ColourSource,
    /** The own colour's block, kept while another source is chosen. */
    val colourBlock: Int,
    /** How thick the texts are drawn. */
    val textThickness: TextThickness = TextThickness.DEFAULT,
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
    /** How many folders, and songs by themselves, the owner left out (SPEC-leave-out 8). */
    val leftOutFolders: Int = 0,
    val leftOutSongs: Int = 0,
    /** When the last backup was saved, in milliseconds; null: never (SPEC-backup 16). */
    val backupSaved: Long? = null,
    /** How many folders of the restored backup are not found here yet. */
    val openFolders: Int = 0,
    /** The section "AcoustID"; null in a build without the app's key. */
    val acoustId: AcoustIdView? = null,
    /** The section "Genre and mood models", beside the lyrics' models. */
    val genreMood: ModelSection = ModelSection(),
    /** Whether the app writes by itself or asks first. */
    val writeMode: WriteMode = WriteMode.DEFAULT,
    /** Whether a window tells what is new after an update (the switch "News after an update"). */
    val newsWanted: Boolean = true,
    /** The switch "Fill in missing covers"; the bar's row of the cover shows it. */
    val coverFill: Boolean = true,
    /** The switch "Improve existing covers". */
    val coverImprove: Boolean = true,
    /** The switch "Start now may use mobile data". */
    val manualMetered: Boolean = false,
    /** The switch "Make large covers smaller" and the size chosen for it. */
    val coverShrink: Boolean = false,
    val coverLimit: CoverLimit = CoverLimit.DEFAULT,
    /** The switch "Automatic lookups may use mobile data". */
    val lookupsMetered: Boolean = false,
    /** The switch "Download models on mobile data too"; it holds for both groups. */
    val modelsMetered: Boolean = false,
    /** The app's own updates; null in a build that a store updates (SPEC-auto-update 10). */
    val updates: UpdateState? = null,
) {
    /** The cover quality buttons work only while covers are improved. */
    val coverQualityEnabled: Boolean
        get() = coverImprove

    /** Whether there is anything to undo, or room to free. */
    val hasUndoData: Boolean
        get() = undoSteps > 0 || undoBytes > 0
}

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
    /** How many folders, and songs by themselves, the owner left out (SPEC-leave-out 8). */
    val leftOutFolders: Int = 0,
    val leftOutSongs: Int = 0,
    /** When the last backup was saved, in milliseconds; null: never (SPEC-backup 16). */
    val backupSaved: Long? = null,
    /** How many folders of the restored backup are not found here yet. */
    val openFolders: Int = 0,
    /** Where the owner's AcoustID key stands; null in a build without the app's key. */
    val acoustId: KeyStanding? = null,
    /** The state of the genre-and-mood model files. */
    val genreMoodFiles: Map<String, FileState> = emptyMap(),
    /** The user agreed to the genre-and-mood download (its own consent). */
    val genreMoodConsented: Boolean = false,
    val genreMoodManifest: Manifest = Manifest.GENRE_MOOD,
)

private fun groupOf(file: String) =
    when {
        file == "htd_16k.onnx" -> ModelGroup.SEPARATION
        file.startsWith("discogs-maest") -> ModelGroup.GENRE
        file.startsWith("discogs-effnet") || file.startsWith("mtg_jamendo") -> ModelGroup.MOOD
        else -> ModelGroup.ALIGNER
    }

/**
 * The models of one group of files as the screen lists them (a failure beats everything, then "all
 * ready", then bytes already on the disk, then the consent); a model without a file in [manifest]
 * is left out. A file waits for its download only while it is [wanted]: what the bar does not ask
 * for is not fetched by itself (SPEC-lyrics-speed 12).
 */
private fun modelRows(
    manifest: Manifest,
    fileStates: Map<String, FileState>,
    consented: Boolean,
    metered: Boolean,
    wanted: Boolean = true,
): List<ModelRow> =
    ModelGroup.entries.mapNotNull { group ->
        val files = manifest.files.filter { groupOf(it.name) == group }
        if (files.isEmpty()) return@mapNotNull null
        val states = files.map { fileStates[it.name] ?: FileState.Missing }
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
                consented && wanted -> ModelCondition.Waiting
                else -> ModelCondition.Missing
            }
        ModelRow(group, total, condition, metered)
    }

/** Whether a file of [manifest] (or part of one) is on the disk. */
private fun anyOnDisk(manifest: Manifest, fileStates: Map<String, FileState>): Boolean =
    manifest.files.any {
        when (fileStates[it.name]) {
            FileState.Ready,
            is FileState.Partial -> true
            else -> false
        }
    }

/**
 * The state of the settings screen from [input]: a switch for every item of the bar in its order,
 * the models of both groups as the screen lists them, and the setup's requirements without the
 * models.
 */
fun buildSettingsState(input: SettingsInput): SettingsState {
    return SettingsState(
        // The cover's row is the switch "Fill in missing covers"; the other is its own row.
        bar =
            BarItem.entries.map {
                BarSwitch(
                    it,
                    if (it == BarItem.COVER) input.settings.coverFill
                    else it in input.settings.barItems,
                )
            },
        grouping = input.settings.grouping,
        coverQuality = input.settings.coverQuality,
        colours = input.settings.colours,
        colourBlock = input.settings.colourBlock,
        textThickness = input.settings.textThickness,
        workOnExisting = input.settings.workOnExisting,
        checkLyrics = input.settings.checkLyrics,
        interval = input.interval,
        models =
            modelRows(
                input.manifest,
                input.files,
                input.consented,
                input.settings.modelsMetered,
                wanted = BarItem.SYNCED_LYRICS in input.settings.barItems,
            ),
        modelsConsented = input.consented,
        modelBytes = input.manifest.totalSize,
        modelsOnDisk = anyOnDisk(input.manifest, input.files),
        requirements =
            input.steps.filter {
                it.step != SetupStep.MODELS &&
                    it.step != SetupStep.GENRE_MOOD_MODELS &&
                    it.step != SetupStep.WRITE_MODE &&
                    it.step != SetupStep.BAR
            },
        undoSteps = input.undoSteps,
        undoBytes = input.undoBytes,
        leftOutFolders = input.leftOutFolders,
        leftOutSongs = input.leftOutSongs,
        backupSaved = input.backupSaved,
        openFolders = input.openFolders,
        acoustId = input.acoustId?.let { AcoustIdView(it) },
        genreMood =
            ModelSection(
                rows =
                    modelRows(
                        input.genreMoodManifest,
                        input.genreMoodFiles,
                        input.genreMoodConsented,
                        input.settings.modelsMetered,
                    ),
                consented = input.genreMoodConsented,
                bytes = input.genreMoodManifest.totalSize,
                onDisk = anyOnDisk(input.genreMoodManifest, input.genreMoodFiles),
            ),
        writeMode = input.settings.writeMode,
        newsWanted = input.settings.newsWanted,
        coverFill = input.settings.coverFill,
        coverImprove = input.settings.coverImprove,
        manualMetered = input.settings.manualMetered,
        coverShrink = input.settings.coverShrink,
        coverLimit = input.settings.coverLimit,
        lookupsMetered = input.settings.lookupsMetered,
        modelsMetered = input.settings.modelsMetered,
    )
}
