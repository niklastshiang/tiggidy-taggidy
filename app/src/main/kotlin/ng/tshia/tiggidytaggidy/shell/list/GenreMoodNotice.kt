package ng.tshia.tiggidytaggidy.shell.list

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R

/**
 * The notice after the update, as drawn in `release5/List.dc.html` (state `notice`): genre and mood
 * need a download of [bytes], with "Not now" and "Download" (SPEC-genre-mood 10). It is its own
 * card, not an amber requirement: a choice, not a lack.
 */
@Composable
internal fun GenreMoodNotice(
    bytes: Long,
    metered: Boolean,
    onNotNow: () -> Unit,
    onDownload: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val size = Formatter.formatShortFileSize(LocalContext.current, bytes)
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
            .fillMaxWidth()
            .background(colors.primaryContainer, RoundedCornerShape(32.dp))
            .padding(start = 20.dp, end = 16.dp, top = 20.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(44.dp).background(colors.primary, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_setup_genre_mood),
                    contentDescription = null,
                    Modifier.size(24.dp),
                    tint = colors.onPrimary,
                )
            }
            Text(
                stringResource(R.string.list_genre_mood_title),
                Modifier.weight(1f).semantics { heading() },
                color = colors.onPrimaryContainer,
                fontSize = 19.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight(720),
            )
        }
        Text(
            stringResource(
                if (metered) R.string.list_genre_mood_text_metered
                else R.string.list_genre_mood_text,
                size,
            ),
            color = colors.onPrimaryContainer,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onNotNow,
                Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 20.dp),
            ) {
                Text(
                    stringResource(R.string.list_not_now),
                    color = colors.onPrimaryContainer,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight(650),
                )
            }
            Button(
                onClick = onDownload,
                Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 24.dp),
            ) {
                Text(
                    stringResource(R.string.list_download),
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight(650),
                )
            }
        }
    }
}
