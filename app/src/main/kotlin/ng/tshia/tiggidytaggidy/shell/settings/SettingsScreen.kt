package ng.tshia.tiggidytaggidy.shell.settings

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.shell.label
import ng.tshia.tiggidytaggidy.shell.nameRes
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.setup.texts
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource

/**
 * The settings as drawn in `docs/drawings/Settings.dc.html`: the bar's switches, the grouping as a
 * connected button group, the colours as swatches, the work settings with the check interval, the
 * models and the setup's requirements. Stateless: every change is reported at once ([onBar],
 * [onGrouping], …); only the unreleased slider position and the consent dialog are kept here.
 * [onDownload] is called when the user agreed (at once when [SettingsState.modelsConsented], else
 * after the dialog).
 */
@Composable
fun SettingsScreen(
    state: SettingsState,
    onBack: () -> Unit,
    onBar: (BarItem, Boolean) -> Unit,
    onGrouping: (Grouping) -> Unit,
    onCoverQuality: (CoverQuality) -> Unit,
    onColours: (ColourSource) -> Unit,
    onWorkOnExisting: (Boolean) -> Unit,
    onCheckLyrics: (Boolean) -> Unit,
    onInterval: (CheckInterval) -> Unit,
    onDownload: () -> Unit,
    onDeleteModels: () -> Unit,
    onFix: (StepStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, bottom = 32.dp),
    ) {
        Row(
            Modifier.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(onClick = onBack, Modifier.size(48.dp)) {
                Icon(
                    painterResource(R.drawable.ic_back),
                    contentDescription = stringResource(R.string.song_back),
                )
            }
            Text(
                stringResource(R.string.title_settings),
                Modifier.semantics { heading() },
                fontSize = 30.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight(650),
                letterSpacing = (-0.3).sp,
            )
        }
        Section(R.string.settings_bar_title, Modifier.padding(top = 12.dp, bottom = 2.dp))
        Text(
            stringResource(R.string.settings_bar_hint),
            Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
        Card {
            for (switch in state.bar) {
                SwitchRow(
                    switch.item.label(),
                    switch.item.subLineText(state.coverQuality),
                    switch.on,
                    onChange = { onBar(switch.item, it) },
                )
            }
        }
        Section(R.string.settings_cover_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
        ChoiceButtons(
            R.string.settings_cover_title,
            CoverQuality.entries,
            state.coverQuality,
            { it.label },
            onCoverQuality,
        ) {
            it.sizeText()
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
        ColourChoice(state.colours, onColours)
        Section(R.string.settings_work_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
        Card {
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
        }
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
                    onClick = onDeleteModels,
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
        Section(R.string.settings_setup_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
        Card {
            for (status in state.requirements) RequirementRow(status, onFix)
        }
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
            text = { Text(stringResource(R.string.settings_consent_text, size)) },
        )
    }
}

@Composable
private fun Section(title: Int, modifier: Modifier) {
    Text(
        stringResource(title),
        modifier.padding(horizontal = 8.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight(650),
    )
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(24.dp))
            .padding(vertical = 4.dp),
    ) {
        content()
    }
}

/** A row that reads as one switch: its title and sub-line, and the switch at the end. */
@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 52.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, lineHeight = 22.sp)
            Text(
                sub,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/**
 * The [options] as a connected group of toggle buttons; the chosen one is a pill. [sizeLine], when
 * given, writes a second line under each name.
 */
@Composable
private fun <T> ChoiceButtons(
    @StringRes title: Int,
    options: List<T>,
    selected: T,
    label: (T) -> Int,
    onChange: (T) -> Unit,
    sizeLine: (@Composable (T) -> String)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(title)
    Row(
        Modifier.fillMaxWidth().semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { i, option ->
            val shapes =
                when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                }
            ToggleButton(
                checked = option == selected,
                onCheckedChange = { if (it) onChange(option) },
                Modifier.weight(1f).heightIn(min = 52.dp),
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
                        fontWeight = if (option == selected) FontWeight(650) else FontWeight(550),
                        maxLines = 1,
                    )
                    if (sizeLine != null) {
                        Text(sizeLine(option), fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

/**
 * The app's colour: the six given colours as round swatches in a row, the chosen one marked with a
 * ring and a check, and Material You as its own option below them. Each option is one radio button
 * of a group named like the section.
 */
@Composable
private fun ColourChoice(selected: ColourSource, onChange: (ColourSource) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val description = stringResource(R.string.settings_colours_title)
    Column(
        Modifier.fillMaxWidth().selectableGroup().semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (source in ColourSource.GIVEN) {
                val on = source == selected
                val name = stringResource(source.label)
                Box(
                    Modifier.size(48.dp)
                        .selectable(
                            selected = on,
                            onClick = { if (!on) onChange(source) },
                            role = Role.RadioButton,
                        )
                        .semantics { contentDescription = name },
                    contentAlignment = Alignment.Center,
                ) {
                    val fill = source.scheme(dark)!!
                    Box(
                        Modifier.size(if (on) 44.dp else 36.dp)
                            .then(
                                if (on) Modifier.border(2.5.dp, colors.onSurface, CircleShape)
                                else Modifier,
                            )
                            .padding(if (on) 4.dp else 0.dp)
                            .background(fill.primary, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (on) {
                            Icon(
                                painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                Modifier.size(20.dp),
                                tint = fill.onPrimary,
                            )
                        }
                    }
                }
            }
        }
        val dynamic = selected == ColourSource.MATERIAL_YOU
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 52.dp)
                .background(
                    if (dynamic) colors.primaryContainer else colors.surfaceContainerHigh,
                    RoundedCornerShape(26.dp),
                )
                .selectable(
                    selected = dynamic,
                    onClick = { if (!dynamic) onChange(ColourSource.MATERIAL_YOU) },
                    role = Role.RadioButton,
                )
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(ColourSource.MATERIAL_YOU.label),
                Modifier.weight(1f),
                color = if (dynamic) colors.onPrimaryContainer else colors.onSurface,
                fontSize = 15.sp,
                fontWeight = if (dynamic) FontWeight(650) else FontWeight(550),
            )
            if (dynamic) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    Modifier.size(20.dp),
                    tint = colors.onPrimaryContainer,
                )
            }
        }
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

@Composable
private fun ModelRowView(row: ModelRow, onDownload: () -> Unit) {
    val colors = MaterialTheme.colorScheme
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
        }
        if (row.condition != ModelCondition.Ready) {
            Button(
                onClick = onDownload,
                Modifier.heightIn(min = 44.dp),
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
}

@Composable
private fun RequirementRow(status: StepStatus, onFix: (StepStatus) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val texts = status.step.texts
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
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
                Modifier.heightIn(min = 44.dp),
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
