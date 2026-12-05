package ng.tshia.tiggidytaggidy.shell.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.index.ScanProgress
import ng.tshia.tiggidytaggidy.shell.parts.TiggidyLoading

/**
 * The first scan, drawn as `docs/drawings/Scan.dc.html`: "Reading songs", the count of songs read
 * and the total, a wavy progress bar and two texts. Stateless: [progress] comes from
 * `IndexScan.progress`; before the total is known the bar runs indeterminate.
 */
@Composable
fun ScanScreen(progress: ScanProgress, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(R.string.scan_progress, progress.done, progress.total)
    Column(
        modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            stringResource(R.string.scan_title),
            color = colors.primary,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight(650),
        )
        Row(Modifier.padding(top = 6.dp)) {
            Text(
                progress.done.toString(),
                Modifier.alignByBaseline(),
                fontSize = 88.sp,
                lineHeight = 92.sp,
                fontWeight = FontWeight(720),
                letterSpacing = (-2).sp,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(R.string.scan_of, progress.total),
                Modifier.alignByBaseline(),
                color = colors.onSurfaceVariant,
                fontSize = 24.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        if (progress.total > 0) {
            LinearWavyProgressIndicator(
                progress = { progress.done.toFloat() / progress.total },
                modifier =
                    Modifier.padding(top = 28.dp).fillMaxWidth().semantics {
                        contentDescription = description
                    },
                color = colors.primary,
                trackColor = colors.secondaryContainer,
            )
        } else {
            // Before the count is known the app waits without knowing how long
            // (SPEC-expressive-look, 6).
            TiggidyLoading(description, Modifier.padding(top = 28.dp))
        }
        Text(
            stringResource(R.string.scan_text),
            Modifier.padding(top = 28.dp),
            color = colors.onSurfaceVariant,
            fontSize = 17.sp,
            lineHeight = 25.sp,
        )
        Text(
            stringResource(R.string.scan_hint),
            Modifier.padding(top = 24.dp)
                .fillMaxWidth()
                .background(colors.surfaceContainer, RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}
