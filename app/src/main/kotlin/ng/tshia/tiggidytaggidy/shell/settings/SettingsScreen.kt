package ng.tshia.tiggidytaggidy.shell.settings

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.label
import ng.tshia.tiggidytaggidy.shell.nameRes
import ng.tshia.tiggidytaggidy.shell.parts.DownloadBar
import ng.tshia.tiggidytaggidy.shell.parts.LinkRow
import ng.tshia.tiggidytaggidy.shell.parts.ScreenTop
import ng.tshia.tiggidytaggidy.shell.parts.Section
import ng.tshia.tiggidytaggidy.shell.parts.SectionHint
import ng.tshia.tiggidytaggidy.shell.parts.WriteModeChoice
import ng.tshia.tiggidytaggidy.shell.parts.WriteModeStyle
import ng.tshia.tiggidytaggidy.shell.parts.segmentedShape
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.setup.texts
import ng.tshia.tiggidytaggidy.shell.status.StatusDetails
import ng.tshia.tiggidytaggidy.shell.status.StatusDetailsSection
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource

/**
 * The settings as drawn in `docs/drawings/Settings.dc.html`: the bar's switches, the grouping as a
 * connected button group, the colours as a connected button group with the own colour's picker, the
 * work settings with the check interval, the way to the lyrics' clean-up, the models, the setup's
 * requirements and the way to the licences. Stateless: every change is reported at once ([onBar],
 * [onGrouping], …); only the unreleased slider position and the consent and delete dialogs are kept
 * here. [onDownload] is called when the user agreed (at once when [SettingsState.modelsConsented],
 * else after the dialog).
 */
