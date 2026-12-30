package ng.tshia.tiggidytaggidy.shell.settings

import androidx.annotation.StringRes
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.shell.label
import ng.tshia.tiggidytaggidy.shell.nameRes
import ng.tshia.tiggidytaggidy.shell.parts.DownloadBar
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.setup.texts
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource

/** The surface that holds rows without one of their own. */
@Composable
internal fun SettingsCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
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
internal fun SwitchRow(
    title: AnnotatedString,
    sub: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape? = null,
    /** The sub-line says the app fills the item: drawn in the primary colour, bolder. */
    fills: Boolean = false,
) {
    val surface =
        if (shape == null) Modifier
        else Modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
    Row(
        modifier
            .fillMaxWidth()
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
 * further rows that stay as close as the buttons of one row, so the group still reads as one. With
 * large letters each has a row of its own, so that no name is cut. [ownFont], when given, is the
 * font an option stands for: its button shows "Aa" and its name in it (SPEC-rounder-font 6).
 */
@Composable
internal fun <T> ChoiceButtons(
    @StringRes title: Int,
    options: List<T>,
    selected: T,
    label: (T) -> Int,
    onChange: (T) -> Unit,
    perRow: Int = options.size,
    enabled: Boolean = true,
    sizeLine: (@Composable (T) -> String)? = null,
    ownFont: ((T) -> FontFamily)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val description = stringResource(title)
    val inRow = if (LocalDensity.current.fontScale > LARGE) 1 else perRow
    Column(
        Modifier.fillMaxWidth().semantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        for (row in options.chunked(inRow)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement =
                    Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                row.forEachIndexed { i, option ->
                    val shapes =
                        when {
                            row.size == 1 -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                            i == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            i == row.lastIndex ->
                                ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        }
                    ToggleButton(
                        checked = option == selected,
                        onCheckedChange = { if (it) onChange(option) },
                        Modifier.weight(1f).heightIn(min = if (ownFont == null) 52.dp else 84.dp),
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
                            val font = ownFont?.invoke(option)
                            if (font != null) FontSample(font)
                            Text(
                                stringResource(label(option)),
                                fontSize = 15.sp,
                                fontFamily = font,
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
 * "Aa" at the weight of plain text in [font]: a picture of the letters, the same in every language
 * and nothing for a screen reader, which has the name below it.
 */
@Composable
private fun FontSample(font: FontFamily) {
    Text(
        "Aa",
        Modifier.clearAndSetSemantics { testTag = "thickness-sample" },
        fontSize = 30.sp,
        lineHeight = 36.sp,
        fontFamily = font,
        fontWeight = FontWeight(400),
        maxLines = 1,
    )
}

/**
 * The app's colours: the three sources as a connected button group, like the grouping, and, while
 * "Own colour" is chosen, the picker of its twelve blocks.
 */
@Composable
internal fun ColoursSection(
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
internal fun IntervalSlider(interval: CheckInterval, onChange: (CheckInterval) -> Unit) {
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

/** One requirement of the setup: met, or with the button that fixes it. */
@Composable
internal fun RequirementRow(
    status: StepStatus,
    onFix: (StepStatus) -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val texts = status.step.texts
    Row(
        modifier
            .fillMaxWidth()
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
                stringResource(status.step.requirementState(status.met)),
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
