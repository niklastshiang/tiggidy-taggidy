package ng.tshia.tiggidytaggidy.shell.update

import android.os.SystemClock
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlinx.coroutines.delay
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.ComesToFrontEffect
import ng.tshia.tiggidytaggidy.shell.parts.AppButton
import ng.tshia.tiggidytaggidy.shell.parts.ButtonPair
import ng.tshia.tiggidytaggidy.shell.parts.ButtonSize
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.TextTabs
import ng.tshia.tiggidytaggidy.shell.parts.TiggidySheet
import ng.tshia.tiggidytaggidy.shell.parts.TiggidySheetSurface
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape
import ng.tshia.tiggidytaggidy.update.ChangeKind
import ng.tshia.tiggidytaggidy.update.NewsText
import ng.tshia.tiggidytaggidy.update.ReleaseNews
import ng.tshia.tiggidytaggidy.update.UpdateWork
import ng.tshia.tiggidytaggidy.update.beginning

/** What the sheet's buttons do; closing it is the sheet's own. */
internal class UpdateActions(
    val download: () -> Unit = {},
    val cancel: () -> Unit = {},
    val install: () -> Unit = {},
    val skip: () -> Unit = {},
    /** To Android's page for the permission. */
    val allow: () -> Unit = {},
)

/**
 * The sheet of a new version while [controller] has it open. Something in front of it ([covered],
 * the news after an update) comes first. Null: a store updates the app.
 */
@Composable
fun UpdateRoute(controller: UpdateController?, covered: Boolean) {
    val state = controller?.state?.collectAsState()?.value ?: return
    if (!state.open || covered) return
    val context = LocalContext.current
    // Android's permission may have been given meanwhile, and it has no signal of its own.
    ComesToFrontEffect(onTop = true) { controller.reload() }
    val actions =
        remember(controller, context) {
            UpdateActions(
                download = { controller.download() },
                cancel = { controller.cancel() },
                install = { controller.install() },
                skip = { controller.skip() },
                allow = { openInstallPermission(context) },
            )
        }
    UpdateSheet(state, actions, onClosed = { controller.close() })
}

/** The sheet of the version in [state] (SPEC-update-sheet). */
@Composable
internal fun UpdateSheet(state: UpdateState, actions: UpdateActions, onClosed: () -> Unit) =
    TiggidySheet(
        onClosed = onClosed,
        full = true,
        ground = MaterialTheme.colorScheme.primaryContainer,
    ) { close ->
        UpdateContent(state, actions, close)
    }

/** The sheet at its full height without a window of its own, for the picture and layout tests. */
@Composable
internal fun UpdatePanel(state: UpdateState, all: Boolean = false) =
    TiggidySheetSurface(MaterialTheme.colorScheme.primaryContainer) {
        UpdateContent(state, UpdateActions(), close = {}, beginWithAll = all)
    }

@Composable
private fun ColumnScope.UpdateContent(
    state: UpdateState,
    actions: UpdateActions,
    close: () -> Unit,
    beginWithAll: Boolean = false,
) {
    var all by rememberSaveable { mutableStateOf(beginWithAll) }
    val news = state.news
    if (all && news != null) {
        BackHandler { all = false }
        AllChanges(state, news, onBack = { all = false }) {
            LeadingButton(state, actions) { all = false }
        }
    } else {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            VersionPicture(sceneOf(state))
            Column(Modifier.padding(horizontal = 24.dp)) {
                Words(state)
                if (state.step == SheetStep.OFFER && news != null) {
                    Points(news, onAll = { all = true })
                }
            }
        }
        Column(Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp, bottom = 16.dp)) {
            Buttons(state, actions, close)
        }
    }
}

private fun sceneOf(state: UpdateState): VersionScene {
    val work = state.work as? UpdateWork.Downloading
    return VersionScene(
        state.step,
        BuildConfig.VERSION_NAME,
        "${state.found?.number}",
        if (work == null || work.total <= 0) null else work.done.toFloat() / work.total,
    )
}

/** What the sheet is at: a title, read out when it changes, and the lines below it. */
@Composable
private fun Words(state: UpdateState) {
    val version = "${state.found?.number}"
    val title =
        when (state.step) {
            SheetStep.OFFER,
            SheetStep.STOPPED -> stringResource(R.string.updates_found, version)
            SheetStep.LOADING -> stringResource(R.string.updates_loading, version)
            SheetStep.READY -> stringResource(R.string.updates_ready)
            SheetStep.INSTALLING -> stringResource(R.string.updates_installs, version)
        }
    Text(
        title,
        Modifier.padding(top = 20.dp).semantics {
            heading()
            liveRegion = LiveRegionMode.Polite
        },
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight(800),
    )
    // While something is at work, an older problem is being dealt with.
    state.problem
        ?.text
        ?.takeIf { state.work == null }
        ?.let {
            Text(
                stringResource(it),
                Modifier.padding(top = 4.dp),
                color = MaterialTheme.colorScheme.error,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight(650),
            )
        }
    for (line in lines(state)) {
        Text(
            line,
            // A line without words only keeps its place, so that the sheet keeps its height.
            Modifier.padding(top = 4.dp)
                .then(if (line.isEmpty()) Modifier.clearAndSetSemantics {} else Modifier),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp,
            lineHeight = 22.sp,
        )
    }
}

