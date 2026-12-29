package ng.tshia.tiggidytaggidy.shell.settings

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.label
import ng.tshia.tiggidytaggidy.shell.parts.LinkRow
import ng.tshia.tiggidytaggidy.shell.parts.ScreenTop
import ng.tshia.tiggidytaggidy.shell.parts.Section
import ng.tshia.tiggidytaggidy.shell.parts.SectionHint
import ng.tshia.tiggidytaggidy.shell.parts.WriteModeChoice
import ng.tshia.tiggidytaggidy.shell.parts.WriteModeStyle
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.status.StatusDetails
import ng.tshia.tiggidytaggidy.shell.status.StatusDetailsSection
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource

/** What the owner can do on the settings' pages; every change is reported at once. */
class PageActions(
    val bar: (BarItem, Boolean) -> Unit = { _, _ -> },
    val coverFill: (Boolean) -> Unit = {},
    val coverImprove: (Boolean) -> Unit = {},
    val coverQuality: (CoverQuality) -> Unit = {},
    val coverShrink: (Boolean) -> Unit = {},
    val coverLimit: (CoverLimit) -> Unit = {},
    val grouping: (Grouping) -> Unit = {},
    val colours: (ColourSource) -> Unit = {},
    val colourBlock: (Int) -> Unit = {},
    val writeMode: (WriteMode) -> Unit = {},
    val confirmModeSwitch: () -> Unit = {},
    val cancelModeSwitch: () -> Unit = {},
    val workOnExisting: (Boolean) -> Unit = {},
    val checkLyrics: (Boolean) -> Unit = {},
    val interval: (CheckInterval) -> Unit = {},
    val manualMetered: (Boolean) -> Unit = {},
    /** The owner agreed to the download, at once or in the dialog. */
    val download: () -> Unit = {},
    val deleteModels: () -> Unit = {},
    val downloadGenreMood: () -> Unit = {},
    val deleteGenreMood: () -> Unit = {},
    val deleteUndo: () -> Unit = {},
    val fix: (StepStatus) -> Unit = {},
    val acoustId: AcoustIdActions = AcoustIdActions(),
    val licences: () -> Unit = {},
    /** Opens the page where a mistake in the texts is reported. */
    val report: () -> Unit = {},
    val cleanUp: () -> Unit = {},
    val newsWanted: (Boolean) -> Unit = {},
    val whatIsNew: () -> Unit = {},
)

/** The tag of the picture at a page's head, for tests. */
const val PAGE_PICTURE_TAG = "page-picture"

/**
 * One page of the settings (SPEC-settings-tiles 3; `docs/drawings/release9/`): the way back, the
 * tile's name, its picture as it is set now, and the settings of [place]. Stateless: every change
 * is reported at once ([actions]); only the unreleased slider and the dialogs are kept here.
 */
@Composable
fun SettingsPage(
    place: SettingsPlace,
    state: SettingsState,
    actions: PageActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    modeSwitch: ModeSwitch = ModeSwitch(),
    details: StatusDetails? = null,
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, bottom = 32.dp),
    ) {
        ScreenTop(stringResource(place.title), onBack, PageTitleSteps)
        PageHead(place) { PlacePicture(place, state, details, it) }
        PlaceContent(place, state, actions, modeSwitch, details)
    }
}

