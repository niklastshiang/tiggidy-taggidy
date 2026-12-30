package ng.tshia.tiggidytaggidy.shell.setup

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.GrantPath
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.parts.DownloadBar
import ng.tshia.tiggidytaggidy.shell.parts.WriteModeChoice
import ng.tshia.tiggidytaggidy.shell.parts.WriteModeStyle
import ng.tshia.tiggidytaggidy.shell.parts.screenLocale
import ng.tshia.tiggidytaggidy.shell.theme.LocalTiggidyColors

/**
 * One step of the setup, drawn as `docs/drawings/Setup.dc.html`: the step indicator, the tilted
 * tonal shape with the step's icon, headline, sentence, the optional hint card, the state line,
 * Skip and the large primary button. Stateless: [onFix] is called with the step's fix when the
 * button is pressed while the step is not met; [onAdvance] for Skip, and for the button once the
 * step is met ("Continue").
 */
@Composable
fun SetupStepScreen(
    state: SetupState.AtStep,
    onFix: (Fix) -> Unit,
    onAdvance: () -> Unit,
    modifier: Modifier = Modifier,
    selectedMode: WriteMode = WriteMode.DEFAULT,
    onSelectMode: (WriteMode) -> Unit = {},
    onConfirmMode: () -> Unit = {},
    modeNotSaved: Boolean = false,
    existingOn: Boolean = true,
    songCount: Int? = null,
    onSelectExisting: (Boolean) -> Unit = {},
    bar: BarChoice = BarChoice.DEFAULT,
    onSelectBar: (BarItem, Boolean) -> Unit = { _, _ -> },
    onSelectCoverImprove: (Boolean) -> Unit = {},
    onConfirmBar: () -> Unit = {},
    barNotSaved: Boolean = false,
    onSelectModelsMetered: (Boolean) -> Unit = {},
) {
    val status = state.current
    if (status.step == SetupStep.BAR) {
        BarStep(
            state,
            bar,
            onSelectBar,
            onSelectCoverImprove,
            onConfirmBar,
            modifier,
            barNotSaved,
        )
        return
    }
    if (status.step == SetupStep.WRITE_MODE) {
        WriteModeStep(
            state,
            selectedMode,
            onSelectMode,
            onConfirmMode,
            modifier,
            modeNotSaved,
            existingOn,
            songCount,
            onSelectExisting,
        )
        return
    }
    val texts = status.step.texts
    val fix = status.fix
    val models = fix as? Fix.DownloadModels
    val size =
        models?.let { Formatter.formatShortFileSize(LocalContext.current, it.totalBytes) }.orEmpty()
    // "Two models" is said only while both are to come.
    val onlyPart = models != null && models.part > 0
    val metered = models?.wifiOnly == false
    Column(
        modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 16.dp),
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            StepIndicator(index = state.index, count = state.statuses.size)
            Spacer(Modifier.height(44.dp))
            // The model steps have a switch under their two texts and need its room.
            IconShape(texts.icon, size = if (models == null) 148.dp else 112.dp)
            Text(
                stringResource(texts.title),
                Modifier.padding(top = 36.dp).semantics { heading() },
                style =
                    MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 34.sp,
                        lineHeight = 40.sp,
                        fontWeight = FontWeight(680),
                        letterSpacing = (-0.4).sp,
                    ),
            )
            Text(
                stringResource(
                    when {
                        onlyPart && metered -> R.string.setup_models_part_text_metered
                        onlyPart -> R.string.setup_models_part_text
                        metered -> texts.textMetered
                        else -> texts.text
                    },
                    size,
                ),
                Modifier.padding(top = 14.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 17.sp,
                lineHeight = 25.sp,
            )
            texts.note?.let {
                Text(
                    stringResource(it),
                    Modifier.padding(top = 12.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                )
            }
            if (models != null && !status.met) {
                Spacer(Modifier.height(12.dp))
                SwitchRow(
                    stringResource(R.string.settings_models_metered),
                    stringResource(
                        if (metered) R.string.settings_models_metered_on
                        else R.string.settings_models_metered_off,
                    ),
                    metered,
                    onSelectModelsMetered,
                )
            }
            val hint = texts.hint
            val hintLabel = texts.hintLabel
            if (hint != null && hintLabel != null && status.step.showsHint(state.grapheneOs)) {
                HintCard(stringResource(hintLabel), stringResource(hint))
            }
        }
        val download = models?.takeIf { !status.met && it.underWay }
        StateLine(
            met = status.met,
            below = if (download == null) 18.dp else 8.dp,
            text =
                if (!status.met && fix is Fix.DownloadModels && fix.consented) fix.progressText()
                else stringResource(if (status.met) texts.stateOn else texts.stateOff),
        )
        download?.let {
            DownloadBar(it.onDisk, it.totalBytes, Modifier.padding(bottom = 18.dp))
        }
        StepButtons(
            action =
                stringResource(
                    when {
                        status.met -> R.string.setup_continue
                        fix is Fix.AppSettings && status.step.askedByDialog ->
                            R.string.setup_action_app_settings
                        else -> texts.action
                    },
                ),
            onAction = { if (status.met) onAdvance() else onFix(fix) },
            onSkip = onAdvance.takeIf { !status.met },
        )
    }
}

/**
 * The step's button and, when the step can be skipped, "Skip" beside it. With large letters "Skip"
 * is under the button: beside it the button had no room for a long word and cut it (seen on the
 * phone at the largest font size, 2026-12-30).
 */
