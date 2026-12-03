package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.shell.MarksDialog
import ng.tshia.tiggidytaggidy.shell.list.Strip

/**
 * A song as drawn in `docs/drawings/Song.dc.html`: the cover as large as the width allows with the
 * back button on it, title and artist, the strip of the bar with its line, then the tags, the
 * lyrics and the quality as cards. Stateless apart from which parts are unfolded: [cover] is the
 * decoded cover (null: the plain tile), [onRetry] is Retry of the lyrics card.
 */
@Composable
fun SongScreen(
    state: SongState,
    cover: ImageBitmap?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    undoResult: TakeBackResult? = null,
    onTakeBack: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    var explaining by remember { mutableStateOf(false) }
    if (explaining) MarksDialog(state.heading, state.marks) { explaining = false }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).background(colors.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (cover != null) {
                Image(
                    cover,
                    contentDescription = null,
                    Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Icon(
                    painterResource(R.drawable.ic_setup_music),
                    contentDescription = null,
                    Modifier.size(96.dp),
                    tint = colors.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onBack,
                Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 8.dp).size(48.dp),
                colors = IconButtonDefaults.iconButtonColors(containerColor = colors.background),
            ) {
                Icon(
                    painterResource(R.drawable.ic_back),
                    contentDescription = stringResource(R.string.song_back),
                    tint = colors.onBackground,
                )
            }
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp)) {
            Text(
                state.heading,
                Modifier.semantics { heading() },
                fontSize = 32.sp,
                lineHeight = 38.sp,
                fontWeight = FontWeight(680),
                letterSpacing = (-0.4).sp,
            )
            Text(
                state.tags.artist?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.row_unknown_artist),
                color = colors.onSurfaceVariant,
                fontSize = 17.sp,
                lineHeight = 24.sp,
            )
        }
        val summary = barSummary(state.marks)
        Column(
            Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp)
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(
                    onClickLabel = stringResource(R.string.marks_title),
                    role = Role.Button,
                ) {
                    explaining = true
                }
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Strip(state.marks, height = 9.dp, gap = 4.dp, description = summary)
            Text(
                summary,
                Modifier.padding(top = 6.dp),
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
        TagsCard(state)
        LyricsCard(state, onRetry)
        UndoCard(state.undoWrittenAt, undoResult, onTakeBack)
        QualityCard(state.quality)
        Spacer(Modifier.height(16.dp))
    }
}
