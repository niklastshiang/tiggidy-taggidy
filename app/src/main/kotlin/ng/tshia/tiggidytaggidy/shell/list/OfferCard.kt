package ng.tshia.tiggidytaggidy.shell.list

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A card above the songs that offers something, as drawn in `release5/List.dc.html` (state
 * `notice`): what it is, and the two answers. It is a choice, not a lack, so it is not amber.
 */
@Composable
internal fun OfferCard(
    @DrawableRes icon: Int,
    title: String,
    text: String,
    no: String,
    yes: String,
    onNo: () -> Unit,
    onYes: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
            .fillMaxWidth()
            .background(colors.primaryContainer, RoundedCornerShape(32.dp))
            .padding(start = 20.dp, end = 16.dp, top = 20.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(44.dp).background(colors.primary, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    Modifier.size(24.dp),
                    tint = colors.onPrimary,
                )
            }
            Text(
                title,
                Modifier.weight(1f).semantics { heading() },
                color = colors.onPrimaryContainer,
                fontSize = 19.sp,
                lineHeight = 25.sp,
                fontWeight = FontWeight(720),
            )
        }
        Text(
            text,
            color = colors.onPrimaryContainer,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
        // In large letters the second button goes below the first instead of being squeezed.
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onNo,
                Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 20.dp),
            ) {
                Text(
                    no,
                    color = colors.onPrimaryContainer,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight(650),
                )
            }
            Button(
                onClick = onYes,
                Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 24.dp),
            ) {
                Text(
                    yes,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight(650),
                )
            }
        }
    }
}
