package ng.tshia.tiggidytaggidy.shell.setup

import android.content.Context
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.readPermissionState
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.models.ModelFile
import ng.tshia.tiggidytaggidy.models.ModelStore
import ng.tshia.tiggidytaggidy.models.genreMoodStore
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.pipeline.RequestReach
import ng.tshia.tiggidytaggidy.pipeline.readBatteryExempt
import ng.tshia.tiggidytaggidy.pipeline.readRequestReach
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore

/**
 * Reads the setup's facts from the system: `library`'s permission state, the battery exemption and
 * the model store (with the bytes on disk and the last failure, so the download can be followed).
 * The parts can be replaced for a test.
 */
fun readSetupFacts(
    context: Context,
    permissions: () -> PermissionState = { readPermissionState(context) },
    batteryExempt: () -> Boolean = { readBatteryExempt(context) },
    models: ModelStore = modelStore(context),
    manifest: Manifest = Manifest.PINNED,
    genreMood: ModelStore = genreMoodStore(context),
    genreMoodManifest: Manifest = Manifest.GENRE_MOOD,
    modeChosen: () -> Boolean = { settingsStore(context).writeModeChosen },
    bar: () -> Set<BarItem> = { settingsStore(context).barItems.toSet() },
    barChosen: () -> Boolean = { setupStore(context).barChosen },
    modelsMetered: () -> Boolean = { settingsStore(context).modelsMetered },
    reach: () -> RequestReach = { readRequestReach(context) },
): SetupFacts {
    val files = models.state()
    val metered = modelsMetered()
    val genreMoodFiles = genreMood.state()
    // What the lyrics' download has to fetch: after an update that is the new file alone.
    val toFetch = models.toFetch().ifEmpty { manifest.files }
    return SetupFacts(
        permissions = permissions(),
        batteryExempt = batteryExempt(),
        modelsReady = files.values.all { it == FileState.Ready },
        modelsConsented = models.hasConsent,
        modelBytes = toFetch.sumOf { it.size },
        modelBytesOnDisk = bytesOnDisk(toFetch, files),
        modelsPart = if (toFetch.size < manifest.files.size) toFetch.size else 0,
        modelFailure = files.values.filterIsInstance<FileState.Failed>().firstOrNull()?.reason,
        genreMoodReady = genreMoodFiles.values.all { it == FileState.Ready },
        genreMoodConsented = genreMood.hasConsent,
        genreMoodBytes = genreMoodManifest.totalSize,
        genreMoodOnDisk = bytesOnDisk(genreMoodManifest.files, genreMoodFiles),
        genreMoodFailure =
            genreMoodFiles.values.filterIsInstance<FileState.Failed>().firstOrNull()?.reason,
        modeChosen = modeChosen(),
        bar = bar(),
        barChosen = barChosen(),
        modelsMetered = metered,
        modelsMayRun =
            when (reach()) {
                RequestReach.NONE -> false
                RequestReach.METERED -> metered
                RequestReach.UNMETERED -> true
            },
    )
}

/** The bytes of [wanted] on the disk: finished files and part files. */
private fun bytesOnDisk(wanted: List<ModelFile>, files: Map<String, FileState>): Long =
    wanted.sumOf {
        when (val state = files[it.name]) {
            FileState.Ready -> it.size
            is FileState.Partial -> state.bytes
            else -> 0L
        }
    }
