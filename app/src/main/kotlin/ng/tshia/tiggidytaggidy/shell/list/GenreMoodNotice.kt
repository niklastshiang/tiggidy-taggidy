package ng.tshia.tiggidytaggidy.shell.list

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
    val size = Formatter.formatShortFileSize(LocalContext.current, bytes)
    OfferCard(
        R.drawable.ic_setup_genre_mood,
        stringResource(R.string.list_genre_mood_title),
        stringResource(
            if (metered) R.string.list_genre_mood_text_metered else R.string.list_genre_mood_text,
            size,
        ),
        no = stringResource(R.string.list_not_now),
        yes = stringResource(R.string.list_download),
        onNo = onNotNow,
        onYes = onDownload,
    )
}
