package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.segmentedCorners

/**
 * The line above the list, "<n> songs may have a wrong name" (SPEC-names 9; drawing
 * `release5/List.dc.html`): a tap shows those songs.
 */
@Composable
internal fun NamesLine(songs: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(colors.tertiaryContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_name),
            contentDescription = null,
            Modifier.size(22.dp),
            tint = colors.onTertiaryContainer,
        )
        Text(
            pluralStringResource(R.plurals.list_wrong_names, songs, songs),
            Modifier.weight(1f),
            color = colors.onTertiaryContainer,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight(600),
        )
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            Modifier.size(22.dp),
            tint = colors.onTertiaryContainer,
        )
    }
}

/**
 * The list while the line's filter is on: what is shown in place of the title, how to go on, and
 * only the songs that may have a wrong name, newest first.
 */
@Composable
internal fun WrongNamed(
    rows: List<SongRow>,
    thumbnails: ThumbnailLoader,
    onOpenSong: (Uri) -> Unit,
    onMarks: (SongRow) -> Unit,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.padding(start = 12.dp, end = 20.dp, top = 16.dp).heightIn(min = 64.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onClose,
            colors = IconButtonDefaults.iconButtonColors(containerColor = colors.surfaceContainer),
        ) {
            Icon(
                painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.list_wrong_names_close),
                tint = colors.onSurface,
            )
        }
        Text(
            stringResource(R.string.list_wrong_names_title),
            Modifier.weight(1f).semantics { heading() },
            color = colors.primary,
            fontSize = 28.sp,
            lineHeight = 34.sp,
            fontWeight = FontWeight(820),
        )
    }
    Text(
        stringResource(R.string.list_wrong_names_text),
        Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
        color = colors.onSurfaceVariant,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "count") {
            Text(
                pluralStringResource(R.plurals.group_count, rows.size, rows.size),
                Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 8.dp).semantics {
                    heading()
                },
                color = colors.onSurfaceVariant,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight(700),
            )
        }
        itemsIndexed(rows, key = { _, row -> row.uri.toString() }) { index, row ->
            Box {
                SongRowView(
                    row,
                    thumbnails,
                    onOpenSong,
                    onMarks,
                    segmentedCorners(index, rows.size, outer = 20.dp),
                )
            }
        }
        item(key = "end") { Spacer(Modifier.height(16.dp)) }
    }
}
