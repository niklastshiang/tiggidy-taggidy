package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.segmentedCorners
import ng.tshia.tiggidytaggidy.shell.settings.ListOrder

/**
 * The open search in place of the title and its buttons (`docs/drawings/release4/`). [focused] says
 * that the owner just opened it: it then takes the focus, which brings the keyboard; a field that
 * is merely drawn again does not.
 */
@Composable
internal fun SearchField(
    field: TextFieldState,
    focused: Boolean,
    onClose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val hint = stringResource(R.string.search_hint)
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { if (focused) focus.requestFocus() }
    Row(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp)
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .background(colors.surfaceContainerHigh, RoundedCornerShape(32.dp))
            .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_search),
            contentDescription = null,
            tint = colors.primary,
        )
        BasicTextField(
            state = field,
            modifier =
                Modifier.weight(1f).heightIn(min = 48.dp).focusRequester(focus).semantics {
                    contentDescription = hint
                },
            textStyle =
                TextStyle(
                    color = colors.onSurface,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight(600),
                ),
            keyboardOptions =
                KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
            onKeyboardAction = { focusManager.clearFocus() },
            lineLimits = TextFieldLineLimits.SingleLine,
            cursorBrush = SolidColor(colors.primary),
            decorator = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (field.text.isEmpty()) {
                        // The field itself says it, for a screen reader.
                        Text(
                            hint,
                            Modifier.clearAndSetSemantics {},
                            color = colors.onSurfaceVariant,
                            fontSize = 17.sp,
                            lineHeight = 24.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
            },
        )
        IconButton(onClick = onClose) {
            Icon(
                painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.search_close),
                tint = colors.onSurfaceVariant,
            )
        }
    }
}

/**
 * What the search found for [typed]: the number of [hits] above one list of them without groups
 * (SPEC-long-list 4). A changed text or [order] starts at the first hit again.
 */
@Composable
internal fun SearchHits(
    typed: String,
    hits: List<SongRow>,
    order: ListOrder,
    onlyMissing: Boolean,
    onlySuggestions: Boolean,
    thumbnails: ThumbnailLoader,
    onOpenSong: (Uri) -> Unit,
    onMarks: (SongRow) -> Unit,
) {
    if (hits.isEmpty()) {
        NoHit(typed, onlyMissing, onlySuggestions)
        return
    }
    Column(Modifier.fillMaxSize()) {
        Text(
            pluralStringResource(R.plurals.group_count, hits.size, hits.size),
            Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 10.dp).semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
            color = MaterialTheme.colorScheme.primary,
            fontSize = 18.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight(720),
        )
        key(typed, order) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = rememberLazyListState(),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                itemsIndexed(hits, key = { _, row -> row.uri.toString() }) { index, row ->
                    SongRowView(
                        row,
                        thumbnails,
                        onOpenSong,
                        onMarks,
                        segmentedCorners(index, hits.size, outer = 20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun NoHit(typed: String, onlyMissing: Boolean, onlySuggestions: Boolean) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 32.dp, end = 32.dp, top = 48.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Box(
            Modifier.size(132.dp)
                .rotate(NO_HIT_TILT)
                .background(colors.primaryContainer, RoundedCornerShape(46.dp)),
            Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_search),
                contentDescription = null,
                Modifier.size(60.dp),
                tint = colors.onPrimaryContainer,
            )
        }
        Text(
            stringResource(R.string.search_none, typed.trim()),
            Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight(720),
            textAlign = TextAlign.Center,
        )
        if (onlyMissing) {
            Text(
                stringResource(
                    R.string.search_none_filter,
                    stringResource(R.string.list_filter_short),
                ),
                color = colors.onSurfaceVariant,
                fontSize = 16.sp,
                lineHeight = 23.sp,
                textAlign = TextAlign.Center,
            )
        }
        if (onlySuggestions) {
            Text(
                stringResource(
                    R.string.search_none_suggestions,
                    stringResource(R.string.list_suggestions_short),
                ),
                color = colors.onSurfaceVariant,
                fontSize = 16.sp,
                lineHeight = 23.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private const val NO_HIT_TILT = -6f
