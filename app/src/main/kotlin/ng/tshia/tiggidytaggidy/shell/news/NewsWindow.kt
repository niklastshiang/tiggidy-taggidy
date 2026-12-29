package ng.tshia.tiggidytaggidy.shell.news

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R

/**
 * The news window while [controller] has one: drawn in front of whatever screen is there (a
 * dialog), closed by the button, Back or a tap beside it, all the same way (SPEC-whats-new 7).
 */
@Composable
fun NewsRoute(controller: NewsController) {
    val window by controller.shown.collectAsState()
    window?.let { NewsDialog(it, onClose = controller::close) }
}

/**
 * The window as a dialog. The tick is kept here until the window is closed; [onClose] gets it as it
 * stands. An `AlertDialog` and not the drawing's bottom sheet (SPEC-whats-new, "As built").
 */
@Composable
fun NewsDialog(window: NewsWindow, onClose: (tick: Boolean) -> Unit) {
    var tick by rememberSaveable { mutableStateOf(window.tick) }
    AlertDialog(
        onDismissRequest = { onClose(tick) },
        confirmButton = {
            Button(
                onClick = { onClose(tick) },
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(
                    stringResource(R.string.news_close),
                    fontSize = 17.sp,
                    fontWeight = FontWeight(650),
                )
            }
        },
        text = { NewsBody(window.entries, tick, onTick = { tick = it }) },
    )
}

/**
 * What the window holds: the entries, newest first, in one scroll, and under the scroll the tick,
 * so that it is always in reach. Drawn alone by the picture tests.
 */
@Composable
fun NewsBody(entries: List<NewsEntry>, tick: Boolean, onTick: (Boolean) -> Unit) {
    Column {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            entries.forEach { NewsEntryView(it) }
        }
        Row(
            Modifier.fillMaxWidth()
                .padding(top = 12.dp)
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(28.dp))
                .toggleable(value = tick, role = Role.Checkbox, onValueChange = onTick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Checkbox(checked = tick, onCheckedChange = null, Modifier.padding(12.dp))
            Text(stringResource(R.string.news_tick), fontSize = 15.sp, lineHeight = 21.sp)
        }
    }
}

/** One release: "New in version N", its catcher as a heading, and its points. */
@Composable
private fun NewsEntryView(entry: NewsEntry) {
    val colors = MaterialTheme.colorScheme
    Column {
        Text(
            stringResource(R.string.news_label, entry.release.toString()),
            color = colors.onSurfaceVariant,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight(650),
        )
        Text(
            stringResource(entry.catcher),
            Modifier.padding(top = 2.dp).semantics { heading() },
            color = colors.primary,
            fontSize = 26.sp,
            lineHeight = 31.sp,
            fontWeight = FontWeight(800),
        )
        Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            entry.points.forEach { point ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(
                        Modifier.size(44.dp)
                            .background(colors.primaryContainer, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(point.icon),
                            contentDescription = null,
                            Modifier.size(24.dp),
                            tint = colors.onPrimaryContainer,
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(point.title),
                            fontSize = 17.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight(650),
                        )
                        Text(
                            stringResource(point.text),
                            color = colors.onSurfaceVariant,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The dialog's own surface, for the picture tests that draw [NewsBody] and the button without a
 * window.
 */
@Composable
fun NewsPanel(
    entries: List<NewsEntry>,
    tick: Boolean,
    onTick: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        shape = AlertDialogDefaults.shape,
        color = AlertDialogDefaults.containerColor,
        tonalElevation = AlertDialogDefaults.TonalElevation,
    ) {
        Column(Modifier.padding(24.dp)) {
            Box(Modifier.weight(1f, fill = false)) { NewsBody(entries, tick, onTick) }
            Button(
                onClick = onClose,
                Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 56.dp),
            ) {
                Text(
                    stringResource(R.string.news_close),
                    fontSize = 17.sp,
                    fontWeight = FontWeight(650),
                )
            }
        }
    }
}
