package ng.tshia.tiggidytaggidy.shell.news

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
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
import ng.tshia.tiggidytaggidy.shell.parts.AppButton
import ng.tshia.tiggidytaggidy.shell.parts.ButtonSize
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.TextTabs
import ng.tshia.tiggidytaggidy.shell.parts.TiggidySheet
import ng.tshia.tiggidytaggidy.shell.parts.TiggidySheetSurface

/**
 * The news window while [controller] has one: drawn in front of whatever screen is there (a sheet
 * from the bottom edge), closed by a swipe down, the button, Back or a tap above it, all the same
 * way (SPEC-whats-new 7 and 9).
 */
@Composable
fun NewsRoute(controller: NewsController) {
    val window by controller.shown.collectAsState()
    window?.let { NewsSheet(it, onClose = controller::close) }
}

/**
 * The window as a sheet: half of it at first, all of it after a swipe up. The tick is kept here
 * until the window is closed; [onClose] gets it as it stands.
 */
@Composable
fun NewsSheet(window: NewsWindow, onClose: (tick: Boolean) -> Unit) {
    var tick by rememberSaveable { mutableStateOf(window.tick) }
    TiggidySheet(onClosed = { onClose(tick) }) { close ->
        NewsContent(window, tick, onTick = { tick = it }, onClose = close)
    }
}

/** What stands in the sheet: the entries and the tick, and under them the button. */
@Composable
private fun ColumnScope.NewsContent(
    window: NewsWindow,
    tick: Boolean,
    onTick: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    Box(Modifier.weight(1f, fill = false).padding(horizontal = 24.dp)) {
        NewsBody(window, tick, onTick)
    }
    AppButton(
        stringResource(R.string.dialog_close),
        onClose,
        ButtonWeight.LEVEL,
        Modifier.padding(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 24.dp).fillMaxWidth(),
        size = ButtonSize.FOOT,
    )
}

/**
 * What the window holds: one entry in a scroll, over it a tab for each when there are several
 * (SPEC-update-sheet 9), and under the scroll the tick, so that it is in reach however long the
 * news are.
 */
@Composable
private fun NewsBody(window: NewsWindow, tick: Boolean, onTick: (Boolean) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // The tab is saved with the screen and may come back over a window with fewer versions.
    val chosen = tab.coerceAtMost(window.entries.lastIndex)
    Column {
        if (window.entries.size > 1) {
            Text(
                stringResource(
                    if (window.missed) R.string.news_missed else R.string.news_settings_open,
                ),
                Modifier.semantics { heading() },
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight(750),
            )
            TextTabs(
                window.entries.map { "${it.release}" },
                chosen,
                onChoose = { tab = it },
                Modifier.padding(top = 12.dp, bottom = 16.dp),
            )
        }
        // Each version begins at its top.
        key(chosen) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                NewsEntryView(window.entries[chosen])
            }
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

/** The window at its full height without a window of its own, for the picture and layout tests. */
@Composable
fun NewsPanel(window: NewsWindow) {
    TiggidySheetSurface { NewsContent(window, window.tick, onTick = {}, onClose = {}) }
}
