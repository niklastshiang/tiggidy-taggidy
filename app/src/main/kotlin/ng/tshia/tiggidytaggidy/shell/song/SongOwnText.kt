package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.cleanup.why
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.parts.MainButton

/** What the song view offers for a text of the owner's own (SPEC-own-lyrics 1 and 9). */
class OwnTextOffer(
    /** Opens the page to paste or change the text. */
    val open: () -> Unit,
    /** "Save without times". */
    val keep: () -> Unit,
    /** True while [keep] is on its way. */
    val keeping: Boolean = false,
    /** What became of the last [keep]; null before the first. */
    val kept: WriteResult? = null,
)

/** True while the phone could not do anything with the owner's text and he is asked about it. */
private val SongState.ownTextFailed: Boolean
    get() = lyrics.line is LyricsLine.OwnMisfit || lyrics.line is LyricsLine.OwnCannot

/**
 * Whether the lyrics card offers to paste a text: the song has no lyrics, and nothing that could
 * bring some is still to come (SPEC-own-lyrics 1).
 */
internal val SongState.offersPasting: Boolean
    get() =
        writable &&
            (lyrics.kind == LyricsStatus.NONE || lyrics.kind == LyricsStatus.INSTRUMENTAL) &&
            when (lyrics.line) {
                null,
                LyricsLine.Failed,
                LyricsLine.TakenBack,
                is LyricsLine.NothingFound -> true
                LyricsLine.Queued,
                LyricsLine.WaitingForAlignment,
                LyricsLine.OwnWaiting,
                LyricsLine.OwnMisfit,
                LyricsLine.OwnCannot -> false
            }

/** Whether the menu offers it: every other song the app can write (SPEC-own-lyrics 1). */
internal val SongState.offersReplacing: Boolean
    get() = writable && !offersPasting && !ownTextFailed

/**
 * The lyrics card's part for the owner's own text: the offer to paste one, what a text that waits
 * needs, and, for one the phone could not time, why and what he can do.
 */
@Composable
internal fun OwnTextPart(state: SongState, offer: OwnTextOffer, beingAligned: Boolean) {
    val colors = MaterialTheme.colorScheme
    val line = state.lyrics.line
    if (state.offersPasting) {
        Said(stringResource(R.string.own_text_offer), colors.onPrimaryContainer)
        MainButton(
            stringResource(R.string.own_text_title),
            offer.open,
            Modifier.testTag(SONG_OWN_TEXT),
        )
    } else if (line == LyricsLine.OwnWaiting && !beingAligned) {
        Said(stringResource(R.string.own_text_waiting_hint), colors.onPrimaryContainer)
    } else if (state.ownTextFailed) {
        Said(
            stringResource(
                if (line == LyricsLine.OwnMisfit) R.string.own_text_misfit_hint
                else R.string.own_text_cannot_hint,
            ),
            colors.onPrimaryContainer,
        )
        if (offer.kept != null && offer.kept != WriteResult.WRITTEN) {
            Said(
                stringResource(R.string.own_text_keep_not, stringResource(offer.kept.why)),
                colors.error,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MainButton(
                stringResource(R.string.own_text_change),
                offer.open,
                Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                offer.keep,
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                enabled = !offer.keeping,
                colors =
                    ButtonDefaults.outlinedButtonColors(contentColor = colors.onPrimaryContainer),
                border = BorderStroke(1.dp, colors.onPrimaryContainer),
            ) {
                Text(
                    stringResource(R.string.own_text_keep),
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight(650),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun Said(text: String, color: Color, modifier: Modifier = Modifier) =
    Text(text, modifier, color = color, fontSize = 15.sp, lineHeight = 21.sp)

/** The test tag of the way to the page for the owner's own text, in the card and in the menu. */
internal const val SONG_OWN_TEXT = "song-own-text"
