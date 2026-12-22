package ng.tshia.tiggidytaggidy.shell.status

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.NameAndLine
import ng.tshia.tiggidytaggidy.shell.parts.Section
import ng.tshia.tiggidytaggidy.shell.settings.ModelRow
import ng.tshia.tiggidytaggidy.shell.settings.line
import ng.tshia.tiggidytaggidy.shell.settings.nameRes

/** The tag of the section's column, for tests. */
const val STATUS_DETAILS_TAG = "status-details"

/**
 * The settings' section "What the app is doing" (SPEC-status 14): read-only blocks of lines, then
 * the [models]' states. [now] is the clock of "next in about".
 */
@Composable
fun StatusDetailsSection(
    details: StatusDetails,
    models: List<ModelRow>,
    modifier: Modifier = Modifier,
    now: Long = System.currentTimeMillis(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val groups =
        remember(details, now, resources) {
            detailGroups(resources, details, now) {
                DateUtils.formatDateTime(
                    context,
                    it,
                    DateUtils.FORMAT_SHOW_DATE or
                        DateUtils.FORMAT_SHOW_TIME or
                        DateUtils.FORMAT_ABBREV_MONTH or
                        DateUtils.FORMAT_NO_YEAR,
                )
            }
        }
    Column(modifier.testTag(STATUS_DETAILS_TAG)) {
        Section(R.string.settings_status_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (group in groups) {
                DetailBlock(group.title) {
                    for (line in group.lines) DetailLineView(line)
                }
            }
            if (models.isNotEmpty()) {
                DetailBlock(stringResource(R.string.status_details_models)) {
                    for (row in models) {
                        NameAndLine(stringResource(row.group.nameRes), row.line())
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailBlock(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            title,
            Modifier.padding(start = 8.dp, end = 8.dp, bottom = 4.dp).semantics { heading() },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Column(
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(28.dp))
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun DetailLineView(line: DetailLine) {
    if (line.value.isEmpty()) {
        Text(line.label, fontSize = 16.sp, lineHeight = 22.sp)
    } else {
        NameAndLine(line.label, line.value)
    }
}
