package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDataType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.identify.KeyProblem
import ng.tshia.tiggidytaggidy.identify.KeyStanding
import ng.tshia.tiggidytaggidy.shell.parts.TiggidyLoading

/** What the section "AcoustID" reports; the real ones are the [SettingsController]'s. */
class AcoustIdActions(
    /** "Connect AcoustID" or "Connect again". */
    val connect: () -> Unit = {},
    /** Opens a link the owner approves in the browser ("Open the link again"). */
    val open: (String) -> Unit = {},
    /** "Cancel" while waiting for the approval. */
    val cancel: () -> Unit = {},
    /** "Save" in the paste dialog, with the text typed. */
    val paste: (String) -> Unit = {},
    /** The paste dialog was closed without a key. */
    val pasteClosed: () -> Unit = {},
    /** "Remove key". */
    val remove: () -> Unit = {},
)

/**
 * The section "AcoustID" as drawn in `docs/drawings/release3/Settings.dc.html` and
 * `AcoustId.dc.html` (SPEC-identify, app-shell): not connected (with a reason when the last attempt
 * failed), waiting for the approval, or connected; and the paste form, which stays open until the
 * key is connected or the owner closes it.
 */
@Composable
fun AcoustIdSection(view: AcoustIdView, actions: AcoustIdActions, modifier: Modifier = Modifier) {
    var pasting by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(view.standing) { if (view.standing is KeyStanding.Connected) pasting = false }
    val colors = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxWidth()
            .background(colors.surfaceContainer, RoundedCornerShape(28.dp))
            .padding(start = 20.dp, end = 16.dp, top = 18.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (val standing = view.standing) {
            is KeyStanding.Waiting -> Waiting(standing.url, actions)
            is KeyStanding.Connected -> Connected(standing.ending, view.newChances, actions)
            KeyStanding.None,
            is KeyStanding.Failed ->
                if (pasting) {
                    PasteForm(
                        view.paste,
                        onSave = actions.paste,
                        onClose = {
                            pasting = false
                            actions.pasteClosed()
                        },
                    )
                } else {
                    NotConnected(
                        (standing as? KeyStanding.Failed)?.problem,
                        view.unreachable,
                        actions,
                    ) {
                        pasting = true
                    }
                }
        }
    }
}

