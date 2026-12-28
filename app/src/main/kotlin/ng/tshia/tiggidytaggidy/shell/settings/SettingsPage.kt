package ng.tshia.tiggidytaggidy.shell.settings

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.parts.LinkRow
import ng.tshia.tiggidytaggidy.shell.parts.ScreenTop
import ng.tshia.tiggidytaggidy.shell.parts.Section
import ng.tshia.tiggidytaggidy.shell.parts.SectionHint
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
    val cleanUp: () -> Unit = {},
    val newsWanted: (Boolean) -> Unit = {},
    val whatIsNew: () -> Unit = {},
)

/** The tag of the picture at a page's head, for tests. */
const val PAGE_PICTURE_TAG = "page-picture"

/**
 * One page of the settings (SPEC-settings-tiles 3; `docs/drawings/release9/`): the way back, the
 * tile's name, its picture as it is set now, and the settings of [place]. Stateless: every change
 * is reported at once ([actions]); only the unreleased slider and the dialogs are kept here. The
 * setting [ringed] was found by the search and has a ring for a moment; then [onRingShown].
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
    onTop: Boolean = true,
    ringed: Int? = null,
    onRingShown: () -> Unit = {},
) {
    val seen = rememberSeen(rememberBeats(onTop))
    val flight = LocalTileFlight.current
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, bottom = 32.dp),
    ) {
        ScreenTop(stringResource(place.title), onBack, PageTitleSteps)
        PageHead(place, placeDrawing(place, state, details, seen.beat), seen)
        CompositionLocalProvider(LocalRinged provides ringed?.let { Ringed(it, onRingShown) }) {
            Rising({ flight?.arrival ?: 1f }) {
                PlaceContent(place, state, actions, modeSwitch, details)
            }
        }
    }
}

/**
 * The head of the page of [place]: its picture, [drawing], larger than on the tile it grew from.
 * That of "About" also names the app and its version.
 */
@Composable
internal fun PageHead(place: SettingsPlace, drawing: Drawing, seen: Seen) {
    val picture = Modifier.tilePictureLanding(place).then(seen.place)
    Column(
        Modifier.fillMaxWidth()
            .tileLanding(place, drawing)
            .clip(RoundedCornerShape(HeadCorner))
            .background(place.container(MaterialTheme.colorScheme))
            .testTag(PAGE_PICTURE_TAG)
            .heightIn(min = 200.dp)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        Arrangement.Center,
        Alignment.CenterHorizontally,
    ) {
        when (place) {
            SettingsPlace.BAR -> Picture(drawing, picture.fillMaxWidth().height(80.dp))
            SettingsPlace.ABOUT -> {
                Picture(drawing, picture.size(320.dp, 124.dp))
                AppName()
            }
            else -> Picture(drawing, picture.size(320.dp, 160.dp))
        }
    }
}

/** The app's name and version; they come in when the tile has landed. */
@Composable
private fun AppName() {
    val flight = LocalTileFlight.current
    val seen by
        animateFloatAsState(
            if (flight?.hides(SettingsPlace.ABOUT) == true) 0f else 1f,
            MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "name",
        )
    Column(
        Modifier.padding(top = 6.dp).graphicsLayer { alpha = seen },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.app_name),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            stringResource(R.string.tile_about_version, BuildConfig.VERSION_NAME),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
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
    val scope = SettingScope(state, actions, modeSwitch, details)
    when (place) {
        SettingsPlace.BAR -> BarPage(scope)
        SettingsPlace.COVER,
        SettingsPlace.LOOK -> PlainPage(place, scope)
        SettingsPlace.LYRICS -> LyricsPage(scope)
        SettingsPlace.WORK -> WorkPage(scope)
        // It has a page of its own, which is lazy: LeaveOutPage.
        SettingsPlace.LEAVE_OUT -> Unit
        SettingsPlace.GENRE_MOOD ->
            GenreMoodModels(state.genreMood, actions.downloadGenreMood, actions.deleteGenreMood)
        SettingsPlace.ACOUSTID ->
            state.acoustId?.let {
                AcoustIdSection(it, actions.acoustId, Modifier.padding(top = 14.dp))
            }
        SettingsPlace.UNDO -> UndoPage(state, actions.deleteUndo)
        SettingsPlace.RUNNING ->
            details?.let { StatusDetailsSection(it, state.models + state.genreMood.rows) }
        SettingsPlace.SETUP -> SetupPage(state, actions.fix)
        SettingsPlace.ABOUT -> AboutPage(scope)
    }
}

