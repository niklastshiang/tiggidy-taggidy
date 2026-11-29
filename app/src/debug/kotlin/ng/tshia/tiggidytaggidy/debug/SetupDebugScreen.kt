package ng.tshia.tiggidytaggidy.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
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
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.library.manageMediaIntent
import ng.tshia.tiggidytaggidy.library.readPermissionState

/** Debug screen: shows the permission state and asks for what is missing. */
class SetupDebugActivity : ComponentActivity() {
    private var state by mutableStateOf(PermissionState(emptyMap(), false))
    private val request =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { reload() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        reload()
        setContent { MaterialTheme { SetupDebugScreen(state, ::grant) } }
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        state = readPermissionState(this)
    }

    private fun grant(requirement: Requirement) {
        if (requirement.runtime) {
            request.launch(requirement.permission)
        } else {
            startActivity(manageMediaIntent(packageName))
        }
    }
}

/** One row per requirement with a Grant button when missing, and the GrapheneOS hint. */
@Composable
fun SetupDebugScreen(state: PermissionState, onGrant: (Requirement) -> Unit) {
    Surface {
        Column(Modifier.padding(16.dp)) {
            Requirement.entries.forEach { requirement ->
                val granted = state.granted[requirement] == true
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text("${requirement.name}: ${if (granted) "granted" else "missing"}")
                    if (!granted) {
                        Button(onClick = { onGrant(requirement) }) { Text("Grant") }
                    }
                }
            }
            if (state.grapheneOs) {
                Text(
                    "GrapheneOS: keep the Network permission on. " +
                        "Storage Scopes does not work with this app.",
                )
            }
        }
    }
}
