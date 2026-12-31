package ng.tshia.tiggidytaggidy.shell.settings

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.nameRes
import ng.tshia.tiggidytaggidy.shell.parts.LinkRow
import ng.tshia.tiggidytaggidy.shell.parts.WriteModeChoice
import ng.tshia.tiggidytaggidy.shell.parts.WriteModeStyle
import ng.tshia.tiggidytaggidy.shell.parts.asLabel
import ng.tshia.tiggidytaggidy.shell.parts.screenLocale
import ng.tshia.tiggidytaggidy.shell.parts.title
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.status.StatusDetails
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TextThickness
import ng.tshia.tiggidytaggidy.shell.update.lookLine

/** What a setting is drawn from and reports to, on its page and in the search. */
internal class SettingScope(
    val state: SettingsState,
    val actions: PageActions,
    val modeSwitch: ModeSwitch = ModeSwitch(),
    val details: StatusDetails? = null,
)

/** How a setting is changed. */
internal sealed interface Control {
    /** A switch: whether it is [on], what a tap does, and the text under its name. */
    class Toggle(
        val on: (SettingsState) -> Boolean,
        val change: (PageActions) -> (Boolean) -> Unit,
        val fills: Boolean = false,
        val sub: (SettingsState) -> Int,
    ) : Control

    /**
     * Several [choices] as [draw] lays them out. [named] says that it writes its name itself,
     * [card] that the search puts a surface behind it.
     */
    class Panel(
        val choices: List<Int>,
        val named: Boolean = false,
        val card: Boolean = true,
        val draw: @Composable (SettingScope) -> Unit,
    ) : Control

    /** Only its page has it; the search leads there and says with [line] how it stands. */
    class Way(val line: @Composable (SettingScope) -> String) : Control
}

/**
 * One setting: the [place] it is on, its [name], its [control], [words] people may type for it that
 * no screen shows, and every text [below] its name that it can have.
 */
internal class Setting(
    val place: SettingsPlace,
    @param:StringRes val name: Int,
    val control: Control,
    @param:StringRes val words: Int? = null,
    val below: List<Int> = emptyList(),
    /** Whether this app and phone have it. */
    val offered: (SettingsState) -> Boolean = { true },
) {
    /** What the search looks into, in the language of [resources]. */
    fun texts(resources: Resources): FindTexts =
        FindTexts(
            name = resources.getString(name),
            page = resources.getString(place.title),
            choices =
                (control as? Control.Panel)?.choices.orEmpty().map { resources.getString(it) },
            words = words?.let { resources.getString(it) }.orEmpty(),
            below = below.map { resources.getString(it) },
        )
}

/**
 * The one switch for the downloads of both groups; the genre and mood page draws it too. It stands
 * above [settingsList], which holds it: a file's values are made in their order.
 */
internal val modelsMeteredSetting =
    Setting(
        SettingsPlace.LYRICS,
        R.string.settings_models_metered,
        Control.Toggle({ it.modelsMetered }, { it.modelsMetered }) {
            if (it.modelsMetered) R.string.settings_models_metered_on
            else R.string.settings_models_metered_off
        },
        R.string.find_metered,
        listOf(R.string.settings_models_metered_on, R.string.settings_models_metered_off),
    )

/**
 * Every setting, once (SPEC-settings-search 11), in the order of the pages. The pages and the
 * search both draw from here; a new setting is added here and its page shows it.
 */
internal val settingsList: List<Setting> =
    BarItem.entries.map(::barSetting) +
        coverSettings +
        lyricsSettings +
        workSettings +
        listOf(
            Setting(
                SettingsPlace.LEAVE_OUT,
                R.string.leave_out_folders_title,
                pageLine(SettingsPlace.LEAVE_OUT),
                R.string.find_leave_out,
                listOf(R.string.folders_work_title, R.string.folders_exceptions),
            ),
            Setting(
                SettingsPlace.GENRE_MOOD,
                R.string.settings_genre_mood_title,
                pageLine(SettingsPlace.GENRE_MOOD),
                R.string.find_models,
                listOf(
                    R.string.settings_model_delete,
                    R.string.list_download,
                    R.string.settings_models_metered,
                ),
            ),
            Setting(
                SettingsPlace.ACOUSTID,
                R.string.settings_acoustid_what,
                pageLine(SettingsPlace.ACOUSTID),
                R.string.find_acoustid,
                listOf(
                    R.string.settings_acoustid_connect,
                    R.string.settings_acoustid_paste,
                    R.string.settings_acoustid_remove,
                ),
                offered = { it.acoustId != null },
            ),
        ) +
        lookSettings +
        listOf(
            Setting(
                SettingsPlace.BACKUP,
                R.string.tile_backup,
                pageLine(SettingsPlace.BACKUP),
                R.string.find_backup,
                listOf(
                    R.string.backup_save_title,
                    R.string.backup_save_text,
                    R.string.backup_key,
                    R.string.backup_save,
                    R.string.backup_restore,
                    R.string.backup_restore_text,
                    R.string.backup_open,
                    R.string.backup_undo_title,
                    R.string.backup_undo,
                ),
            ),
            Setting(
                SettingsPlace.UNDO,
                R.string.settings_undo_delete,
                pageLine(SettingsPlace.UNDO),
                R.string.find_undo,
            ),
            Setting(
                SettingsPlace.RUNNING,
                R.string.settings_status_title,
                pageLine(SettingsPlace.RUNNING),
                R.string.find_running,
            ),
        ) +
        SetupStep.entries.map(::requirement) +
        aboutSettings

