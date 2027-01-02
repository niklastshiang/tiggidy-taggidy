package ng.tshia.tiggidytaggidy.shell.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** The corners of the tab [index] of [count]: round at the ends of the row, small between two. */
private fun tabShape(index: Int, count: Int, chosen: Boolean): RoundedCornerShape {
    fun corner(end: Boolean): Dp = if (chosen || end) 24.dp else 8.dp
    val start = corner(index == 0)
    val end = corner(index == count - 1)
    return RoundedCornerShape(start, end, end, start)
}

/**
 * One row of tabs, [names] long; it scrolls when they do not fit. A tap chooses by index and brings
 * a tab that is cut off at the edge into view.
 */
@Composable
fun TextTabs(
    names: List<String>,
    chosen: Int,
    onChoose: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        names.forEachIndexed { index, name ->
            val here = index == chosen
            val place = remember { BringIntoViewRequester() }
            Box(
                Modifier.bringIntoViewRequester(place)
                    .clip(tabShape(index, names.size, here))
                    .background(if (here) colors.primary else colors.surfaceContainerHighest)
                    .selectable(here, role = Role.Tab) {
                        onChoose(index)
                        scope.launch { place.bringIntoView() }
                    }
                    .heightIn(min = 48.dp)
                    .widthIn(min = 88.dp)
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    name,
                    color = if (here) colors.onPrimary else colors.onSurface,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight(650),
                    maxLines = 1,
                )
            }
        }
    }
}