@Composable
internal fun StepButtons(action: String, onAction: () -> Unit, onSkip: (() -> Unit)?) {
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ActionButton(action, onAction, Modifier.fillMaxWidth())
            onSkip?.let { SkipButton(it) }
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            onSkip?.let {
                SkipButton(it)
                Spacer(Modifier.width(8.dp))
            }
            ActionButton(action, onAction, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SkipButton(onSkip: () -> Unit) {
    TextButton(onClick = onSkip, Modifier.heightIn(min = 56.dp)) {
        Text(
            stringResource(R.string.setup_skip),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun ActionButton(action: String, onAction: () -> Unit, modifier: Modifier) {
    Button(
        onClick = onAction,
        modifier.heightIn(min = 64.dp),
        shape = RoundedCornerShape(32.dp),
    ) {
        Text(
            action,
            fontSize = 17.sp,
            fontWeight = FontWeight(650),
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * The step "Shall I just do it, or ask first?" (`release7/setup-mode.html`, SPEC-suggestions 18):
 * the tilted shape, the question, the radio group with "Just do it" preselected, a note that says
 * truthfully what the chosen mode does to the music files, and Continue. No Skip: the owner is
 * asked once, and until Continue has stored the choice nothing is written.
 */
@Composable
private fun WriteModeStep(
    state: SetupState.AtStep,
    selected: WriteMode,
    onSelect: (WriteMode) -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier,
    notSaved: Boolean = false,
    existingOn: Boolean = true,
    songCount: Int? = null,
    onSelectExisting: (Boolean) -> Unit = {},
) {
    val texts = state.current.step.texts
    Column(
        modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 16.dp),
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            StepIndicator(index = state.index, count = state.statuses.size)
            Spacer(Modifier.height(26.dp))
            IconShape(texts.icon, size = 88.dp)
            Text(
                stringResource(texts.title),
                Modifier.padding(top = 24.dp).semantics { heading() },
                style =
                    MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 32.sp,
                        lineHeight = 38.sp,
                        fontWeight = FontWeight(680),
                        letterSpacing = (-0.4).sp,
                    ),
            )
            WriteModeChoice(selected, onSelect, WriteModeStyle.SETUP, Modifier.padding(top = 20.dp))
            ModeNote(selected)
            ExistingSongs(existingOn, songCount, onSelectExisting)
            if (notSaved) {
                Text(
                    stringResource(R.string.setup_mode_not_saved),
                    Modifier.padding(top = 12.dp).semantics {
                        liveRegion = LiveRegionMode.Assertive
                    },
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onContinue,
            Modifier.fillMaxWidth().height(64.dp),
            shape = RoundedCornerShape(32.dp),
        ) {
            Text(
                stringResource(R.string.setup_continue),
                fontSize = 17.sp,
                fontWeight = FontWeight(650),
            )
        }
    }
}

/**
 * "Also work on existing songs": one sentence that says what the switch does, read again when the
 * switch or the number changes, and the switch under it (the settings' label, one text, one key).
 */
@Composable
private fun ExistingSongs(on: Boolean, count: Int?, onChange: (Boolean) -> Unit) {
    Text(
        existingNote(on, count).text(),
        Modifier.padding(top = 18.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    )
    SwitchRow(stringResource(R.string.settings_work_existing), null, on, onChange)
}

/**
 * A row with a label, an optional line under it and a switch at the end; the whole row is the
 * switch (one touch target of at least 48 dp, read out as one switch).
 */
@Composable
internal fun SwitchRow(
    label: String,
    line: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
            if (line != null) {
                Text(
                    line,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            }
        }
        Switch(checked, onCheckedChange = null)
    }
}

/** What the chosen mode does to the music files, in plain words; read out again when it changes. */
@Composable
private fun ModeNote(mode: WriteMode) {
    Row(
        Modifier.padding(top = 18.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_setup_info),
            contentDescription = null,
            Modifier.padding(top = 1.dp).size(22.dp),
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
        )
        Text(
            stringResource(
                when (mode) {
                    WriteMode.AUTOMATIC -> R.string.setup_mode_note_auto
                    WriteMode.MANUAL -> R.string.setup_mode_note_manual
                },
                // The control's own name, so the note says what the button is called.
                stringResource(R.string.song_undo_action),
            ),
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}

/** The steps whose button opens the app's settings once Android no longer shows the dialog. */
private val SetupStep.askedByDialog: Boolean
    get() = requirement?.grant == GrantPath.RUNTIME_DIALOG

@Composable
internal fun StepIndicator(index: Int, count: Int) {
    val label = stringResource(R.string.setup_step_count, index + 1, count)
    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().semantics { contentDescription = label },
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            repeat(count) { i ->
                Box(
                    Modifier.weight(1f)
                        .height(6.dp)
                        .background(
                            if (i <= index) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(3.dp),
                        ),
                )
            }
        }
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun IconShape(icon: Int, size: Dp = 148.dp) {
    Box(
        Modifier.size(size)
            .rotate(-6f)
            .background(
                MaterialTheme.colorScheme.primaryContainer,
                RoundedCornerShape(size * 0.35f),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            Modifier.size(size * 0.46f).rotate(6f),
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
private fun HintCard(label: String, hint: String) {
    Row(
        Modifier.padding(top = 20.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_setup_info),
            contentDescription = null,
            Modifier.padding(top = 1.dp).size(20.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                label.uppercase(screenLocale),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight(650),
                letterSpacing = 0.4.sp,
            )
            Text(hint, fontSize = 14.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun StateLine(met: Boolean, text: String, below: Dp) {
    Row(
        Modifier.padding(bottom = below),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val dot = Modifier.size(10.dp)
        Box(
            if (met) dot.background(LocalTiggidyColors.current.good, CircleShape)
            else dot.border(2.dp, MaterialTheme.colorScheme.outline, CircleShape),
        )
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}