/** The bar's switches; the cover's is "Fill in missing covers", the other one is on its page. */
@Composable
private fun BarPage(scope: SettingScope) {
    Spacer(Modifier.height(14.dp))
    SectionHint(R.string.settings_bar_hint)
    SectionHint(R.string.settings_bar_legend)
    val items = settingsOn(SettingsPlace.BAR)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        items.forEachIndexed { index, setting ->
            PageSwitch(setting, scope, shape = segmentedShape(index, items.size))
        }
    }
}

/** The page [place] of settings that stand apart: a switch as a row, choices under their name. */
@Composable
private fun PlainPage(place: SettingsPlace, scope: SettingScope) {
    settingsOn(place).forEachIndexed { index, setting ->
        when (val control = setting.control) {
            is Control.Toggle ->
                PageSwitch(
                    setting,
                    scope,
                    Modifier.padding(top = if (index == 0) 14.dp else 24.dp),
                    segmentedShape(0, 1),
                )
            is Control.Panel -> {
                val top = if (index == 0) 18.dp else 24.dp
                Section(setting.name, Modifier.padding(top = top, bottom = 8.dp))
                control.draw(scope)
            }
            is Control.Way -> Unit
        }
    }
}

/** The switch of [setting]; nothing for a setting that is none. */
@Composable
internal fun PageSwitch(
    setting: Setting,
    scope: SettingScope,
    modifier: Modifier = Modifier,
    shape: Shape? = null,
) {
    val toggle = setting.control as? Control.Toggle ?: return
    SettingSwitch(setting, toggle, scope, modifier, shape)
}

@Composable
private fun LyricsPage(scope: SettingScope) {
    val state = scope.state
    val actions = scope.actions
    var asking by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.padding(top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (setting in settingsOn(SettingsPlace.LYRICS)) {
            PageSwitch(setting, scope, shape = segmentedShape(0, 2))
        }
        LinkRow(
            stringResource(R.string.clean_up_title),
            stringResource(R.string.clean_up_sub),
            segmentedShape(1, 2),
            actions.cleanUp,
            Modifier.ringedAs(R.string.clean_up_title, segmentedShape(1, 2)),
        )
    }
    Section(R.string.settings_models_title, Modifier.padding(top = 24.dp, bottom = 8.dp))
    SettingsCard(Modifier.ringedAs(R.string.settings_models_title, CardShape)) {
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

/** The mode, and under it the other settings of the work on one card. */
@Composable
private fun WorkPage(scope: SettingScope) {
    Spacer(Modifier.height(14.dp))
    SectionHint(R.string.settings_mode_text)
    val (mode, others) = settingsOn(SettingsPlace.WORK).partition { it.name == R.string.mode_group }
    for (setting in mode) (setting.control as? Control.Panel)?.draw?.invoke(scope)
    SettingsCard(Modifier.padding(top = 12.dp)) {
        for (setting in others) {
            PageSwitch(setting, scope)
            (setting.control as? Control.Panel)?.draw?.invoke(scope)
        }
    }
}

@Composable
private fun UndoPage(state: SettingsState, onDelete: () -> Unit) {
    var deleting by rememberSaveable { mutableStateOf(false) }
    val size = Formatter.formatShortFileSize(LocalContext.current, state.undoBytes)
    SettingsCard(
        Modifier.padding(top = 14.dp).ringedAs(R.string.settings_undo_delete, CardShape),
    ) {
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
            val shape = segmentedShape(index, state.requirements.size)
            RequirementRow(
                status,
                onFix,
                shape,
                Modifier.ringedAs(status.step.requirementName, shape),
            )
        }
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

/** The outline of a [SettingsCard]. */
private val CardShape = RoundedCornerShape(28.dp)