/** The head of the page of [place]: its [picture], drawn larger than on the tile. */
@Composable
internal fun PageHead(place: SettingsPlace, picture: @Composable (Modifier) -> Unit) {
    Box(
        Modifier.fillMaxWidth()
            .height(200.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(place.container(MaterialTheme.colorScheme))
            .testTag(PAGE_PICTURE_TAG),
        Alignment.Center,
    ) {
        picture(Modifier.size(320.dp, 160.dp))
    }
}

/** The settings of [place], without the page around them. */
@Composable
internal fun PlaceContent(
    place: SettingsPlace,
    state: SettingsState,
    actions: PageActions,
    modeSwitch: ModeSwitch = ModeSwitch(),
    details: StatusDetails? = null,
) {
    when (place) {
        SettingsPlace.BAR -> BarPage(state, actions)
        SettingsPlace.COVER -> CoverPage(state, actions)
        SettingsPlace.LYRICS -> LyricsPage(state, actions)
        SettingsPlace.WORK -> WorkPage(state, actions, modeSwitch)
        // It has a page of its own, which is lazy: LeaveOutPage.
        SettingsPlace.LEAVE_OUT -> Unit
        SettingsPlace.GENRE_MOOD ->
            GenreMoodModels(state.genreMood, actions.downloadGenreMood, actions.deleteGenreMood)
        SettingsPlace.ACOUSTID ->
            state.acoustId?.let {
                AcoustIdSection(it, actions.acoustId, Modifier.padding(top = 14.dp))
            }
        SettingsPlace.LOOK -> LookPage(state, actions)
        SettingsPlace.UNDO -> UndoPage(state, actions.deleteUndo)
        SettingsPlace.RUNNING ->
            details?.let { StatusDetailsSection(it, state.models + state.genreMood.rows) }
        SettingsPlace.SETUP -> SetupPage(state, actions.fix)
        SettingsPlace.ABOUT -> AboutPage(state, actions)
    }
}

/** The bar's switches; the cover's is "Fill in missing covers", the other one is on its page. */
@Composable
private fun BarPage(state: SettingsState, actions: PageActions) {
    Spacer(Modifier.height(14.dp))
    SectionHint(R.string.settings_bar_hint)
    SectionHint(R.string.settings_bar_legend)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        state.bar.forEachIndexed { index, switch ->
            val cover = switch.item == BarItem.COVER
            SwitchRow(
                if (cover) stringResource(R.string.settings_cover_fill) else switch.item.label(),
                switch.item.subLineText(),
                switch.on,
                onChange = { if (cover) actions.coverFill(it) else actions.bar(switch.item, it) },
                shape = segmentedShape(index, state.bar.size),
                fills = switch.item.isFilled,
            )
        }
    }
}

@Composable
private fun CoverPage(state: SettingsState, actions: PageActions) {
    SwitchRow(
        stringResource(R.string.settings_cover_improve),
        stringResource(R.string.settings_cover_improve_sub),
        state.coverImprove,
        onChange = actions.coverImprove,
        shape = segmentedShape(0, 1),
        modifier = Modifier.padding(top = 14.dp),
    )
    Section(R.string.settings_cover_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
    ChoiceButtons(
        R.string.settings_cover_title,
        CoverQuality.entries,
        state.coverQuality,
        { it.label },
        actions.coverQuality,
        enabled = state.coverQualityEnabled,
    ) {
        it.sizeText()
    }
    if (!state.coverQualityEnabled) {
        Text(
            stringResource(R.string.settings_cover_quality_note),
            Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
    }
    SwitchRow(
        stringResource(R.string.settings_cover_shrink),
        stringResource(R.string.settings_cover_shrink_sub),
        state.coverShrink,
        onChange = actions.coverShrink,
        shape = segmentedShape(0, 1),
        modifier = Modifier.padding(top = 24.dp),
    )
    Section(R.string.settings_cover_limit_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
    ChoiceButtons(
        R.string.settings_cover_limit_title,
        CoverLimit.entries,
        state.coverLimit,
        { it.label },
        actions.coverLimit,
        enabled = state.coverShrink,
    )
}

@Composable
private fun LyricsPage(state: SettingsState, actions: PageActions) {
    var asking by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.padding(top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        SwitchRow(
            stringResource(R.string.settings_work_check),
            stringResource(R.string.settings_work_check_sub),
            state.checkLyrics,
            onChange = actions.checkLyrics,
            shape = segmentedShape(0, 2),
        )
        LinkRow(
            stringResource(R.string.clean_up_title),
            stringResource(R.string.clean_up_sub),
            segmentedShape(1, 2),
            actions.cleanUp,
        )
    }
    Section(R.string.settings_models_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
    SettingsCard {
        for (row in state.models) {
            ModelRowView(
                row,
                onDownload = { if (state.modelsConsented) actions.download() else asking = true },
            )
        }
        if (state.modelsOnDisk) {
            DeleteButton(
                R.string.settings_model_delete,
                Modifier.align(Alignment.End).padding(end = 8.dp),
            ) {
                deleting = true
            }
        }
    }
    val size = Formatter.formatShortFileSize(LocalContext.current, state.modelBytes)
    if (deleting) {
        DeleteDialog(
            stringResource(R.string.settings_delete_title),
            stringResource(R.string.settings_delete_text, size),
            onConfirm = {
                deleting = false
                actions.deleteModels()
            },
            onDismiss = { deleting = false },
        )
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = false
                        actions.download()
                    },
                ) {
                    Text(stringResource(R.string.list_download))
                }
            },
            dismissButton = {
                TextButton(onClick = { asking = false }) {
                    Text(stringResource(R.string.list_cancel))
                }
            },
            title = { Text(stringResource(R.string.settings_consent_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.settings_consent_text, size))
                    Text(stringResource(R.string.models_licences))
                }
            },
        )
    }
}