@Composable
private fun lines(state: UpdateState): List<String> {
    val size = Formatter.formatShortFileSize(LocalContext.current, state.found?.bytes ?: 0L)
    val own =
        when (state.step) {
            SheetStep.OFFER,
            SheetStep.STOPPED ->
                listOf(stringResource(R.string.updates_have, BuildConfig.VERSION_NAME, size))
            SheetStep.LOADING -> loadingLines(state.work)
            SheetStep.READY -> listOf(stringResource(R.string.updates_ready_text))
            SheetStep.INSTALLING ->
                listOf(
                    stringResource(
                        if (state.work == UpdateWork.WaitsForSong) R.string.updates_waits_song
                        else R.string.updates_ready_text,
                    ),
                )
        }
    val permission =
        stringResource(R.string.updates_allow_why).takeIf { state.work == null && !state.allowed }
    return own + listOfNotNull(permission)
}

/** Where a download stood when the sheet saw it first. */
private class Begun(val at: Long, val done: Long)

@Composable
private fun loadingLines(work: UpdateWork?): List<String> {
    if (work !is UpdateWork.Downloading) {
        // The job begins within a moment; only after that it is the internet that is missing.
        var waits by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            delay(SURE_AFTER_MS.toLong())
            waits = true
        }
        return listOf(if (waits) stringResource(R.string.updates_queued) else "", "")
    }
    val context = LocalContext.current
    val begun = remember { Begun(SystemClock.elapsedRealtime(), work.done) }
    val left =
        secondsLeft(
            work.done - begun.done,
            work.total - work.done,
            SystemClock.elapsedRealtime() - begun.at,
        )
    return listOf(
        stringResource(
            R.string.settings_model_partial,
            Formatter.formatShortFileSize(context, work.done),
            Formatter.formatShortFileSize(context, work.total),
        ),
        when {
            left == null -> ""
            left <= MINUTE -> pluralStringResource(R.plurals.updates_left_seconds, left, left)
            else -> {
                val minutes = ceil(left.toDouble() / MINUTE).toInt()
                pluralStringResource(R.plurals.updates_left_minutes, minutes, minutes)
            }
        },
    )
}

/**
 * How long [left] bytes still take when [came] of them took [millis], in steps of five seconds;
 * null while that cannot be said.
 */
internal fun secondsLeft(came: Long, left: Long, millis: Long): Int? {
    if (millis < SURE_AFTER_MS || came <= 0) return null
    val seconds = left.toDouble() * millis / came / 1_000
    return (ceil(seconds / 5) * 5).coerceIn(5.0, 24.0 * 60 * MINUTE).toInt()
}

private const val MINUTE = 60
private const val SURE_AFTER_MS = 2_000

/** The first points of the news, and the way to every change. */
@Composable
private fun Points(news: ReleaseNews, onAll: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val points = news.points.take(POINTS)
    val changes = news.changes.values.sumOf { it.size }
    val rows = points.size + if (changes > 0) 1 else 0
    Column(Modifier.padding(top = 18.dp), Arrangement.spacedBy(3.dp)) {
        points.forEachIndexed { index, point ->
            Column(
                Modifier.fillMaxWidth()
                    .background(colors.surfaceContainerLowest, segmentedShape(index, rows))
                    .semantics(mergeDescendants = true) {}
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                Title(point.title)
                Body(point.text)
            }
        }
        if (changes > 0) {
            val shape = segmentedShape(rows - 1, rows)
            Row(
                Modifier.fillMaxWidth()
                    .clip(shape)
                    .background(colors.surfaceContainerLowest)
                    .clickable(role = Role.Button, onClick = onAll)
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    pluralStringResource(R.plurals.updates_all, changes, changes),
                    Modifier.weight(1f),
                    color = colors.primary,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight(650),
                )
                Icon(
                    painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    Modifier.size(24.dp),
                    tint = colors.primary,
                )
            }
        }
    }
}

private const val POINTS = 3

@Composable
private fun Title(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight(650))

@Composable
private fun Body(text: String) =
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    )