/** The settings on the page [place]. */
internal fun settingsOn(place: SettingsPlace): List<Setting> = settingsList.filter {
    it.place == place
}

/** The line of the page's own tile. */
private fun pageLine(place: SettingsPlace) = Control.Way { scope ->
    place.line(scope.state, scope.details)
}

private fun line(@StringRes text: Int) = Control.Way { stringResource(text) }

private fun barSetting(item: BarItem): Setting {
    val cover = item == BarItem.COVER
    return Setting(
        SettingsPlace.BAR,
        // The bar's row of the cover is the switch "Fill in missing covers".
        if (cover) R.string.settings_cover_fill else item.nameRes,
        Control.Toggle(
            on = { state -> state.bar.any { it.item == item && it.on } },
            change = { actions ->
                if (cover) actions.coverFill else { on -> actions.bar(item, on) }
            },
            fills = item.isFilled,
            sub = { item.subLine },
        ),
        when (item) {
            BarItem.TITLE,
            BarItem.ALBUM -> null
            BarItem.ARTIST,
            BarItem.ALBUM_ARTIST -> R.string.find_artist
            BarItem.YEAR -> R.string.find_year
            BarItem.TRACK_NUMBER -> R.string.find_track
            BarItem.DISC_NUMBER -> R.string.find_disc
            BarItem.COVER -> R.string.find_cover
            BarItem.SUBGENRE -> R.string.find_genre
            BarItem.MOOD -> R.string.find_mood
            BarItem.BPM -> R.string.find_bpm
            BarItem.LOUDNESS -> R.string.find_loudness
            BarItem.SYNCED_LYRICS -> R.string.find_lyrics
            BarItem.QUALITY -> R.string.find_quality
        },
        listOf(item.subLine),
    )
}

private val coverSettings: List<Setting>
    get() =
        listOf(
            Setting(
                SettingsPlace.COVER,
                R.string.settings_cover_improve,
                Control.Toggle({ it.coverImprove }, { it.coverImprove }) {
                    R.string.settings_cover_improve_sub
                },
                R.string.find_cover,
                listOf(R.string.settings_cover_improve_sub),
            ),
            Setting(
                SettingsPlace.COVER,
                R.string.settings_cover_title,
                Control.Panel(CoverQuality.entries.map { it.label }) { scope ->
                    ChoiceButtons(
                        R.string.settings_cover_title,
                        CoverQuality.entries,
                        scope.state.coverQuality,
                        { it.label },
                        scope.actions.coverQuality,
                        enabled = scope.state.coverQualityEnabled,
                    ) {
                        it.sizeText()
                    }
                    if (!scope.state.coverQualityEnabled) {
                        PanelNote(R.string.settings_cover_quality_note)
                    }
                },
                R.string.find_cover_size,
            ),
            Setting(
                SettingsPlace.COVER,
                R.string.settings_cover_shrink,
                Control.Toggle({ it.coverShrink }, { it.coverShrink }) {
                    R.string.settings_cover_shrink_sub
                },
                R.string.find_cover_size,
                listOf(R.string.settings_cover_shrink_sub),
            ),
            Setting(
                SettingsPlace.COVER,
                R.string.settings_cover_limit_title,
                Control.Panel(CoverLimit.entries.map { it.label }) { scope ->
                    ChoiceButtons(
                        R.string.settings_cover_limit_title,
                        CoverLimit.entries,
                        scope.state.coverLimit,
                        { it.label },
                        scope.actions.coverLimit,
                        enabled = scope.state.coverShrink,
                    )
                    if (!scope.state.coverShrink) PanelNote(R.string.settings_cover_limit_note)
                },
                R.string.find_cover_size,
            ),
        )

