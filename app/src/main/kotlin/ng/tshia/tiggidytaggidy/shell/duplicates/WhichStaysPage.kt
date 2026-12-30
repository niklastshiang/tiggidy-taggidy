package ng.tshia.tiggidytaggidy.shell.duplicates

import android.net.Uri
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.list.ThumbnailLoader
import ng.tshia.tiggidytaggidy.shell.list.currentLocale
import ng.tshia.tiggidytaggidy.shell.list.formatter
import ng.tshia.tiggidytaggidy.shell.log.SmallCover
import ng.tshia.tiggidytaggidy.shell.parts.ScreenTop
import ng.tshia.tiggidytaggidy.shell.settings.LARGE
import ng.tshia.tiggidytaggidy.shell.settings.PageTitleSteps
import ng.tshia.tiggidytaggidy.shell.song.formatDuration
import ng.tshia.tiggidytaggidy.shell.song.label
import ng.tshia.tiggidytaggidy.shell.song.qualityLine
import ng.tshia.tiggidytaggidy.shell.song.text
import ng.tshia.tiggidytaggidy.shell.song.word

/**
 * The files of one song side by side (SPEC-duplicates 14; `docs/drawings/release12/`): the owner
 * chooses the one that stays ([onKeep]), or keeps them all ([onKeepAll]). Without a recommendation
 * nothing is chosen at first. [note]: why the last tap did nothing.
 */
@Composable
fun WhichStaysPage(
    set: DuplicateSet,
    note: DuplicatesNote?,
    thumbnails: ThumbnailLoader,
    onBack: () -> Unit,
    onKeepAll: () -> Unit,
    onKeep: (Uri) -> Unit,
) {
    var tapped by rememberSaveable { mutableStateOf<String?>(null) }
    val chosen = set.files.firstOrNull { it.uri.toString() == tapped }?.uri ?: set.recommended
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().selectableGroup(),
            contentPadding = PaddingValues(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                ScreenTop(stringResource(R.string.duplicates_which), onBack, PageTitleSteps)
                SongHead(set.files.first(), thumbnails)
            }
            note?.let { item { Failed(it) } }
            items(set.files, { it.uri.toString() }) { file ->
                FileCard(file, file.uri == chosen, file.uri == set.recommended) {
                    tapped = file.uri.toString()
                }
            }
            item { Hint(set.hint()) }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val big = Modifier.weight(1f).heightIn(min = 56.dp)
            val all =
                if (set.files.size == 2) R.string.duplicates_keep_both
                else R.string.duplicates_keep_all
            OutlinedButton(onKeepAll, big) {
                Text(stringResource(all), fontSize = 15.sp, fontWeight = FontWeight(650))
            }
            Button({ chosen?.let(onKeep) }, big, enabled = chosen != null) {
                Text(
                    stringResource(R.string.duplicates_keep_one),
                    fontSize = 15.sp,
                    fontWeight = FontWeight(650),
                )
            }
        }
    }
}

/** What the comparison rests on, below the files. */
@StringRes
private fun DuplicateSet.hint(): Int =
    when {
        !soundCompared -> R.string.duplicates_hint_by_name
        otherAlbums -> R.string.duplicates_albums_hint
        else -> R.string.duplicates_hint
    }

@Composable
private fun SongHead(file: DuplicateFile, thumbnails: ThumbnailLoader) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SmallCover(file.song.thumbnail, thumbnails, size = 72.dp)
        Column(Modifier.weight(1f)) {
            Text(
                file.title,
                Modifier.semantics { heading() },
                color = colors.onSurface,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight(700),
            )
            val artist =
                file.song.artist?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.row_unknown_artist)
            Text(
                "$artist · ${formatDuration(file.song.durationMs.toLong())}",
                color = colors.onSurfaceVariant,
                fontSize = 15.sp,
                lineHeight = 21.sp,
            )
        }
    }
}

@Composable
private fun Failed(note: DuplicatesNote) {
    Text(
        stringResource(
            when (note) {
                DuplicatesNote.CHANGED -> R.string.duplicates_changed
                DuplicatesNote.FAILED -> R.string.duplicates_failed
            },
        ),
        Modifier.padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )
}

