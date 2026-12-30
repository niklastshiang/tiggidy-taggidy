package ng.tshia.tiggidytaggidy.shell.settings

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.identify.KeyStanding
import ng.tshia.tiggidytaggidy.shell.parts.title
import ng.tshia.tiggidytaggidy.shell.status.JobShown
import ng.tshia.tiggidytaggidy.shell.status.Known
import ng.tshia.tiggidytaggidy.shell.status.StatusDetails

/**
 * The tiles of the settings, each with a page of its own, in the order they are shown
 * (SPEC-settings-tiles 1). A [wide] one has a row to itself. The names are part of the saved back
 * stack.
 */
enum class SettingsPlace(@param:StringRes val title: Int, val wide: Boolean = false) {
    BAR(R.string.settings_bar_title, wide = true),
    COVER(R.string.tile_cover),
    LYRICS(R.string.settings_lyrics_title),
    WORK(R.string.settings_work_title, wide = true),
    LEAVE_OUT(R.string.leave_out_folders_title, wide = true),
    GENRE_MOOD(R.string.tile_genre_mood),
    ACOUSTID(R.string.settings_acoustid_title),
    LOOK(R.string.tile_look, wide = true),
    BACKUP(R.string.tile_backup, wide = true),
    UNDO(R.string.settings_undo_title),
    RUNNING(R.string.tile_running),
    SETUP(R.string.settings_setup_title),
    ABOUT(R.string.settings_about_title),
}

/** The surface of a place's tile and of the picture at its page's head. */
internal fun SettingsPlace.container(colors: ColorScheme): Color =
    when (this) {
        SettingsPlace.BAR -> colors.primaryContainer
        SettingsPlace.LOOK -> colors.secondaryContainer
        else -> colors.surfaceContainer
    }

/** What is written on [container]. */
internal fun SettingsPlace.onContainer(colors: ColorScheme): Color =
    when (this) {
        SettingsPlace.BAR -> colors.onPrimaryContainer
        SettingsPlace.LOOK -> colors.onSecondaryContainer
        else -> colors.onSurface
    }

/**
 * The rows of tiles for [state]: a wide tile alone, the others in pairs, and one that has no
 * neighbour (AcoustID is left out in a build without the app's key) alone, too. With [large]
 * letters every tile is alone: half the width breaks "Rückgängig" in two.
 */
internal fun tileRows(state: SettingsState, large: Boolean = false): List<List<SettingsPlace>> {
    val rows = mutableListOf<List<SettingsPlace>>()
    for (place in SettingsPlace.entries) {
        if (place == SettingsPlace.ACOUSTID && state.acoustId == null) continue
        val open = rows.lastOrNull()?.singleOrNull()?.takeIf { !it.wide }
        if (large || place.wide || open == null) rows += listOf(place)
        else rows[rows.lastIndex] = listOf(open, place)
    }
    return rows
}

