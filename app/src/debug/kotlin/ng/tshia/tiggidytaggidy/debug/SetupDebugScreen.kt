package ng.tshia.tiggidytaggidy.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.work.WorkManager
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.GrantPath
import ng.tshia.tiggidytaggidy.library.LibraryScheduler
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.library.appSettingsIntent
import ng.tshia.tiggidytaggidy.library.checkIntervalStore
import ng.tshia.tiggidytaggidy.library.manageMediaIntent
import ng.tshia.tiggidytaggidy.library.readPermissionState
import ng.tshia.tiggidytaggidy.pipeline.readBatteryExempt

/** Debug screen: shows the permission state and asks for what is missing. */
class SetupDebugActivity : ComponentActivity() {
    private var state by mutableStateOf(PermissionState(emptyMap(), false))
    private var interval by mutableStateOf(CheckInterval.DEFAULT)
    private var debugSink by mutableStateOf(false)
    private var batteryExempt by mutableStateOf(false)
    private val request =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { reload() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        reload()
        setContent {
            MaterialTheme {
                SetupDebugScreen(
                    state,
                    ::grant,
                    interval,
                    ::changeInterval,
                    debugSink,
                    ::changeDebugSink,
                    batteryExempt,
                ) {
                    startActivity(appSettingsIntent(packageName))
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        state = readPermissionState(this)
        interval = checkIntervalStore(this).interval
        debugSink = debugSinkSwitch(this).on
        batteryExempt = readBatteryExempt(this)
    }

    private fun changeDebugSink(on: Boolean) {
        debugSinkSwitch(this).on = on
        debugSink = on
    }

    private fun changeInterval(chosen: CheckInterval) {
        LibraryScheduler(WorkManager.getInstance(this))
            .changeInterval(checkIntervalStore(this), chosen)
        interval = chosen
    }

    private fun grant(requirement: Requirement) {
        when (requirement.grant) {
            GrantPath.RUNTIME_DIALOG -> request.launch(requirement.permission)
            GrantPath.MANAGE_MEDIA_SETTINGS -> startActivity(manageMediaIntent(packageName))
            GrantPath.APP_SETTINGS -> startActivity(appSettingsIntent(packageName))
        }
    }
}

/**
 * One row per requirement with a Grant button when missing, the battery setting for alignment (a
 * button to the app's Settings page while optimised), the GrapheneOS hint, and the check interval:
 * one button per choice, the current one marked "(selected)", then the debug sink toggle.
 */
@Composable
fun SetupDebugScreen(
    state: PermissionState,
    onGrant: (Requirement) -> Unit,
    interval: CheckInterval = CheckInterval.DEFAULT,
    onInterval: (CheckInterval) -> Unit = {},
    debugSink: Boolean = false,
    onDebugSink: (Boolean) -> Unit = {},
    batteryExempt: Boolean = false,
    onBattery: () -> Unit = {},
) {
    Surface {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            Requirement.entries.forEach { requirement ->
                val granted = state.granted[requirement] == true
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text("${requirement.name}: ${if (granted) "granted" else "missing"}")
                    if (!granted) {
                        Button(onClick = { onGrant(requirement) }) { Text("Grant") }
                    }
                }
            }
            Row(Modifier.padding(vertical = 4.dp)) {
                Text("Battery for alignment: ${if (batteryExempt) "unrestricted" else "optimised"}")
                if (!batteryExempt) {
                    Button(onClick = onBattery) { Text("Open battery setting") }
                }
            }
            Text("Check interval", Modifier.padding(top = 12.dp))
            CheckInterval.entries.forEach { choice ->
                val label = choice.label + if (choice == interval) " (selected)" else ""
                Button(onClick = { onInterval(choice) }) { Text(label) }
            }
            Button(onClick = { onDebugSink(!debugSink) }, Modifier.padding(top = 12.dp)) {
                Text("Debug sink: ${if (debugSink) "on" else "off"}")
            }
            Text("Acts only on files named tiggidy-test*")
            if (state.grapheneOs) {
                Text(
                    "GrapheneOS: keep the Network permission on. " +
                        "Storage Scopes does not work with this app.",
                )
            }
        }
    }
}

private val CheckInterval.label: String
    get() =
        when (this) {
            CheckInterval.MIN_15 -> "15 min"
            CheckInterval.MIN_30 -> "30 min"
            CheckInterval.HOUR_1 -> "1 h"
            CheckInterval.HOUR_2 -> "2 h"
            CheckInterval.HOUR_4 -> "4 h"
        }