@Composable
private fun FileCard(
    file: DuplicateFile,
    chosen: Boolean,
    recommended: Boolean,
    onChoose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    Row(
        Modifier.fillMaxWidth()
            .clip(shape)
            .background(if (chosen) colors.primaryContainer else colors.surfaceContainer)
            .then(if (chosen) Modifier.border(2.dp, colors.primary, shape) else Modifier)
            .selectable(chosen, role = Role.RadioButton, onClick = onChoose)
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(chosen, onClick = null, Modifier.padding(top = 2.dp))
        Column(Modifier.weight(1f)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    qualityLine(file.song).text(),
                    color = colors.onSurface,
                    fontSize = 17.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight(650),
                )
                if (recommended) Recommended()
            }
            Text(
                file.path,
                Modifier.padding(bottom = 8.dp),
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            Facts(file)
        }
    }
}

@Composable
private fun Recommended() {
    val colors = MaterialTheme.colorScheme
    Text(
        stringResource(R.string.duplicates_recommended),
        Modifier.background(colors.primary, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 3.dp),
        color = colors.onPrimary,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight(700),
    )
}

@Composable
private fun Facts(file: DuplicateFile) {
    val song = file.song
    Fact(
        R.string.duplicates_quality,
        when {
            file.awaitsMeasuring -> stringResource(R.string.song_quality_not_measured)
            file.damaged -> stringResource(R.string.song_quality_damaged)
            else -> file.light.word()
        },
    )
    val size = Formatter.formatShortFileSize(LocalContext.current, song.stamp.size)
    Fact(R.string.duplicates_size, size)
    song.album?.takeIf { it.isNotBlank() }?.let { Fact(R.string.duplicates_album, it) }
    Fact(
        R.string.duplicates_lyrics,
        stringResource(
            when (song.lyrics) {
                LyricsStatus.SYNCED -> R.string.song_sugg_lyrics_synced
                LyricsStatus.PLAIN -> R.string.song_sugg_lyrics_plain
                LyricsStatus.INSTRUMENTAL -> R.string.song_lyrics_instrumental
                LyricsStatus.NONE -> R.string.song_lyrics_none
            },
        ),
    )
    Fact(R.string.duplicates_bar, stringResource(R.string.song_bar_count, file.items, file.bar))
    val since = Instant.ofEpochSecond(song.dateAdded).atZone(ZoneId.systemDefault())
    Fact(R.string.duplicates_since, since.format(formatter("dMMMy", currentLocale())))
}

@Composable
private fun Fact(@StringRes name: Int, value: String) {
    val whole = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
    // Large letters leave a name like "Songtext" no room beside its value.
    if (LocalDensity.current.fontScale > LARGE) {
        Column(whole) {
            FactName(name)
            FactValue(value)
        }
    } else {
        Row(whole, Arrangement.spacedBy(10.dp)) {
            FactName(name, Modifier.weight(NAME_SHARE))
            FactValue(value, Modifier.weight(1f - NAME_SHARE))
        }
    }
}

@Composable
private fun FactName(@StringRes name: Int, modifier: Modifier = Modifier) =
    Text(
        stringResource(name),
        modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    )

@Composable
private fun FactValue(value: String, modifier: Modifier = Modifier) =
    Text(
        value,
        modifier,
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    )

/** The question before files go to the trash (SPEC-duplicates 16): it names each. */
@Composable
internal fun TrashDialog(question: TrashQuestion, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val count = question.go.size
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(onConfirm, Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.duplicates_trash), fontWeight = FontWeight(650))
            }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.list_cancel))
            }
        },
        title = {
            val one = question.go.singleOrNull()
            Text(
                if (one != null) {
                    stringResource(R.string.duplicates_trash_one, one.song.file.codec.label())
                } else {
                    pluralStringResource(R.plurals.duplicates_trash_files, count, count)
                },
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val paths = question.go.joinToString(", ") { it.path }
                Text(pluralStringResource(R.plurals.duplicates_trash_text, count, paths))
                Text(stringResource(R.string.duplicates_trash_playlists))
            }
        },
    )
}

private const val NAME_SHARE = 0.32f