private val lyricsSettings: List<Setting>
    get() =
        listOf(
            Setting(
                SettingsPlace.LYRICS,
                R.string.settings_work_check,
                Control.Toggle({ it.checkLyrics }, { it.checkLyrics }) {
                    R.string.settings_work_check_sub
                },
                R.string.find_lyrics,
                listOf(R.string.settings_work_check_sub),
            ),
            Setting(
                SettingsPlace.LYRICS,
                R.string.clean_up_title,
                line(R.string.clean_up_sub),
                R.string.find_lyrics,
                listOf(R.string.clean_up_sub),
            ),
            Setting(
                SettingsPlace.LYRICS,
                R.string.settings_models_title,
                pageLine(SettingsPlace.LYRICS),
                R.string.find_models,
                listOf(R.string.settings_model_delete, R.string.list_download),
            ),
            modelsMeteredSetting,
        )

private val workSettings: List<Setting>
    get() =
        listOf(
            Setting(
                SettingsPlace.WORK,
                R.string.mode_group,
                Control.Panel(WriteMode.entries.map { it.title }, card = false) { ModePanel(it) },
                R.string.find_mode,
            ),
            Setting(
                SettingsPlace.WORK,
                R.string.settings_work_existing,
                Control.Toggle({ it.workOnExisting }, { it.workOnExisting }) {
                    R.string.settings_work_existing_sub
                },
                R.string.find_existing,
                listOf(R.string.settings_work_existing_sub),
            ),
            Setting(
                SettingsPlace.WORK,
                R.string.settings_interval_title,
                Control.Panel(CheckInterval.entries.map { it.label }, named = true) {
                    IntervalSlider(it.state.interval, it.actions.interval)
                },
                R.string.find_interval,
            ),
            Setting(
                SettingsPlace.WORK,
                R.string.settings_work_metered,
                Control.Toggle({ it.manualMetered }, { it.manualMetered }) {
                    when {
                        it.manualMetered -> R.string.settings_work_metered_on
                        // The other switch is for every run, the owner's too.
                        it.lookupsMetered -> R.string.settings_work_metered_anyway
                        else -> R.string.settings_work_metered_off
                    }
                },
                R.string.find_metered,
                listOf(R.string.settings_work_metered_on, R.string.settings_work_metered_off),
            ),
            Setting(
                SettingsPlace.WORK,
                R.string.settings_lookups_metered,
                Control.Toggle({ it.lookupsMetered }, { it.lookupsMetered }) {
                    if (it.lookupsMetered) R.string.settings_lookups_metered_on
                    else R.string.settings_lookups_metered_off
                },
                R.string.find_metered,
                listOf(
                    R.string.settings_lookups_metered_on,
                    R.string.settings_lookups_metered_off,
                ),
            ),
        )

private val lookSettings: List<Setting>
    get() =
        listOf(
            Setting(
                SettingsPlace.LOOK,
                R.string.settings_colours_title,
                Control.Panel(ColourSource.entries.map { it.label }) {
                    ColoursSection(
                        it.state.colours,
                        it.state.colourBlock,
                        it.actions.colours,
                        it.actions.colourBlock,
                    )
                },
                R.string.find_colours,
            ),
            Setting(
                SettingsPlace.LOOK,
                R.string.settings_thickness_title,
                Control.Panel(TextThickness.entries.map { it.label }) { scope ->
                    ChoiceButtons(
                        R.string.settings_thickness_title,
                        TextThickness.entries,
                        scope.state.textThickness,
                        { it.label },
                        scope.actions.textThickness,
                        ownFont = { it.family },
                    )
                },
                R.string.find_thickness,
            ),
            Setting(
                SettingsPlace.LOOK,
                R.string.settings_grouping_title,
                Control.Panel(Grouping.entries.map { it.label }) { scope ->
                    ChoiceButtons(
                        R.string.settings_grouping_title,
                        listOf(Grouping.WEEK, Grouping.DAY, Grouping.MONTH),
                        scope.state.grouping,
                        { it.label },
                        scope.actions.grouping,
                    )
                },
                R.string.find_grouping,
            ),
        )

private fun requirement(step: SetupStep) =
    Setting(
        SettingsPlace.SETUP,
        step.requirementName,
        Control.Way { scope ->
            val met = scope.state.requirements.any { it.step == step && it.met }
            stringResource(step.requirementState(met))
        },
        if (step == SetupStep.BATTERY) R.string.find_battery else R.string.find_setup,
        listOf(R.string.list_fix),
        offered = { state -> state.requirements.any { it.step == step } },
    )

