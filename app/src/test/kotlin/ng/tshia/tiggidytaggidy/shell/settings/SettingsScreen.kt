package ng.tshia.tiggidytaggidy.shell.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.parts.ScreenTop
import ng.tshia.tiggidytaggidy.shell.parts.Section
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.status.StatusDetails
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource

/**
 * Every page of the settings under each other, each with its real content ([PlaceContent]) under
 * its name, for the tests that look at the settings as a whole or at one row wherever it is. The
 * app shows one page at a time ([SettingsPage]); what is on which page is tested in
 * [SettingsPageTest].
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
    onCoverFill: (Boolean) -> Unit = {},
    onCoverImprove: (Boolean) -> Unit = {},
    onCoverShrink: (Boolean) -> Unit = {},
    onCoverLimit: (CoverLimit) -> Unit = {},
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
) {
    val actions =
        PageActions(
            bar = onBar,
            coverFill = onCoverFill,
            coverImprove = onCoverImprove,
            coverShrink = onCoverShrink,
            coverLimit = onCoverLimit,
            coverQuality = onCoverQuality,
            grouping = onGrouping,
            colours = onColours,
            colourBlock = onColourBlock,
            writeMode = onWriteMode,
            confirmModeSwitch = onConfirmModeSwitch,
            cancelModeSwitch = onCancelModeSwitch,
            workOnExisting = onWorkOnExisting,
            checkLyrics = onCheckLyrics,
            interval = onInterval,
            download = onDownload,
            deleteModels = onDeleteModels,
            downloadGenreMood = onDownloadGenreMood,
            deleteGenreMood = onDeleteGenreMood,
            deleteUndo = onDeleteUndo,
            fix = onFix,
            acoustId = acoustId,
            licences = onLicences,
            cleanUp = onCleanUp,
            newsWanted = onNewsWanted,
            whatIsNew = onWhatIsNew,
        )
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, bottom = 32.dp),
    ) {
        ScreenTop(stringResource(R.string.title_settings), onBack)
        for (place in tileRows(state).flatten()) {
            Section(place.title, Modifier.padding(top = 24.dp, bottom = 8.dp))
            PlaceContent(place, state, actions, modeSwitch, details)
        }
    }
}
