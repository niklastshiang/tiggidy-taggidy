package ng.tshia.tiggidytaggidy.shell.owntext

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.owner.OWN_TEXT_MAX
import ng.tshia.tiggidytaggidy.shell.parts.ScreenTop

/** The page "Paste lyrics" on [controller]; [onSaved] closes it once the text is kept. */
@Composable
fun OwnTextRoute(
    controller: OwnTextController,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    OwnTextPage(
        state,
        onBack = onBack,
        onSave = { controller.save(it, onSaved) },
        clipboard = {
            clipboard
                .getClipEntry()
                ?.clipData
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(context)
                ?.toString()
        },
        modifier,
    )
}

/** The tags of the page's field and of its main button, for tests. */
const val OWN_TEXT_FIELD = "own-text-field"
const val OWN_TEXT_SAVE = "own-text-save"

/**
 * The page on which the owner pastes the lyrics of a song (SPEC-own-lyrics 2, 3): the field, how
 * many lines are sung, and "Save and time". [clipboard] reads the text on the clipboard, only when
 * he taps for it.
 */
@Composable
fun OwnTextPage(
    state: OwnTextPageState?,
    onBack: () -> Unit,
    onSave: (String) -> Unit,
    clipboard: suspend () -> String?,
    modifier: Modifier = Modifier,
) {
    var text by rememberSaveable(state?.start) { mutableStateOf(state?.start.orEmpty()) }
    var nothingToPaste by rememberSaveable { mutableStateOf(false) }
    val facts = remember(text) { OwnTextFacts.of(text) }
    val scope = rememberCoroutineScope()
    // One more than is taken, so that a longer text is told apart and none fills the memory.
    fun typed(new: String) {
        text = new.take(OWN_TEXT_MAX + 1)
        nothingToPaste = false
    }
    Column(modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, bottom = 16.dp),
        ) {
            ScreenTop(stringResource(R.string.own_text_title), onBack)
            if (state != null) {
                Column(
                    Modifier.padding(horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        listOfNotNull(state.heading, state.artist).joinToString(" · "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                    )
                    OutlinedTextField(
                        text,
                        ::typed,
                        Modifier.fillMaxWidth().testTag(OWN_TEXT_FIELD),
                        label = { Text(stringResource(R.string.own_text_field)) },
                        isError = facts.tooLong,
                        keyboardOptions =
                            KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        minLines = 8,
                        maxLines = 14,
                    )
                    AboutTheText(state, facts, nothingToPaste)
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val found = clipboard()?.takeIf { it.isNotBlank() }
                                if (found == null) nothingToPaste = true else typed(found)
                            }
                        },
                        Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    ) {
                        ButtonText(stringResource(R.string.own_text_clipboard))
                    }
                }
            }
        }
        if (state != null) {
            Button(
                onClick = { onSave(text) },
                Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .heightIn(min = 56.dp)
                    .testTag(OWN_TEXT_SAVE),
                enabled = facts.canSave && !state.saving,
            ) {
                ButtonText(
                    stringResource(
                        if (facts.timed) R.string.own_text_save_timed else R.string.own_text_save,
                    ),
                )
            }
        }
    }
}

/** What is said below the field: the lines, what goes, and what went wrong. */
@Composable
private fun AboutTheText(state: OwnTextPageState, facts: OwnTextFacts, nothingToPaste: Boolean) {
    val colors = MaterialTheme.colorScheme
    val wrong =
        when {
            facts.tooLong -> R.string.own_text_too_long
            nothingToPaste -> R.string.own_text_clipboard_empty
            state.notKept -> R.string.own_text_not_kept
            else -> null
        }
    if (wrong != null) {
        Text(
            stringResource(wrong),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = colors.error,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
    val lines =
        listOfNotNull(
            when {
                facts.tooLong || facts.lines == 0 -> null
                facts.timed -> stringResource(R.string.own_text_with_times)
                else -> pluralStringResource(R.plurals.own_text_lines, facts.lines, facts.lines)
            },
            if (state.replaces) stringResource(R.string.own_text_replaces) else null,
            stringResource(R.string.own_text_private),
        )
    Text(
        lines.joinToString("\n"),
        color = colors.onSurfaceVariant,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
}

@Composable
private fun ButtonText(text: String) =
    Text(
        text,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight(650),
        textAlign = TextAlign.Center,
    )
