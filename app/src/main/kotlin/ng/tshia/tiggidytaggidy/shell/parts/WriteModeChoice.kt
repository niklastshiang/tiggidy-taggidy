package ng.tshia.tiggidytaggidy.shell.parts

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.WriteMode

/** Where the choice between the two modes is drawn: the setup's big cards or the settings' rows. */
enum class WriteModeStyle {
    SETUP,
    SETTINGS,
}

/** The mode's name. */
@get:StringRes
internal val WriteMode.title: Int
    get() =
        when (this) {
            WriteMode.AUTOMATIC -> R.string.mode_auto_title
            WriteMode.MANUAL -> R.string.mode_manual_title
        }

@StringRes
private fun WriteMode.sub(style: WriteModeStyle): Int =
    when (style) {
        WriteModeStyle.SETUP ->
            when (this) {
                WriteMode.AUTOMATIC -> R.string.setup_mode_auto_text
                WriteMode.MANUAL -> R.string.setup_mode_manual_text
            }
        WriteModeStyle.SETTINGS ->
            when (this) {
                WriteMode.AUTOMATIC -> R.string.settings_mode_auto_sub
                WriteMode.MANUAL -> R.string.settings_mode_manual_sub
            }
    }

/**
 * The choice between "Just do it" and "Ask first" as one radio group (SPEC-suggestions 18;
 * `release7/setup-mode.html`, `settings-mode.html`): a row is a real radio button for TalkBack (the
 * whole row is the target, never smaller than 48 dp), the group has a name, the chosen row is
 * tinted and, in the setup, outlined. [onSelect] is told of every tap, also on the row that is
 * chosen already.
 */
@Composable
fun WriteModeChoice(
    selected: WriteMode,
    onSelect: (WriteMode) -> Unit,
    style: WriteModeStyle,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val group = stringResource(R.string.mode_group)
    val modes = WriteMode.entries
    Column(
        modifier.fillMaxWidth().selectableGroup().semantics { contentDescription = group },
        verticalArrangement =
            Arrangement.spacedBy(if (style == WriteModeStyle.SETUP) 8.dp else 3.dp),
    ) {
        modes.forEachIndexed { index, mode ->
            val shape: Shape =
                if (style == WriteModeStyle.SETUP) RoundedCornerShape(28.dp)
                else segmentedShape(index, modes.size)
            ModeRow(mode, mode == selected, style, shape, enabled) { onSelect(mode) }
        }
    }
}

@Composable
private fun ModeRow(
    mode: WriteMode,
    chosen: Boolean,
    style: WriteModeStyle,
    shape: Shape,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val setup = style == WriteModeStyle.SETUP
    val container = if (chosen) colors.primaryContainer else colors.surfaceContainer
    val content = if (chosen) colors.onPrimaryContainer else colors.onSurface
    val sub = if (chosen) colors.onPrimaryContainer else colors.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = if (setup) 96.dp else 64.dp)
            .clip(shape)
            .background(container)
            .then(if (setup && chosen) Modifier.border(3.dp, colors.primary, shape) else Modifier)
            .selectable(
                selected = chosen,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = if (setup) 14.dp else 8.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(if (setup) 14.dp else 10.dp),
    ) {
        // The radio only draws; the row is the one target (a 48 dp circle, pulled into the
        // padding).
        RadioButton(
            selected = chosen,
            onClick = null,
            Modifier.size(48.dp).offset(x = (-8).dp, y = (-6).dp).padding(12.dp),
            enabled = enabled,
        )
        Column(
            Modifier.weight(1f).offset(x = (-8).dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                stringResource(mode.title),
                color = content,
                fontSize = if (setup) 19.sp else 16.sp,
                lineHeight = if (setup) 26.sp else 22.sp,
                fontWeight = FontWeight(if (setup) 700 else 650),
            )
            Text(
                stringResource(mode.sub(style)),
                color = sub,
                fontSize = if (setup) 15.sp else 13.sp,
                lineHeight = if (setup) 21.sp else 18.sp,
            )
        }
    }
}
