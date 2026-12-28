package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.loudness.gainText
import ng.tshia.tiggidytaggidy.loudness.suggestedGain
import ng.tshia.tiggidytaggidy.shell.label
import ng.tshia.tiggidytaggidy.shell.owner.WayBack

/** The test tag of the card "Declined by you". */
const val DECLINED_CARD = "declined-card"

/** The test tag of the note under the card's lines. */
const val DECLINED_NOTE = "declined-note"

/** The test tag of the button "Suggest it after all" of [item]'s line. */
fun declinedBackTag(item: SuggestionItem, value: String? = null) =
    "declined-back-${item.name}" + (value?.let { "-$it" } ?: "")

/**
 * The card "Declined by you" (SPEC-standings 8): one line for every declined [items], each with the
 * button "Suggest it after all", and the [note] of the last tap. Nothing is drawn without a line
 * and without a note. The buttons wait while a tap is [working]; the tap writes no file.
 */
@Composable
internal fun DeclinedCard(
    items: List<DeclinedItem>,
    note: WayBack?,
    working: Boolean,
    onBack: (DeclinedItem) -> Unit,
) {
    if (items.isEmpty() && note == null) return
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)
            .fillMaxWidth()
            .background(colors.surfaceContainer, RoundedCornerShape(28.dp))
            .padding(start = 20.dp, end = 18.dp, top = 18.dp, bottom = 18.dp)
            .testTag(DECLINED_CARD),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.song_declined_title),
            Modifier.semantics { heading() },
            color = colors.onSurfaceVariant,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight(550),
        )
        if (items.isNotEmpty()) {
            Text(
                stringResource(R.string.song_declined_text),
                color = colors.onSurfaceVariant,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
        for (declined in items) {
            val sentence = declined.item.inSentence()
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val shownValue = declined.shownValue()
                Text(
                    if (shownValue == null) declined.item.asLine()
                    else
                        stringResource(
                            R.string.song_declined_line,
                            declined.item.asLine(),
                            shownValue,
                        ),
                    color = colors.onSurface,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight(550),
                )
                val spoken = stringResource(R.string.song_declined_back_for, sentence)
                FilledTonalButton(
                    onClick = { onBack(declined) },
                    modifier =
                        Modifier.heightIn(min = 48.dp)
                            .testTag(declinedBackTag(declined.item, declined.value))
                            .semantics { contentDescription = spoken },
                    enabled = !working,
                ) {
                    Text(
                        stringResource(R.string.song_declined_back),
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight(650),
                    )
                }
            }
        }
        if (note != null) {
            Text(
                note.text(),
                Modifier.testTag(DECLINED_NOTE),
                color = if (note is WayBack.Done) colors.onSurface else colors.error,
                fontSize = 15.sp,
                lineHeight = 21.sp,
            )
        }
    }
}

/** What became of the tap, in a sentence. */
@Composable
internal fun WayBack.text(): String =
    when (this) {
        is WayBack.Done ->
            if (suggestionBack) {
                stringResource(R.string.song_declined_done_back)
            } else if (leftAlone) {
                stringResource(R.string.song_look_left_alone)
            } else {
                stringResource(
                    if (waitsForCharger) R.string.song_declined_done_charger
                    else R.string.song_declined_done,
                    item.inSentence(),
                )
            }
        WayBack.AlreadyGone -> stringResource(R.string.song_declined_gone)
        WayBack.Changed -> stringResource(R.string.song_declined_changed)
        WayBack.Gone -> stringResource(R.string.song_sugg_gone)
        WayBack.Busy -> stringResource(R.string.song_declined_busy)
        WayBack.NoRoom -> stringResource(R.string.song_sugg_no_room)
        WayBack.Failed -> stringResource(R.string.song_declined_failed)
    }

/** The item as the heading of its line: "Year", "Title and artist". */
@Composable
private fun SuggestionItem.asLine(): String =
    when (this) {
        SuggestionItem.NAME -> stringResource(R.string.song_sugg_item_title_and_artist)
        SuggestionItem.ALBUM -> BarItem.ALBUM.label()
        SuggestionItem.YEAR -> BarItem.YEAR.label()
        SuggestionItem.TRACK -> BarItem.TRACK_NUMBER.label()
        SuggestionItem.COVER -> BarItem.COVER.label()
        SuggestionItem.LYRICS -> stringResource(R.string.song_sugg_item_lyrics)
        SuggestionItem.GENRE -> stringResource(R.string.song_tag_genre)
        SuggestionItem.MOOD -> BarItem.MOOD.label()
        SuggestionItem.BPM -> BarItem.BPM.label()
        SuggestionItem.ALBUM_ARTIST -> BarItem.ALBUM_ARTIST.label()
        SuggestionItem.DISC -> BarItem.DISC_NUMBER.label()
        SuggestionItem.LOUDNESS -> BarItem.LOUDNESS.label()
    }

/**
 * The item inside a sentence, with its article and in the accusative: "the year" / "das Jahr", "den
 * Titel und den Interpreten". One string per item and language, so that no sentence takes a bare
 * noun (review fix F18).
 */
@Composable
private fun SuggestionItem.inSentence(): String =
    when (this) {
        SuggestionItem.NAME -> stringResource(R.string.song_declined_acc_name)
        SuggestionItem.ALBUM -> stringResource(R.string.song_declined_acc_album)
        SuggestionItem.YEAR -> stringResource(R.string.song_declined_acc_year)
        SuggestionItem.TRACK -> stringResource(R.string.song_declined_acc_track)
        SuggestionItem.COVER -> stringResource(R.string.song_declined_acc_cover)
        SuggestionItem.LYRICS -> stringResource(R.string.song_declined_acc_lyrics)
        SuggestionItem.GENRE -> stringResource(R.string.song_declined_acc_genre)
        SuggestionItem.MOOD -> stringResource(R.string.song_declined_acc_mood)
        SuggestionItem.BPM -> stringResource(R.string.song_declined_acc_bpm)
        SuggestionItem.ALBUM_ARTIST -> stringResource(R.string.song_declined_acc_album_artist)
        SuggestionItem.DISC -> stringResource(R.string.song_declined_acc_disc)
        SuggestionItem.LOUDNESS -> stringResource(R.string.song_declined_acc_loudness)
    }

/**
 * What was declined, as a short text to tell two noes of one item apart: the plain values (an
 * album, a year, a track number, a tempo, a loudness) and the genres or moods as one list; none for
 * a name, a cover and lyrics, whose value is a whole record or a picture's checksum and says
 * nothing to read.
 */
internal fun DeclinedItem.shownValue(): String? {
    val raw = value?.takeIf { it.isNotBlank() } ?: return null
    return when (item) {
        SuggestionItem.ALBUM,
        SuggestionItem.YEAR,
        SuggestionItem.TRACK,
        SuggestionItem.BPM,
        SuggestionItem.ALBUM_ARTIST,
        SuggestionItem.DISC -> raw
        SuggestionItem.LOUDNESS -> suggestedGain(raw)?.let { gainText(it.gain) }
        SuggestionItem.GENRE,
        SuggestionItem.MOOD ->
            try {
                val list = org.json.JSONArray(raw)
                List(list.length()) { list.getString(it) }
                    .joinToString("; ")
                    .takeIf { it.isNotBlank() }
            } catch (_: org.json.JSONException) {
                null
            }
        SuggestionItem.NAME,
        SuggestionItem.COVER,
        SuggestionItem.LYRICS -> null
    }
}
