package ng.tshia.tiggidytaggidy.shell.wrapup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R

/** The tag of the card that leads to the pages, for tests. */
const val WRAP_UP_CARD_TAG = "wrap-up-card"

/** A card for the Wrap-Up [up]; [onLater] null: it cannot be put off. */
class WrapUpOffer(val up: WrapUp, val onOpen: () -> Unit, val onLater: (() -> Unit)? = null)

/**
 * The way to the pages, in the log and from 21 June to 5 July above the songs (SPEC-wrap-up 13,
 * 14).
 */
@Composable
internal fun WrapUpCard(offer: WrapUpOffer) {
    val up = offer.up
    val words = rememberWrapWords()
    val songs = pluralStringResource(R.plurals.wrap_new_songs, up.songs, up.songs)
    val improvements =
        pluralStringResource(R.plurals.wrap_improvements, up.improvements, up.improvements)
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(32.dp))
            .background(CardGround)
            .testTag(WRAP_UP_CARD_TAG)
            .padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 8.dp),
    ) {
        Text(
            if (up.span.finished) stringResource(R.string.wrap_card_here, "${up.span.year}")
            else stringResource(R.string.wrap_card_soon, words.day(up.span.day)),
            Modifier.padding(end = 8.dp),
            color = CardInk,
            fontSize = 18.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight(680),
        )
        Text(
            if (up.span.finished) "$songs · $improvements"
            else stringResource(R.string.wrap_card_soon_text, songs, improvements),
            Modifier.padding(top = 2.dp, end = 8.dp),
            color = CardInk,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            offer.onLater?.let { CardButton(stringResource(R.string.wrap_card_later), it) }
            CardButton(
                stringResource(
                    if (up.span.finished) R.string.wrap_card_look else R.string.wrap_card_soon_look,
                ),
                offer.onOpen,
            )
        }
    }
}

@Composable
private fun CardButton(text: String, onClick: () -> Unit) =
    TextButton(onClick, colors = ButtonDefaults.textButtonColors(contentColor = CardInk)) {
        Text(text, fontSize = 15.sp, fontWeight = FontWeight(700))
    }

private val CardInk = Color(0xFF1C0633)
private val CardGround =
    Brush.linearGradient(listOf(Color(0xFFFFE07A), Color(0xFFFF9EC7), Color(0xFFA9B8FF)))
