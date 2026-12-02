package ng.tshia.tiggidytaggidy.shell.setup

import android.content.Context
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.readPermissionState
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.models.ModelStore
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.pipeline.readBatteryExempt

/**
 * Reads the setup's facts from the system: `library`'s permission state, the battery exemption and
 * the model store. The parts can be replaced for a test.
 */
fun readSetupFacts(
    context: Context,
    permissions: () -> PermissionState = { readPermissionState(context) },
    batteryExempt: () -> Boolean = { readBatteryExempt(context) },
    models: ModelStore = modelStore(context),
    manifest: Manifest = Manifest.PINNED,
): SetupFacts =
    SetupFacts(
        permissions = permissions(),
        batteryExempt = batteryExempt(),
        modelsReady = models.state().values.all { it == FileState.Ready },
        modelsConsented = models.hasConsent,
        modelBytes = manifest.totalSize,
    )
