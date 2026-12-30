package ng.tshia.tiggidytaggidy.shell.settings

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.texts
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TextThickness

/** The sub-line under an item's switch (the drawing's wording, per item). */
@get:StringRes
internal val BarItem.subLine: Int
    get() =
        when (this) {
            BarItem.ALBUM,
            BarItem.TRACK_NUMBER -> R.string.settings_sub_fills
            BarItem.TITLE -> R.string.settings_sub_title
            BarItem.ARTIST -> R.string.settings_sub_artist
            BarItem.ALBUM_ARTIST -> R.string.settings_sub_album_artist
            BarItem.DISC_NUMBER -> R.string.settings_sub_disc
            BarItem.LOUDNESS -> R.string.settings_sub_loudness
            BarItem.YEAR -> R.string.settings_sub_year
            BarItem.COVER -> R.string.settings_cover_fill_sub
            BarItem.SUBGENRE -> R.string.settings_sub_subgenre
            BarItem.MOOD -> R.string.settings_sub_mood
            BarItem.BPM -> R.string.settings_sub_bpm
            BarItem.SYNCED_LYRICS -> R.string.settings_sub_lyrics
            BarItem.QUALITY -> R.string.settings_sub_quality
        }

/**
 * Whether the item is drawn bold in the primary colour: the app fills it from the tags' own lookups
 * or measures it when it is empty (the basic tags and the cover since release 3, the BPM since
 * release 4, the album artist, the disc and the loudness since release 10). The others are looked
 * up or heard with a model, or only checked. The settings' legend (`settings_bar_legend`) says so
 * in words and describes this set and nothing more.
 */
internal val BarItem.isFilled: Boolean
    get() =
        this in
            setOf(
                BarItem.TITLE,
                BarItem.ARTIST,
                BarItem.ALBUM,
                BarItem.YEAR,
                BarItem.TRACK_NUMBER,
                BarItem.COVER,
                BarItem.BPM,
                BarItem.ALBUM_ARTIST,
                BarItem.DISC_NUMBER,
                BarItem.LOUDNESS,
            )

/** The sub-line of the item's switch. */
@Composable internal fun BarItem.subLineText(): String = stringResource(subLine)

/** The size under a cover quality's name, "800 × 800". */
@Composable
internal fun CoverQuality.sizeText(): String = stringResource(R.string.settings_cover_size, minPx)

/** The interval as the slider and its end labels write it. */
@get:StringRes
internal val CheckInterval.label: Int
    get() =
        when (this) {
            CheckInterval.MIN_15 -> R.string.settings_interval_15
            CheckInterval.HOUR_1 -> R.string.settings_interval_60
            CheckInterval.HOUR_4 -> R.string.settings_interval_240
            CheckInterval.HOUR_12 -> R.string.settings_interval_720
            CheckInterval.DAY_1 -> R.string.settings_interval_1440
            CheckInterval.WEEK_1 -> R.string.settings_interval_10080
        }

/** The grouping's button text. */
@get:StringRes
internal val Grouping.label: Int
    get() =
        when (this) {
            Grouping.WEEK -> R.string.settings_grouping_week
            Grouping.DAY -> R.string.settings_grouping_day
            Grouping.MONTH -> R.string.settings_grouping_month
        }

/** The size on the button of a cover limit. */
@get:StringRes
internal val CoverLimit.label: Int
    get() =
        when (this) {
            CoverLimit.PX_1200 -> R.string.settings_cover_limit_1200
            CoverLimit.PX_1500 -> R.string.settings_cover_limit_1500
            CoverLimit.PX_2000 -> R.string.settings_cover_limit_2000
        }

/** The cover quality's name on its button; the size is [CoverQuality.minPx]. */
@get:StringRes
internal val CoverQuality.label: Int
    get() =
        when (this) {
            CoverQuality.OKAY -> R.string.settings_cover_okay
            CoverQuality.NICE -> R.string.settings_cover_nice
            CoverQuality.HUGE -> R.string.settings_cover_huge
        }

/** The thickness's name on its button. */
@get:StringRes
internal val TextThickness.label: Int
    get() =
        when (this) {
            TextThickness.LIGHT -> R.string.settings_thickness_light
            TextThickness.MEDIUM -> R.string.settings_thickness_medium
            TextThickness.BOLD -> R.string.settings_thickness_bold
        }