/** The one line of a tile: how it is set now. */
@Composable
internal fun SettingsPlace.line(state: SettingsState, details: StatusDetails?): String =
    when (this) {
        SettingsPlace.BAR -> {
            val on = state.bar.count { it.on }
            val all = state.bar.size
            if (on == all) pluralStringResource(R.plurals.tile_bar_all, all, all)
            else pluralStringResource(R.plurals.tile_bar_some, all, on, all)
        }
        SettingsPlace.COVER ->
            if (state.coverImprove) {
                stringResource(
                    R.string.tile_cover_line,
                    stringResource(state.coverQuality.label),
                    state.coverQuality.sizeText(),
                )
            } else {
                stringResource(R.string.tile_cover_off)
            }
        SettingsPlace.LYRICS -> stringResource(modelsLine(state.models))
        SettingsPlace.WORK ->
            stringResource(
                R.string.tile_work_line,
                stringResource(state.writeMode.title),
                stringResource(state.interval.label),
            )
        SettingsPlace.LEAVE_OUT -> leftOutLine(state.leftOutFolders, state.leftOutSongs)
        SettingsPlace.GENRE_MOOD -> stringResource(modelsLine(state.genreMood.rows))
        SettingsPlace.ACOUSTID ->
            stringResource(
                when (state.acoustId?.standing) {
                    is KeyStanding.Connected -> R.string.settings_acoustid_connected
                    is KeyStanding.Waiting -> R.string.settings_acoustid_waiting
                    else -> R.string.tile_acoustid_none
                },
            )
        SettingsPlace.LOOK ->
            stringResource(
                when (state.grouping) {
                    Grouping.WEEK -> R.string.tile_look_week
                    Grouping.DAY -> R.string.tile_look_day
                    Grouping.MONTH -> R.string.tile_look_month
                },
                stringResource(state.colours.label),
            )
        SettingsPlace.BACKUP -> backupLine(state.openFolders, state.backupSaved)
        SettingsPlace.UNDO ->
            if (state.hasUndoData) {
                stringResource(
                    R.string.tile_undo_room,
                    Formatter.formatShortFileSize(LocalContext.current, state.undoBytes),
                )
            } else {
                stringResource(R.string.tile_undo_none)
            }
        // Not read yet: nothing is claimed.
        SettingsPlace.RUNNING -> details?.let { stringResource(it.runningLine) }.orEmpty()
        SettingsPlace.SETUP -> {
            val open = state.requirements.count { !it.met }
            if (open == 0) stringResource(R.string.tile_setup_done)
            else stringResource(R.string.tile_setup_open, open)
        }
        SettingsPlace.ABOUT -> stringResource(R.string.tile_about_version, BuildConfig.VERSION_NAME)
    }

/** What is left out: the folders, the songs left out by themselves, or that there is nothing. */
@Composable
private fun leftOutLine(folders: Int, songs: Int): String {
    val folderText = pluralStringResource(R.plurals.leave_out_folders, folders, folders)
    val songText = pluralStringResource(R.plurals.leave_out_songs, songs, songs)
    val what =
        when {
            folders > 0 && songs > 0 ->
                stringResource(R.string.leave_out_both, folderText, songText)
            folders > 0 -> folderText
            songs > 0 -> songText
            else -> return stringResource(R.string.tile_leave_out_none)
        }
    return stringResource(R.string.leave_out_is_out, what)
}

/** That folders of the restored backup are [open], or the day of the last one [saved]. */
@Composable
private fun backupLine(open: Int, saved: Long?): String =
    when {
        open > 0 -> pluralStringResource(R.plurals.tile_backup_open, open, open)
        saved != null -> stringResource(R.string.tile_backup_last, dayText(saved))
        else -> stringResource(R.string.tile_backup_none)
    }

/** The day of [millis], with the year only when it is another one. */
@Composable
internal fun dayText(millis: Long): String =
    DateUtils.formatDateTime(LocalContext.current, millis, DateUtils.FORMAT_SHOW_DATE)

/** Where the models of [rows] stand together: a failure first, then what is still to come. */
@StringRes
private fun modelsLine(rows: List<ModelRow>): Int {
    val conditions = rows.map { it.condition }
    return when {
        conditions.any { it is ModelCondition.Failed } -> R.string.tile_models_failed
        conditions.all { it == ModelCondition.Ready } -> R.string.tile_models_ready
        conditions.any { it == ModelCondition.Waiting || it is ModelCondition.Partial } ->
            R.string.tile_models_waiting
        else -> R.string.tile_models_missing
    }
}

/** Whether the app is at work now: the timing and listening, or a run. */
internal val StatusDetails.atWork: Boolean
    get() = serviceBusy || runsNow

private val StatusDetails.serviceBusy: Boolean
    get() = serviceAtWork == Known.Value(true)

private val StatusDetails.runsNow: Boolean
    get() = jobs.any { it.shown == Known.Value(JobShown.RUNNING) }

@get:StringRes
private val StatusDetails.runningLine: Int
    get() =
        when {
            serviceBusy -> R.string.status_details_service_busy
            runsNow -> R.string.tile_running_job
            else -> R.string.tile_running_none
        }
