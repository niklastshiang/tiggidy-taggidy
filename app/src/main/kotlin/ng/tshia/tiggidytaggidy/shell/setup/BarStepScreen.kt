package ng.tshia.tiggidytaggidy.shell.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.shell.label
import ng.tshia.tiggidytaggidy.shell.settings.subLineText

/**
 * The step "What should the app look after?" (SPEC-setup-bar 1): fifteen switches, one line each
 * (the cover has two rows, as in the settings), a note, a hint while everything is off, and
 * Continue. No Skip: the owner is asked once, and until Continue has stored the choice nothing
 * changes. A tap only reports; the flow holds the choice.
 */
@Composable
internal fun BarStep(
    state: SetupState.AtStep,
    bar: BarChoice,
    onSelectBar: (BarItem, Boolean) -> Unit,
    onSelectCoverImprove: (Boolean) -> Unit,
    onContinue: () -> Unit,
    modifier: Modifier,
    notSaved: Boolean,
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
            Text(
                stringResource(texts.text),
                Modifier.padding(top = 14.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 16.sp,
                lineHeight = 23.sp,
            )
            Column(Modifier.padding(top = 12.dp)) {
                for (item in BarItem.entries) {
                    if (item == BarItem.COVER) {
                        SwitchRow(
                            stringResource(R.string.settings_cover_fill),
                            stringResource(R.string.settings_cover_fill_sub),
                            bar.isOn(item),
                        ) {
                            onSelectBar(item, it)
                        }
                        SwitchRow(
                            stringResource(R.string.settings_cover_improve),
                            stringResource(R.string.settings_cover_improve_sub),
                            bar.improve,
                            onSelectCoverImprove,
                        )
                    } else {
                        SwitchRow(item.label(), item.stepLine(), bar.isOn(item)) {
                            onSelectBar(item, it)
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.setup_bar_note),
                Modifier.padding(top = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            if (bar.nothing) NothingHint()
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

/** The line under a row: the settings' own where the settings have one, else the step's. */
@Composable
private fun BarItem.stepLine(): String =
    when (this) {
        BarItem.ALBUM -> stringResource(R.string.setup_bar_line_album)
        BarItem.YEAR -> stringResource(R.string.setup_bar_line_year)
        BarItem.TRACK_NUMBER -> stringResource(R.string.setup_bar_line_track)
        BarItem.MOOD -> stringResource(R.string.setup_bar_line_mood)
        BarItem.SYNCED_LYRICS -> stringResource(R.string.setup_bar_line_lyrics)
        BarItem.QUALITY -> stringResource(R.string.setup_bar_line_quality)
        BarItem.TITLE,
        BarItem.ARTIST,
        BarItem.SUBGENRE,
        BarItem.BPM,
        BarItem.ALBUM_ARTIST,
        BarItem.DISC_NUMBER,
        BarItem.LOUDNESS,
        BarItem.COVER -> subLineText()
    }

/** "With everything switched off the app does nothing." read out when it appears. */
@Composable
private fun NothingHint() {
    Row(
        Modifier.padding(top = 16.dp)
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
            stringResource(R.string.setup_bar_nothing),
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}