@Composable
private fun WorkPage(state: SettingsState, actions: PageActions, modeSwitch: ModeSwitch) {
    Spacer(Modifier.height(14.dp))
    SectionHint(R.string.settings_mode_text)
    WriteModeChoice(state.writeMode, actions.writeMode, WriteModeStyle.SETTINGS)
    modeSwitch.note?.let { ModeNoteLine(it, Modifier.padding(top = 8.dp)) }
    modeSwitch.question?.let {
        ModeQuestionDialog(it, actions.confirmModeSwitch, actions.cancelModeSwitch)
    }
    SettingsCard(Modifier.padding(top = 12.dp)) {
        SwitchRow(
            stringResource(R.string.settings_work_existing),
            stringResource(R.string.settings_work_existing_sub),
            state.workOnExisting,
            onChange = actions.workOnExisting,
        )
        IntervalSlider(state.interval, actions.interval)
        SwitchRow(
            stringResource(R.string.settings_work_metered),
            stringResource(
                if (state.manualMetered) R.string.settings_work_metered_on
                else R.string.settings_work_metered_off,
            ),
            state.manualMetered,
            onChange = actions.manualMetered,
        )
    }
}

@Composable
private fun LookPage(state: SettingsState, actions: PageActions) {
    Section(R.string.settings_colours_title, Modifier.padding(top = 18.dp, bottom = 8.dp))
    ColoursSection(state.colours, state.colourBlock, actions.colours, actions.colourBlock)
    Section(R.string.settings_grouping_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
    ChoiceButtons(
        R.string.settings_grouping_title,
        listOf(Grouping.WEEK, Grouping.DAY, Grouping.MONTH),
        state.grouping,
        { it.label },
        actions.grouping,
    )
}

@Composable
private fun UndoPage(state: SettingsState, onDelete: () -> Unit) {
    var deleting by rememberSaveable { mutableStateOf(false) }
    val size = Formatter.formatShortFileSize(LocalContext.current, state.undoBytes)
    SettingsCard(Modifier.padding(top = 14.dp)) {
        Text(
            if (state.hasUndoData) stringResource(R.string.settings_undo_room, size)
            else stringResource(R.string.settings_undo_none),
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 16.sp,
            lineHeight = 22.sp,
        )
        if (state.hasUndoData) {
            DeleteButton(
                R.string.settings_undo_delete,
                Modifier.align(Alignment.End).padding(end = 8.dp),
            ) {
                deleting = true
            }
        }
    }
    if (deleting) {
        DeleteDialog(
            stringResource(R.string.settings_undo_delete_title),
            stringResource(R.string.settings_undo_delete_text, size),
            onConfirm = {
                deleting = false
                onDelete()
            },
            onDismiss = { deleting = false },
        )
    }
}

@Composable
private fun SetupPage(state: SettingsState, onFix: (StepStatus) -> Unit) {
    Column(
        Modifier.padding(top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        state.requirements.forEachIndexed { index, status ->
            RequirementRow(status, onFix, segmentedShape(index, state.requirements.size))
        }
    }
}

@Composable
private fun AboutPage(state: SettingsState, actions: PageActions) {
    Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        LinkRow(
            stringResource(R.string.licences_title),
            stringResource(R.string.settings_licences_sub),
            segmentedShape(0, 2),
            actions.licences,
        )
        LinkRow(
            stringResource(R.string.settings_report_title),
            stringResource(R.string.settings_report_sub),
            segmentedShape(1, 2),
            actions.report,
        )
    }
    Section(R.string.news_settings_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        SwitchRow(
            stringResource(R.string.news_settings_switch),
            stringResource(R.string.news_settings_switch_sub),
            state.newsWanted,
            onChange = actions.newsWanted,
            shape = segmentedShape(0, 2),
        )
        LinkRow(
            stringResource(R.string.news_settings_open),
            stringResource(R.string.news_settings_open_sub),
            segmentedShape(1, 2),
            actions.whatIsNew,
        )
    }
}

@Composable
private fun DeleteButton(@StringRes text: Int, modifier: Modifier, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier.heightIn(min = 48.dp)) {
        Text(
            stringResource(text),
            color = MaterialTheme.colorScheme.error,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DeleteDialog(
    title: String,
    text: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    stringResource(R.string.settings_delete_confirm),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.list_cancel)) }
        },
        title = { Text(title) },
        text = { Text(text) },
    )
}

/** The sizes a page's title tries: smaller than the hero of a place in the bar. */
internal val PageTitleSteps = listOf(34.sp, 28.sp, 24.sp)