/** Every change, a tab for each list that has any, and at the foot the sheet's main [button]. */
@Composable
private fun ColumnScope.AllChanges(
    state: UpdateState,
    news: ReleaseNews,
    onBack: () -> Unit,
    button: @Composable () -> Unit,
) {
    val kinds = news.changes.keys.toList()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // The tab is saved with the screen and may come back over another version's lists.
    val chosen = tab.coerceIn(0, maxOf(0, kinds.lastIndex))
    Row(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(start = 12.dp, end = 24.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val ink = MaterialTheme.colorScheme.onPrimaryContainer
        IconButton(
            onBack,
            Modifier.size(48.dp),
            colors = IconButtonDefaults.iconButtonColors(contentColor = ink),
        ) {
            Icon(painterResource(R.drawable.ic_back), stringResource(R.string.song_back))
        }
        Text(
            stringResource(R.string.news_label, "${state.found?.number}"),
            Modifier.weight(1f).semantics { heading() },
            color = ink,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight(750),
        )
    }
    val names = kinds.map { "${stringResource(it.tab)} ${news.changes.getValue(it).size}" }
    TextTabs(
        names,
        chosen,
        onChoose = { tab = it },
        Modifier.padding(start = 24.dp, top = 16.dp, end = 24.dp),
    )
    key(chosen) {
        // As high as it goes for every tab, so that the tabs stay where they are.
        Column(
            Modifier.weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            Arrangement.spacedBy(18.dp),
        ) {
            for (change in kinds.getOrNull(chosen)?.let(news.changes::get).orEmpty()) Change(change)
        }
    }
    Column(Modifier.padding(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 24.dp)) { button() }
}

private val ChangeKind.tab: Int
    get() =
        when (this) {
            ChangeKind.NEW -> R.string.updates_tab_new
            ChangeKind.CHANGED -> R.string.updates_tab_changed
            ChangeKind.FIXED -> R.string.updates_tab_fixed
        }

/** One change: its name, how its text begins, and the rest after a tap on "More". */
@Composable
private fun Change(change: NewsText) {
    val (start, rest) = remember(change) { beginning(change.text) }
    var whole by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        Title(change.title, Modifier.semantics { heading() })
        Body(if (whole) change.text else start)
        if (rest.isNotEmpty() && !whole) {
            val more = stringResource(R.string.song_more)
            AppButton(
                more,
                { whole = true },
                ButtonWeight.QUIET,
                // Its word stands under the text's edge; the room around it is for the finger.
                Modifier.offset(x = (-14).dp).semantics {
                    contentDescription = "$more: ${change.title}"
                },
            )
        }
    }
}

/** What the sheet is for right now: fetch it, install it, or allow that first. */
@Composable
private fun LeadingButton(state: UpdateState, actions: UpdateActions, also: () -> Unit = {}) {
    val (text, tap) =
        when {
            !state.allowed -> R.string.updates_allow to actions.allow
            state.step == SheetStep.READY -> R.string.updates_install to actions.install
            state.step == SheetStep.STOPPED -> R.string.list_grants_try_again to actions.download
            else -> R.string.list_download to actions.download
        }
    AppButton(
        stringResource(text),
        {
            tap()
            also()
        },
        ButtonWeight.PREFERRED,
        Modifier.fillMaxWidth(),
        size = ButtonSize.FOOT,
    )
}

@Composable
private fun Buttons(state: UpdateState, actions: UpdateActions, close: () -> Unit) {
    val later: @Composable (Modifier) -> Unit = { modifier ->
        AppButton(stringResource(R.string.wrap_card_later), close, ButtonWeight.QUIET, modifier)
    }
    when (state.step) {
        SheetStep.OFFER -> {
            LeadingButton(state, actions)
            ButtonPair(
                main = { modifier ->
                    AppButton(
                        stringResource(R.string.setup_skip),
                        {
                            actions.skip()
                            close()
                        },
                        ButtonWeight.QUIET,
                        modifier,
                    )
                },
                other = later,
                Modifier.padding(top = 4.dp),
                even = true,
            )
        }
        SheetStep.STOPPED,
        SheetStep.READY -> {
            LeadingButton(state, actions)
            later(Modifier.padding(top = 4.dp).fillMaxWidth())
        }
        SheetStep.LOADING -> {
            AppButton(
                stringResource(R.string.updates_background),
                close,
                ButtonWeight.LEVEL,
                Modifier.fillMaxWidth(),
                size = ButtonSize.FOOT,
            )
            AppButton(
                stringResource(R.string.list_cancel),
                actions.cancel,
                ButtonWeight.QUIET,
                Modifier.padding(top = 4.dp).fillMaxWidth(),
            )
        }
        SheetStep.INSTALLING ->
            AppButton(
                stringResource(R.string.dialog_close),
                close,
                ButtonWeight.LEVEL,
                Modifier.fillMaxWidth(),
                size = ButtonSize.FOOT,
            )
    }
}
