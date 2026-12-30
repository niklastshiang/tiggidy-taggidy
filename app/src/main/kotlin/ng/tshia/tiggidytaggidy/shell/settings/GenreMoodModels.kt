package ng.tshia.tiggidytaggidy.shell.settings

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.Section
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape

/**
 * The section "Genre and mood models" as drawn in `release5/Settings.dc.html` and
 * `SettingsConsent.dc.html` (SPEC-genre-mood 10): a row for each model, the licence sentence, and
 * "Delete models" while a file is on the disk. It has its own consent ([onDownload] is called at
 * once when [ModelSection.consented], else after the dialog) and its own delete; the lyrics' models
 * above are not touched. Nothing is drawn without rows.
 */
@Composable
internal fun GenreMoodModels(
    section: ModelSection,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    metered: Boolean = false,
) {
    if (section.rows.isEmpty()) return
    var asking by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    Section(R.string.settings_genre_mood_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        section.rows.forEachIndexed { index, row ->
            ModelRowView(
                row,
                onDownload = { if (section.consented) onDownload() else asking = true },
                offersDownload =
                    row.condition == ModelCondition.Missing ||
                        row.condition is ModelCondition.Failed,
                shape = segmentedShape(index, section.rows.size),
            )
        }
    }
    Text(
        stringResource(R.string.settings_gm_licence),
        Modifier.padding(start = 8.dp, end = 8.dp, top = 10.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
    if (section.onDisk) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(
                onClick = { deleting = true },
                Modifier.padding(end = 4.dp).heightIn(min = 48.dp),
            ) {
                Text(
                    stringResource(R.string.settings_model_delete),
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 14.sp,
                    fontWeight = FontWeight(650),
                )
            }
        }
    }
    val size = Formatter.formatShortFileSize(LocalContext.current, section.bytes)
    if (asking) {
        ConsentDialog(
            size,
            metered,
            onConfirm = {
                asking = false
                onDownload()
            },
            onDismiss = { asking = false },
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleting = false
                        onDelete()
                    },
                ) {
                    Text(
                        stringResource(R.string.settings_delete_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = false }) {
                    Text(stringResource(R.string.list_cancel))
                }
            },
            title = { Text(stringResource(R.string.settings_gm_delete_title)) },
            text = { Text(stringResource(R.string.settings_gm_delete_text, size)) },
        )
    }
}

/**
 * The consent before the download, its own for this group: what it is for, the size, where the
 * models come from and their licence, and the network they wait for. An `AlertDialog` rather than
 * the drawing's sheet, because `ModalBottomSheet` is experimental (as in `MarksDialog`).
 */
@Composable
private fun ConsentDialog(
    size: String,
    metered: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.list_download)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.list_cancel)) }
        },
        title = { Text(stringResource(R.string.settings_gm_consent_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_gm_consent_text))
                Column(
                    Modifier.fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceContainer,
                            RoundedCornerShape(20.dp),
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Fact(R.string.settings_gm_consent_size, size)
                    Fact(
                        R.string.settings_gm_consent_from,
                        stringResource(R.string.settings_gm_consent_from_value),
                    )
                    Fact(
                        R.string.settings_gm_consent_licence,
                        stringResource(R.string.settings_gm_consent_licence_value),
                    )
                }
                Text(
                    stringResource(
                        if (metered) R.string.settings_gm_consent_metered
                        else R.string.settings_gm_consent_wifi,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            }
        },
    )
}

/** A label with its value under it. */
@Composable
private fun Fact(label: Int, value: String) {
    Column {
        Text(
            stringResource(label),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(value, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight(550))
    }
}