@Composable
fun SettingsScreen(
    state: SettingsState,
    onBack: () -> Unit,
    onBar: (BarItem, Boolean) -> Unit,
    onGrouping: (Grouping) -> Unit,
    onCoverQuality: (CoverQuality) -> Unit,
    onColours: (ColourSource) -> Unit,
    onColourBlock: (Int) -> Unit,
    onWorkOnExisting: (Boolean) -> Unit,
    onCheckLyrics: (Boolean) -> Unit,
    onInterval: (CheckInterval) -> Unit,
    onDownload: () -> Unit,
    onDeleteModels: () -> Unit,
    onFix: (StepStatus) -> Unit,
    modifier: Modifier = Modifier,
    onCoverFill: (Boolean) -> Unit = {},
    onCoverImprove: (Boolean) -> Unit = {},
    onDeleteUndo: () -> Unit = {},
    onDownloadGenreMood: () -> Unit = {},
    onDeleteGenreMood: () -> Unit = {},
    acoustId: AcoustIdActions = AcoustIdActions(),
    onLicences: () -> Unit = {},
    onCleanUp: () -> Unit = {},
    modeSwitch: ModeSwitch = ModeSwitch(),
    onWriteMode: (WriteMode) -> Unit = {},
    onConfirmModeSwitch: () -> Unit = {},
    onCancelModeSwitch: () -> Unit = {},
    onNewsWanted: (Boolean) -> Unit = {},
    onWhatIsNew: () -> Unit = {},
    details: StatusDetails? = null,
    onManualMetered: (Boolean) -> Unit = {},
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var deletingUndo by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, bottom = 32.dp),
    ) {
        ScreenTop(stringResource(R.string.title_settings), onBack)
        Section(R.string.settings_bar_title, Modifier.padding(top = 12.dp, bottom = 2.dp))
        SectionHint(R.string.settings_bar_hint)
        SectionHint(R.string.settings_bar_legend)
        // The cover has two switches (fill, improve) instead of one: its item's row is the first,
        // the second follows it.
        val rows = state.bar.size + 1
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            var index = 0
            for (switch in state.bar) {
                val cover = switch.item == BarItem.COVER
                SwitchRow(
                    if (cover) stringResource(R.string.settings_cover_fill)
                    else switch.item.label(),
                    switch.item.subLineText(),
                    switch.on,
                    onChange = { if (cover) onCoverFill(it) else onBar(switch.item, it) },
                    shape = segmentedShape(index++, rows),
                    fills = switch.item.isFilled,
                )
                if (cover) {
                    SwitchRow(
                        stringResource(R.string.settings_cover_improve),
                        stringResource(R.string.settings_cover_improve_sub),
                        state.coverImprove,
                        onChange = onCoverImprove,
                        shape = segmentedShape(index++, rows),
                    )
                }
            }
        }
        Section(R.string.settings_cover_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
        ChoiceButtons(
            R.string.settings_cover_title,
            CoverQuality.entries,
            state.coverQuality,
            { it.label },
            onCoverQuality,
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
        Section(R.string.settings_grouping_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
        ChoiceButtons(
            R.string.settings_grouping_title,
            listOf(Grouping.WEEK, Grouping.DAY, Grouping.MONTH),
            state.grouping,
            { it.label },
            onGrouping,
        )
        Section(R.string.settings_colours_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
        ColoursSection(state.colours, state.colourBlock, onColours, onColourBlock)
        Section(R.string.settings_work_title, Modifier.padding(top = 24.dp, bottom = 2.dp))
        SectionHint(R.string.settings_mode_text)
        WriteModeChoice(state.writeMode, onWriteMode, WriteModeStyle.SETTINGS)
        modeSwitch.note?.let { ModeNoteLine(it, Modifier.padding(top = 8.dp)) }
        modeSwitch.question?.let { ModeQuestionDialog(it, onConfirmModeSwitch, onCancelModeSwitch) }
        Card(Modifier.padding(top = 12.dp)) {
            SwitchRow(
                stringResource(R.string.settings_work_existing),
                stringResource(R.string.settings_work_existing_sub),
                state.workOnExisting,
                onChange = onWorkOnExisting,
            )
            SwitchRow(
                stringResource(R.string.settings_work_check),
                stringResource(R.string.settings_work_check_sub),
                state.checkLyrics,
                onChange = onCheckLyrics,
            )
            IntervalSlider(state.interval, onInterval)
            SwitchRow(
                stringResource(R.string.settings_work_metered),
                stringResource(
                    if (state.manualMetered) R.string.settings_work_metered_on
                    else R.string.settings_work_metered_off,
                ),
                state.manualMetered,
                onChange = onManualMetered,
            )
        }
        state.acoustId?.let { view ->
            Section(R.string.settings_acoustid_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
            AcoustIdSection(view, acoustId)
        }
        Section(R.string.settings_lyrics_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
        LinkRow(
            stringResource(R.string.clean_up_title),
            stringResource(R.string.clean_up_sub),
            segmentedShape(0, 1),
            onCleanUp,
        )
        Section(R.string.settings_models_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
        Card {
            for (row in state.models) {
                ModelRowView(
                    row,
                    onDownload = { if (state.modelsConsented) onDownload() else asking = true },
                )
            }
            if (state.modelsOnDisk) {
                TextButton(
                    onClick = { deleting = true },
                    Modifier.align(Alignment.End).padding(end = 8.dp).heightIn(min = 44.dp),
                ) {
                    Text(
                        stringResource(R.string.settings_model_delete),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        GenreMoodModels(state.genreMood, onDownloadGenreMood, onDeleteGenreMood)
        Section(R.string.settings_undo_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
        Card {
            Text(
                if (state.undoSteps == 0 && state.undoBytes == 0L) {
                    stringResource(R.string.settings_undo_none)
                } else {
                    stringResource(
                        R.string.settings_undo_room,
                        Formatter.formatShortFileSize(LocalContext.current, state.undoBytes),
                    )
                },
                Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 16.sp,
                lineHeight = 22.sp,
            )
            if (state.undoSteps > 0 || state.undoBytes > 0) {
                TextButton(
                    onClick = { deletingUndo = true },
                    Modifier.align(Alignment.End).padding(end = 8.dp).heightIn(min = 48.dp),
                ) {
                    Text(
                        stringResource(R.string.settings_undo_delete),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        details?.let { StatusDetailsSection(it, state.models + state.genreMood.rows) }
        Section(R.string.settings_setup_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            state.requirements.forEachIndexed { index, status ->
                RequirementRow(status, onFix, segmentedShape(index, state.requirements.size))
            }
        }
        Section(R.string.settings_about_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
        LinkRow(
            stringResource(R.string.licences_title),
            stringResource(R.string.settings_licences_sub),
            segmentedShape(0, 1),
            onLicences,
        )
        Section(R.string.news_settings_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            SwitchRow(
                stringResource(R.string.news_settings_switch),
                stringResource(R.string.news_settings_switch_sub),
                state.newsWanted,
                onChange = onNewsWanted,
                shape = segmentedShape(0, 2),
            )
            LinkRow(
                stringResource(R.string.news_settings_open),
                stringResource(R.string.news_settings_open_sub),
                segmentedShape(1, 2),
                onWhatIsNew,
            )
        }
    }
    if (deletingUndo) {
        val size = Formatter.formatShortFileSize(LocalContext.current, state.undoBytes)
        AlertDialog(
            onDismissRequest = { deletingUndo = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingUndo = false
                        onDeleteUndo()
                    },
                ) {
                    Text(
                        stringResource(R.string.settings_delete_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingUndo = false }) {
                    Text(stringResource(R.string.list_cancel))
                }
            },
            title = { Text(stringResource(R.string.settings_undo_delete_title)) },
            text = { Text(stringResource(R.string.settings_undo_delete_text, size)) },
        )
    }
    if (deleting) {
        val size = Formatter.formatShortFileSize(LocalContext.current, state.modelBytes)
        AlertDialog(
            onDismissRequest = { deleting = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleting = false
                        onDeleteModels()
                    },
                ) {
                    Text(
                        stringResource(R.string.settings_delete_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = false }) {
                    Text(stringResource(R.string.list_cancel))
                }
            },
            title = { Text(stringResource(R.string.settings_delete_title)) },
            text = { Text(stringResource(R.string.settings_delete_text, size)) },
        )
    }
    if (asking) {
        val size = Formatter.formatShortFileSize(LocalContext.current, state.modelBytes)
        AlertDialog(
            onDismissRequest = { asking = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = false
                        onDownload()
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
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(28.dp))
            .padding(vertical = 4.dp),
    ) {
        content()
    }
}

/**
 * A row that reads as one switch: its title and sub-line, and the switch at the end. With a [shape]
 * it is a segmented row with its own surface (SPEC-expressive-look, 22); without, a row inside a
 * card.
 */
@Composable
private fun SwitchRow(
    title: String,
    sub: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    shape: Shape? = null,
    /** The sub-line says the app fills the item: drawn in the primary colour, bolder. */
    fills: Boolean = false,
) {
    val surface =
        if (shape == null) Modifier
        else Modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
    Row(
        Modifier.fillMaxWidth()
            .then(surface)
            .heightIn(min = if (shape == null) 52.dp else 60.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, lineHeight = 22.sp)
            Text(
                sub,
                color =
                    if (fills) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = if (fills) FontWeight(650) else null,
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/**
 * The [options] as a connected group of toggle buttons; the chosen one is a pill. [sizeLine], when
 * given, writes a second line under each name. [perRow] buttons share a row; more options wrap into
 * further rows that stay as close as the buttons of one row, so the group still reads as one.
 */
@Composable
private fun <T> ChoiceButtons(
    @StringRes title: Int,
    options: List<T>,
    selected: T,
    label: (T) -> Int,
    onChange: (T) -> Unit,
    perRow: Int = options.size,
    enabled: Boolean = true,
    sizeLine: (@Composable (T) -> String)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(title)
    Column(
        Modifier.fillMaxWidth().semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        for (row in options.chunked(perRow)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement =
                    Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                row.forEachIndexed { i, option ->
                    val shapes =
                        when (i) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            row.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        }
                    ToggleButton(
                        checked = option == selected,
                        onCheckedChange = { if (it) onChange(option) },
                        Modifier.weight(1f).heightIn(min = 52.dp),
                        enabled = enabled,
                        shapes = shapes,
                        colors =
                            ToggleButtonDefaults.colors(
                                containerColor = colors.surfaceContainerHigh,
                                contentColor = colors.onSurface,
                                checkedContainerColor = colors.primary,
                                checkedContentColor = colors.onPrimary,
                            ),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                stringResource(label(option)),
                                fontSize = 15.sp,
                                fontWeight =
                                    if (option == selected) FontWeight(650) else FontWeight(550),
                                maxLines = 1,
                            )
                            if (sizeLine != null) {
                                Text(
                                    sizeLine(option),
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The app's colours: the three sources as a connected button group, like the grouping, and, while
 * "Own colour" is chosen, the picker of its twelve blocks.
 */
@Composable
private fun ColoursSection(
    source: ColourSource,
    block: Int,
    onSource: (ColourSource) -> Unit,
    onBlock: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ChoiceButtons(
            R.string.settings_colours_title,
            ColourSource.entries,
            source,
            { it.label },
            onSource,
        )
        if (source == ColourSource.OWN) HuePicker(block, onBlock)
    }
}

/**
 * "Check for new songs every": the interval chosen on a slider with a step for every
 * [CheckInterval].
 */
@Composable
private fun IntervalSlider(interval: CheckInterval, onChange: (CheckInterval) -> Unit) {
    val entries = CheckInterval.entries
    val slider =
        remember(interval) {
            SliderState(
                interval.ordinal.toFloat(),
                entries.size - 2,
                0f..entries.lastIndex.toFloat(),
            )
        }
    fun chosen() = entries[slider.value.roundToInt().coerceIn(0, entries.lastIndex)]
    val shown = chosen()
    val title = stringResource(R.string.settings_interval_title)
    val value = stringResource(shown.label)
    Column(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(title, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 22.sp)
            Text(
                value,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight(650),
            )
        }
        Slider(
            state = slider,
            onValueChange = { slider.value = it },
            onValueChangeFinished = { onChange(chosen()) },
            modifier =
                Modifier.fillMaxWidth().semantics {
                    contentDescription = title
                    stateDescription = value
                },
        )
        Row {
            Text(
                stringResource(entries.first().label),
                Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
            Text(
                stringResource(entries.last().label),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
    }
}

/**
 * One model: its name, the size and where it stands, the bar while bytes arrive, and Download when
 * [offersDownload]. With a [shape] it is a segmented row with its own surface, else a row inside a
 * card.
 */
@Composable
internal fun ModelRowView(
    row: ModelRow,
    onDownload: () -> Unit,
    offersDownload: Boolean = row.condition != ModelCondition.Ready,
    shape: Shape? = null,
) {
    val colors = MaterialTheme.colorScheme
    Column(if (shape == null) Modifier else Modifier.background(colors.surfaceContainer, shape)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(row.group.nameRes), fontSize = 16.sp, lineHeight = 22.sp)
                Text(
                    row.line(),
                    color = colors.onSurfaceVariant,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
                row.nextStep()?.let {
                    Text(
                        it,
                        Modifier.padding(top = 2.dp),
                        color = colors.onSurfaceVariant,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    )
                }
            }
            if (offersDownload) {
                Button(
                    onClick = onDownload,
                    Modifier.heightIn(min = 48.dp),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer,
                        ),
                ) {
                    Text(
                        stringResource(R.string.list_download),
                        fontSize = 14.sp,
                        fontWeight = FontWeight(650),
                    )
                }
            }
        }
        (row.condition as? ModelCondition.Partial)?.let {
            DownloadBar(
                it.done,
                it.total,
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun RequirementRow(status: StepStatus, onFix: (StepStatus) -> Unit, shape: Shape) {
    val colors = MaterialTheme.colorScheme
    val texts = status.step.texts
    Row(
        Modifier.fillMaxWidth()
            .testTag("requirement")
            .background(colors.surfaceContainer, shape)
            .heightIn(min = 60.dp)
            .padding(start = 16.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(status.step.requirementName), fontSize = 16.sp, lineHeight = 22.sp)
            Text(
                stringResource(if (status.met) texts.stateOn else texts.stateOff),
                color = if (status.met) colors.onSurfaceVariant else colors.error,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = if (status.met) FontWeight.Normal else FontWeight.SemiBold,
            )
        }
        if (status.met) {
            val done = stringResource(R.string.settings_requirement_done)
            Box(
                Modifier.padding(end = 10.dp)
                    .size(22.dp)
                    .background(colors.primary, CircleShape)
                    .semantics { contentDescription = done },
                Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    Modifier.size(14.dp),
                    tint = colors.onPrimary,
                )
            }
        } else {
            Button(
                onClick = { onFix(status) },
                Modifier.heightIn(min = 48.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                    ),
            ) {
                Text(
                    stringResource(R.string.list_fix),
                    fontSize = 14.sp,
                    fontWeight = FontWeight(650),
                )
            }
        }
    }
}
