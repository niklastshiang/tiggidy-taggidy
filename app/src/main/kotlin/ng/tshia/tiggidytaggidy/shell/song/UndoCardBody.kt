package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.ChangeItem
import ng.tshia.tiggidytaggidy.library.ChangeValue
import ng.tshia.tiggidytaggidy.shell.parts.CardBody
import ng.tshia.tiggidytaggidy.shell.parts.CardItem
import ng.tshia.tiggidytaggidy.shell.parts.CardSide
import ng.tshia.tiggidytaggidy.shell.parts.UndoCardState
import ng.tshia.tiggidytaggidy.shell.parts.UndoCardTexts
import ng.tshia.tiggidytaggidy.shell.parts.asLabel
import ng.tshia.tiggidytaggidy.shell.parts.screenLocale

/**
 * What the newest step changed, from its record (SPEC-changes-shown 3, 5, 7, 8): one block per item
 * with "Before" and "After", or the one sentence of a step without details; then the line about the
 * older steps and the line for a file that may have changed. It only shows; nothing here writes or
 * starts anything.
 */
@Composable
internal fun UndoCardBody(card: UndoCardState) {
    val res = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (val body = card.body) {
            is CardBody.Items -> body.items.forEach { ItemBlock(it) }
            else ->
                UndoCardTexts.note(res, body)?.let {
                    Text(it, color = colors.onSurface, fontSize = 15.sp, lineHeight = 21.sp)
                }
        }
        card.earlier?.let {
            Text(
                UndoCardTexts.earlier(res, it, undoDate(it.oldestAt)),
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
        if (card.maybeChanged) {
            Text(
                UndoCardTexts.maybeChanged(res),
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun ItemBlock(item: CardItem) {
    val res = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            asLabel(stringResource(item.name), screenLocale),
            color = colors.onSurfaceVariant,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight(550),
        )
        if (item.item == ChangeItem.COVER) {
            Covers(item)
        } else {
            for (line in UndoCardTexts.lines(res, item)) {
                Text(line, color = colors.onSurface, fontSize = 15.sp, lineHeight = 21.sp)
            }
        }
    }
}

/**
 * A cover: the two small pictures from the record with their sizes, one under the other at a large
 * font.
 */
@Composable
private fun Covers(item: CardItem) {
    val colors = MaterialTheme.colorScheme
    // At a large font the captions no longer fit side by side: the pictures then stand one above
    // the other, as the suggestions' do.
    val stacked = LocalDensity.current.fontScale > 1.3f
    val before: @Composable () -> Unit = { CoverCell(item.before, before = true) }
    val after: @Composable () -> Unit = { CoverCell(item.after, before = false) }
    // A before side that was not read has no picture and no arrow: it is not guessed.
    val hasBefore = item.before != CardSide.NotRead
    if (stacked) {
        Column(
            Modifier.padding(top = 4.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (hasBefore) {
                before()
                Icon(
                    painterResource(R.drawable.ic_line_changes),
                    contentDescription = null,
                    Modifier.size(18.dp).rotate(90f),
                    tint = colors.onSurfaceVariant,
                )
            }
            after()
        }
    } else {
        Row(
            Modifier.padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (hasBefore) {
                before()
                Icon(
                    painterResource(R.drawable.ic_line_changes),
                    contentDescription = null,
                    Modifier.padding(top = 19.dp).size(18.dp),
                    tint = colors.onSurfaceVariant,
                )
            }
            after()
        }
    }
}

@Composable
private fun CoverCell(side: CardSide, before: Boolean) {
    val res = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val caption = UndoCardTexts.coverCaption(res, before)
    val words = UndoCardTexts.side(res, ChangeItem.COVER, side)
    val thumb = ((side as? CardSide.Value)?.value as? ChangeValue.Picture)?.thumb
    val picture = remember(thumb) { thumbnailOf(thumb) }
    Column(horizontalAlignment = Alignment.Start) {
        Box(
            Modifier.size(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceContainerHigh)
                .semantics { contentDescription = "$caption, $words" },
        ) {
            picture?.let {
                Image(it, null, Modifier.size(56.dp), contentScale = ContentScale.Crop)
            }
        }
        Text(
            words,
            Modifier.semantics { hideFromAccessibility() },
            color = colors.onSurfaceVariant,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontStyle = if (side == CardSide.Empty) FontStyle.Italic else FontStyle.Normal,
        )
    }
}

/** The small JPEG of a record, or null for none or one the platform cannot decode. */
private fun thumbnailOf(thumb: String?): ImageBitmap? = thumb?.let {
    try {
        val bytes = Base64.decode(it, Base64.NO_WRAP)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (_: IllegalArgumentException) {
        null
    }
}
