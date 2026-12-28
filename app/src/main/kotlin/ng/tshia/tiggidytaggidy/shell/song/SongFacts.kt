package ng.tshia.tiggidytaggidy.shell.song

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.shell.theme.LocalTiggidyColors

/**
 * The card under the bar (drawing `release3/Song.dc.html`): how the song was recognised, and what
 * happened to its cover. A line that warns has the gap's colours. A song that was not recognised,
 * or not surely, can be assigned ([onAssign], SPEC-assign 1; null: not offered).
 */
@Composable
internal fun FactsCard(facts: List<SongFact>, onAssign: (() -> Unit)? = null) {
    Column(
        Modifier.padding(start = 12.dp, end = 12.dp, top = 20.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(28.dp))
            .padding(vertical = 6.dp),
    ) {
        for (fact in facts) {
            FactRow(fact)
            if (fact.isOpen && onAssign != null) {
                Button(
                    onAssign,
                    Modifier.padding(start = 68.dp, end = 18.dp, bottom = 10.dp)
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        stringResource(R.string.assign_title),
                        fontSize = 15.sp,
                        fontWeight = FontWeight(650),
                    )
                }
            }
        }
    }
}

@Composable
private fun FactRow(fact: SongFact) {
    val colors = MaterialTheme.colorScheme
    val tiggidy = LocalTiggidyColors.current
    val text = fact.text()
    val warns = fact.isOpen
    val (background, foreground) =
        if (warns) tiggidy.gapContainer to tiggidy.onGapContainer
        else colors.primaryContainer to colors.onPrimaryContainer
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(18.dp, 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        FactIcon(fact.icon, background, foreground)
        Column(Modifier.weight(1f)) {
            Text(text.first, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight(650))
            Text(
                text.second,
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
    }
}

/** The app does not know which song it is. */
private val SongFact.isOpen: Boolean
    get() = this is SongFact.NotRecognised || this is SongFact.Unsure

@Composable
private fun FactIcon(@DrawableRes icon: Int, background: Color, foreground: Color) {
    Box(Modifier.size(36.dp).background(background, CircleShape), Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = foreground)
    }
}

@get:DrawableRes
private val SongFact.icon: Int
    get() =
        when (this) {
            is SongFact.Recognised ->
                when (via) {
                    Via.TEXT -> R.drawable.ic_fact_tags
                    Via.FINGERPRINT -> R.drawable.ic_fact_sound
                    Via.BOTH -> R.drawable.ic_fact_both
                }
            SongFact.NotRecognised,
            is SongFact.Unsure -> R.drawable.ic_fact_none
            is SongFact.CoverReplaced,
            is SongFact.CoverFromAnother,
            is SongFact.CoverStandIn -> R.drawable.ic_fact_swap
        }

/** The fact's title and its line under it. */
@Composable
private fun SongFact.text(): Pair<String, String> =
    when (this) {
        is SongFact.Recognised -> {
            val title =
                when (via) {
                    Via.TEXT -> R.string.song_fact_by_tags
                    Via.FINGERPRINT -> R.string.song_fact_by_sound
                    Via.BOTH -> R.string.song_fact_by_both
                }
            val source =
                if (via == Via.FINGERPRINT) R.string.song_fact_acoustid
                else R.string.song_fact_musicbrainz
            val sub = stringResource(source, line)
            stringResource(title) to
                (tagSaid?.let { stringResource(R.string.song_fact_tag_said, sub, it) } ?: sub)
        }
        SongFact.NotRecognised ->
            stringResource(R.string.song_fact_not_recognised) to
                stringResource(R.string.song_fact_not_recognised_text)
        is SongFact.Unsure ->
            stringResource(R.string.song_fact_unsure) to
                stringResource(
                    when (why) {
                        UnsureWhy.SOUND_AND_TAGS_DIFFER -> R.string.song_fact_unsure_differ
                        UnsureWhy.ONLY_WITHOUT_VERSION -> R.string.song_fact_unsure_version
                        UnsureWhy.OTHER -> R.string.song_fact_unsure_other
                    },
                )
        is SongFact.CoverReplaced ->
            stringResource(R.string.song_fact_cover_replaced) to
                stringResource(R.string.song_fact_cover_replaced_text, was)
        is SongFact.CoverFromAnother ->
            stringResource(R.string.song_fact_cover_from, release) to
                stringResource(R.string.song_fact_cover_from_text)
        is SongFact.CoverStandIn ->
            stringResource(R.string.song_fact_cover_from, release) to
                stringResource(R.string.song_fact_cover_stand_in_text)
    }