@Composable
private fun NotConnected(
    problem: KeyProblem?,
    unreachable: Boolean,
    actions: AcoustIdActions,
    onPaste: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Text(stringResource(R.string.settings_acoustid_what), fontSize = 17.sp, lineHeight = 24.sp)
    Text(
        stringResource(R.string.settings_acoustid_why),
        color = colors.onSurfaceVariant,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    val reason =
        when (problem) {
            KeyProblem.EXPIRED -> R.string.settings_acoustid_expired
            KeyProblem.DECLINED -> R.string.settings_acoustid_declined
            KeyProblem.NOT_ACCEPTED -> R.string.settings_acoustid_not_accepted
            null -> R.string.settings_acoustid_none
        }
    Text(
        stringResource(reason),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = if (problem == null) colors.onSurfaceVariant else colors.error,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Bold,
    )
    if (unreachable) {
        Text(
            stringResource(R.string.settings_acoustid_unreachable),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = colors.error,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
    FlowRow(
        Modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(onClick = actions.connect, Modifier.heightIn(min = 56.dp)) {
            Text(
                stringResource(
                    if (problem == null) R.string.settings_acoustid_connect
                    else R.string.settings_acoustid_connect_again,
                ),
                fontSize = 16.sp,
                fontWeight = FontWeight(650),
            )
        }
        Button(
            onClick = onPaste,
            Modifier.heightIn(min = 56.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ),
        ) {
            Text(
                stringResource(R.string.settings_acoustid_paste),
                fontSize = 16.sp,
                fontWeight = FontWeight(650),
            )
        }
    }
}

@Composable
private fun Waiting(url: String, actions: AcoustIdActions) {
    val colors = MaterialTheme.colorScheme
    val waiting = stringResource(R.string.settings_acoustid_waiting)
    Row(verticalAlignment = Alignment.CenterVertically) {
        TiggidyLoading(waiting, size = 36.dp)
        Text(
            waiting,
            Modifier.padding(start = 14.dp),
            fontSize = 17.sp,
            lineHeight = 24.sp,
        )
    }
    Text(
        stringResource(R.string.settings_acoustid_waiting_text),
        color = colors.onSurfaceVariant,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { actions.open(url) },
            Modifier.heightIn(min = 48.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ),
        ) {
            Text(
                stringResource(R.string.settings_acoustid_open_again),
                fontSize = 14.sp,
                fontWeight = FontWeight(650),
            )
        }
        TextButton(onClick = actions.cancel, Modifier.heightIn(min = 48.dp)) {
            Text(
                stringResource(R.string.settings_acoustid_cancel),
                fontSize = 14.sp,
                fontWeight = FontWeight(650),
            )
        }
    }
}

@Composable
private fun ColumnScope.Connected(ending: String, newChances: Int, actions: AcoustIdActions) {
    val colors = MaterialTheme.colorScheme
    val connected = stringResource(R.string.settings_acoustid_connected)
    Row(
        Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).background(colors.primary, CircleShape), Alignment.Center) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = null,
                Modifier.size(20.dp),
                tint = colors.onPrimary,
            )
        }
        Column(Modifier.padding(start = 14.dp)) {
            Text(connected, fontSize = 17.sp, lineHeight = 24.sp)
            Text(
                stringResource(R.string.settings_acoustid_ending, ending),
                color = colors.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
    }
    val sound = stringResource(R.string.settings_acoustid_connected_text)
    Text(
        if (newChances > 0) {
            sound +
                " " +
                pluralStringResource(
                    R.plurals.settings_acoustid_new_chances,
                    newChances,
                    newChances,
                )
        } else {
            sound
        },
        color = colors.onSurfaceVariant,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    TextButton(
        onClick = actions.remove,
        Modifier.align(Alignment.End).heightIn(min = 48.dp),
    ) {
        Text(
            stringResource(R.string.settings_acoustid_remove),
            color = colors.error,
            fontSize = 14.sp,
            fontWeight = FontWeight(650),
        )
    }
}

/**
 * "Paste a key" in the section itself, not in a dialog window: a text field in a dialog never lets
 * the Robolectric tests become idle (its cursor keeps the window busy), and the section has room.
 */
@Composable
private fun PasteForm(problem: PasteProblem?, onSave: (String) -> Unit, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    // The keyboard goes, or the answer and the buttons are behind it.
    val save = {
        if (text.isNotBlank()) {
            focus.clearFocus()
            onSave(text)
        }
    }
    val colors = MaterialTheme.colorScheme
    Text(
        stringResource(R.string.settings_acoustid_paste_title),
        fontSize = 17.sp,
        lineHeight = 24.sp,
    )
    Text(
        stringResource(R.string.settings_acoustid_paste_text),
        color = colors.onSurfaceVariant,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    OutlinedTextField(
        text,
        onValueChange = { text = it },
        // Not for a password manager, which would ask to save the key like a password.
        Modifier.fillMaxWidth().semantics { contentDataType = ContentDataType.None },
        label = { Text(stringResource(R.string.settings_acoustid_paste_label)) },
        singleLine = true,
        // A password's keyboard neither learns nor corrects the key; it stays readable here.
        keyboardOptions =
            KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
        keyboardActions = KeyboardActions(onDone = { save() }),
        isError = problem != null,
        supportingText =
            problem?.let {
                {
                    Text(
                        stringResource(
                            when (it) {
                                PasteProblem.NOT_ACCEPTED ->
                                    R.string.settings_acoustid_paste_refused
                                PasteProblem.NO_ANSWER -> R.string.settings_acoustid_unreachable
                            },
                        ),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            },
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = save,
            Modifier.heightIn(min = 48.dp),
            enabled = text.isNotBlank(),
        ) {
            Text(
                stringResource(R.string.settings_acoustid_paste_save),
                fontSize = 14.sp,
                fontWeight = FontWeight(650),
            )
        }
        TextButton(onClick = onClose, Modifier.heightIn(min = 48.dp)) {
            Text(
                stringResource(R.string.settings_acoustid_cancel),
                fontSize = 14.sp,
                fontWeight = FontWeight(650),
            )
        }
    }
}