/** The colour source's name on its button. */
@get:StringRes
internal val ColourSource.label: Int
    get() =
        when (this) {
            ColourSource.ORIGINAL -> R.string.settings_colours_original
            ColourSource.MATERIAL_YOU -> R.string.settings_colours_material_you
            ColourSource.OWN -> R.string.settings_colours_own
        }

/**
 * The names of the own colour's twelve blocks, in the order of [ColourBlocks], as the picker's
 * state description and the label next to it say them.
 */
internal val colourBlockNames: List<Int> =
    listOf(
        R.string.settings_hue_red,
        R.string.settings_hue_orange,
        R.string.settings_hue_amber,
        R.string.settings_hue_olive,
        R.string.settings_hue_green,
        R.string.settings_hue_mint,
        R.string.settings_hue_teal,
        R.string.settings_hue_cyan,
        R.string.settings_hue_blue,
        R.string.settings_hue_violet,
        R.string.settings_hue_purple,
        R.string.settings_hue_pink,
    )

/** The requirement's name in the setup list. */
@get:StringRes
internal val SetupStep.requirementName: Int
    get() =
        when (this) {
            SetupStep.READ_MEDIA_AUDIO -> R.string.requirement_read_media_audio
            SetupStep.ACCESS_MEDIA_LOCATION -> R.string.requirement_access_media_location
            SetupStep.WRITE_MODE -> R.string.mode_group
            SetupStep.BAR -> R.string.settings_bar_title
            SetupStep.MANAGE_MEDIA -> R.string.requirement_manage_media
            SetupStep.POST_NOTIFICATIONS -> R.string.requirement_post_notifications
            SetupStep.NETWORK -> R.string.requirement_internet
            SetupStep.BATTERY -> R.string.settings_requirement_battery
            SetupStep.MODELS -> R.string.settings_models_title
            SetupStep.GENRE_MOOD_MODELS -> R.string.settings_genre_mood_title
        }

/**
 * The state under a requirement's name in the settings list. The name is already above it, so the
 * network and the battery say only the state, not "Network: on" again (setup keeps the long form
 * under its long title).
 */
@StringRes
internal fun SetupStep.requirementState(met: Boolean): Int =
    when (this) {
        SetupStep.NETWORK ->
            if (met) R.string.settings_requirement_network_state_on
            else R.string.settings_requirement_network_state_off
        SetupStep.BATTERY ->
            if (met) R.string.settings_requirement_battery_state_on
            else R.string.settings_requirement_battery_state_off
        else -> if (met) texts.stateOn else texts.stateOff
    }

/** A model's name. */
@get:StringRes
internal val ModelGroup.nameRes: Int
    get() =
        when (this) {
            ModelGroup.ALIGNER -> R.string.settings_model_aligner
            ModelGroup.SEPARATION -> R.string.settings_model_separation
            ModelGroup.MOOD -> R.string.settings_gm_mood
            ModelGroup.GENRE -> R.string.settings_gm_genre
        }

/**
 * What to do about a failed download, as the second sentence of the row; null when it did not fail.
 */
@Composable
internal fun ModelRow.nextStep(): String? =
    (condition as? ModelCondition.Failed)?.let { failedNextStep(it.reason, metered) }

/** "356 MB · Ready", "85 MB · Not downloaded": the size, then where the model stands. */
@Composable
internal fun ModelRow.line(): String {
    val context = LocalContext.current
    val condition = condition
    val state =
        when (condition) {
            ModelCondition.Ready -> stringResource(R.string.settings_model_ready)
            ModelCondition.Missing -> stringResource(R.string.settings_model_missing)
            ModelCondition.Waiting ->
                stringResource(
                    if (metered) R.string.setup_models_state_waiting_metered
                    else R.string.setup_models_state_waiting,
                )
            is ModelCondition.Partial ->
                stringResource(
                    R.string.settings_model_partial,
                    Formatter.formatShortFileSize(context, condition.done),
                    Formatter.formatShortFileSize(context, condition.total),
                )
            is ModelCondition.Failed -> failedReason(condition.reason)
        }
    return stringResource(
        R.string.settings_model_line,
        Formatter.formatShortFileSize(context, bytes),
        state,
    )
}