private val aboutSettings: List<Setting>
    get() =
        listOf(
            Setting(
                SettingsPlace.ABOUT,
                R.string.updates_switch,
                Control.Toggle({ it.updates?.wanted == true }, { it.updatesWanted }) {
                    R.string.updates_switch_sub
                },
                R.string.find_updates,
                listOf(R.string.updates_switch_sub),
                offered = { it.updates != null },
            ),
            Setting(
                SettingsPlace.ABOUT,
                R.string.updates_look,
                Control.Way { scope -> scope.state.updates?.let { lookLine(it) }.orEmpty() },
                R.string.find_updates,
                // The buttons that only some states have.
                listOf(R.string.updates_install, R.string.updates_allow),
                offered = { it.updates != null },
            ),
            Setting(
                SettingsPlace.ABOUT,
                R.string.news_settings_open,
                line(R.string.news_settings_open_sub),
                R.string.find_news,
                listOf(R.string.news_settings_open_sub),
            ),
            Setting(
                SettingsPlace.ABOUT,
                R.string.news_settings_switch,
                Control.Toggle({ it.newsWanted }, { it.newsWanted }) {
                    R.string.news_settings_switch_sub
                },
                R.string.find_news,
                listOf(R.string.news_settings_switch_sub),
            ),
        ) +
            AboutLink.entries.map(::aboutLink) +
            Setting(
                SettingsPlace.ABOUT,
                R.string.licences_title,
                line(R.string.settings_licences_sub),
                R.string.find_licences,
                listOf(R.string.settings_licences_sub),
            )

/** It leaves the app, so the search leads to its row and does not open it. */
private fun aboutLink(link: AboutLink) =
    Setting(
        SettingsPlace.ABOUT,
        link.title,
        line(link.line),
        when (link) {
            AboutLink.REPORT -> R.string.find_report
            AboutLink.TEXTS -> R.string.find_texts
            AboutLink.CODE -> R.string.find_licences
            AboutLink.TELEGRAM -> R.string.find_telegram
            AboutLink.MUSICBRAINZ,
            AboutLink.COVERS,
            AboutLink.LRCLIB,
            AboutLink.ACOUSTID -> R.string.find_sources
        },
        listOf(link.line),
    )

/** The two modes, with the note of the last switch and the question of the next. */
@Composable
private fun ModePanel(scope: SettingScope) {
    Column {
        WriteModeChoice(scope.state.writeMode, scope.actions.writeMode, WriteModeStyle.SETTINGS)
        scope.modeSwitch.note?.let { ModeNoteLine(it, Modifier.padding(top = 8.dp)) }
    }
    scope.modeSwitch.question?.let {
        ModeQuestionDialog(it, scope.actions.confirmModeSwitch, scope.actions.cancelModeSwitch)
    }
}

/** Why the buttons above it do nothing now. */
@Composable
private fun PanelNote(@StringRes text: Int) {
    Text(
        stringResource(text),
        Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
}

/** The setting's name as it is written: with a capital at its start. */
@Composable internal fun Setting.nameText(): String = asLabel(stringResource(name), screenLocale)

/** The switch [toggle] of [setting], on its page or, with the [words] typed, in the search. */
@Composable
internal fun SettingSwitch(
    setting: Setting,
    toggle: Control.Toggle,
    scope: SettingScope,
    modifier: Modifier = Modifier,
    shape: Shape? = null,
    words: List<String> = emptyList(),
) {
    SwitchRow(
        marked(setting.nameText(), words),
        stringResource(toggle.sub(scope.state)),
        toggle.on(scope.state),
        onChange = toggle.change(scope.actions),
        modifier = modifier,
        shape = shape,
        fills = toggle.fills,
    )
}

/** [setting] as the search shows it for [words]: it works here, or [onOpen] leads to it. */
@Composable
internal fun SettingHit(
    setting: Setting,
    words: List<String>,
    scope: SettingScope,
    shape: Shape,
    onOpen: () -> Unit,
) {
    when (val control = setting.control) {
        is Control.Toggle -> SettingSwitch(setting, control, scope, shape = shape, words = words)
        is Control.Way -> LinkRow(setting.nameText(), control.line(scope), shape, onOpen)
        is Control.Panel -> {
            val surface =
                if (control.card) {
                    Modifier.background(MaterialTheme.colorScheme.surfaceContainer, shape)
                        .padding(if (control.named) 0.dp else 12.dp)
                } else {
                    Modifier
                }
            Column(Modifier.fillMaxWidth().then(surface)) {
                if (!control.named) {
                    Text(
                        marked(setting.nameText(), words),
                        Modifier.padding(start = 4.dp, end = 4.dp, bottom = 10.dp),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                    )
                }
                control.draw(scope)
            }
        }
    }
}

/** [text] with the first of the typed [words] that is in it drawn stronger. */
@Composable
private fun marked(text: String, words: List<String>): AnnotatedString {
    val strong = SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight(800))
    return buildAnnotatedString {
        append(text)
        markIn(text, words)?.let { addStyle(strong, it.first, it.last + 1) }
    }
}
