package ng.tshia.tiggidytaggidy.shell.setup

import android.text.format.Formatter
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.settings.failedNextStep
import ng.tshia.tiggidytaggidy.shell.settings.failedReason

/** The texts and the icon of one setup step, all from resources (the drawing, `Setup.dc.html`). */
internal data class StepTexts(
    @StringRes val title: Int,
    @StringRes val text: Int,
    /** The button while the step is not met. */
    @StringRes val action: Int,
    @StringRes val stateOff: Int,
    @StringRes val stateOn: Int,
    @StringRes val hintLabel: Int?,
    @StringRes val hint: Int?,
    @DrawableRes val icon: Int,
    /** A sentence of its own under [text], for the steps that need one. */
    @StringRes val note: Int? = null,
    /** Instead of [text] while the models may be downloaded on mobile data. */
    @StringRes val textMetered: Int = text,
)

internal val SetupStep.texts: StepTexts
    get() =
        when (this) {
            SetupStep.READ_MEDIA_AUDIO ->
                StepTexts(
                    R.string.setup_music_title,
                    R.string.setup_music_text,
                    R.string.setup_music_action,
                    R.string.setup_music_state_off,
                    R.string.setup_music_state_on,
                    null,
                    null,
                    R.drawable.ic_setup_music,
                )
            SetupStep.ACCESS_MEDIA_LOCATION ->
                StepTexts(
                    R.string.setup_location_title,
                    R.string.setup_location_text,
                    R.string.setup_location_action,
                    R.string.setup_location_state_off,
                    R.string.setup_location_state_on,
                    R.string.setup_location_hint_label,
                    R.string.setup_location_hint,
                    R.drawable.ic_setup_location,
                )
            SetupStep.WRITE_MODE ->
                StepTexts(
                    R.string.setup_mode_title,
                    R.string.setup_mode_text,
                    R.string.setup_continue,
                    R.string.setup_mode_state_off,
                    R.string.setup_mode_state_on,
                    null,
                    null,
                    R.drawable.ic_setup_mode,
                )
            SetupStep.BAR ->
                StepTexts(
                    R.string.setup_bar_title,
                    R.string.setup_bar_text,
                    R.string.setup_continue,
                    R.string.setup_bar_state_off,
                    R.string.setup_bar_state_on,
                    null,
                    null,
                    R.drawable.ic_setup_bar,
                )
            SetupStep.MANAGE_MEDIA ->
                StepTexts(
                    R.string.setup_manage_title,
                    R.string.setup_manage_text,
                    R.string.setup_manage_action,
                    R.string.setup_manage_state_off,
                    R.string.setup_manage_state_on,
                    R.string.setup_manage_hint_label,
                    R.string.setup_manage_hint,
                    R.drawable.ic_setup_manage,
                )
            SetupStep.POST_NOTIFICATIONS ->
                StepTexts(
                    R.string.setup_notifications_title,
                    R.string.setup_notifications_text,
                    R.string.setup_notifications_action,
                    R.string.setup_notifications_state_off,
                    R.string.setup_notifications_state_on,
                    null,
                    null,
                    R.drawable.ic_setup_notifications,
                )
            SetupStep.NETWORK ->
                StepTexts(
                    R.string.setup_network_title,
                    R.string.setup_network_text,
                    R.string.setup_action_app_settings,
                    R.string.setup_network_state_off,
                    R.string.setup_network_state_on,
                    R.string.setup_network_hint_label,
                    R.string.setup_network_hint,
                    R.drawable.ic_setup_network,
                )
            SetupStep.BATTERY ->
                StepTexts(
                    R.string.setup_battery_title,
                    R.string.setup_battery_text,
                    R.string.setup_battery_action,
                    R.string.setup_battery_state_off,
                    R.string.setup_battery_state_on,
                    null,
                    null,
                    R.drawable.ic_setup_battery,
                )
            SetupStep.MODELS ->
                StepTexts(
                    R.string.setup_models_title,
                    R.string.setup_models_text,
                    R.string.setup_models_action,
                    R.string.setup_models_state_off,
                    R.string.setup_models_state_on,
                    null,
                    null,
                    R.drawable.ic_setup_models,
                    R.string.models_licences,
                    R.string.setup_models_text_metered,
                )
            SetupStep.GENRE_MOOD_MODELS ->
                StepTexts(
                    R.string.setup_genre_mood_title,
                    R.string.setup_genre_mood_text,
                    R.string.setup_models_action,
                    R.string.setup_models_state_off,
                    R.string.setup_models_state_on,
                    null,
                    null,
                    R.drawable.ic_setup_genre_mood,
                    R.string.setup_genre_mood_licence,
                    R.string.setup_genre_mood_text_metered,
                )
        }

/**
 * Whether the step's hint card shows. The media-location hint (what Android shows) is for everyone;
 * the two GrapheneOS hints only on GrapheneOS ([grapheneOs]).
 */
internal fun SetupStep.showsHint(grapheneOs: Boolean): Boolean =
    when (this) {
        SetupStep.ACCESS_MEDIA_LOCATION -> true
        SetupStep.MANAGE_MEDIA,
        SetupStep.NETWORK -> grapheneOs
        else -> false
    }

/**
 * Where a consented download stands: "Failed: <reason>", "Downloading: 120 MB of 382 MB" once bytes
 * are on the disk, "Waiting for a network without a data limit" (or just "for a network", when any
 * will do) while none have arrived, with the size when only a part of the group is to come, and
 * with what is left when the download began and may not use the network there is now
 * (SPEC-app-shell, *First start*; SPEC-lyrics-speed 16; SPEC-models-mobile 6).
 */
@Composable
fun Fix.DownloadModels.progressText(): String {
    val context = LocalContext.current
    return when {
        failure != null -> failedReason(failure) + ". " + failedNextStep(failure, !wifiOnly)
        onDisk > 0 && (mayRun || onDisk >= totalBytes) ->
            stringResource(
                R.string.setup_models_state_downloading,
                Formatter.formatShortFileSize(context, onDisk),
                Formatter.formatShortFileSize(context, totalBytes),
            )
        part > 0 || onDisk > 0 ->
            stringResource(
                if (wifiOnly) R.string.setup_models_state_waiting_part
                else R.string.setup_models_state_waiting_part_metered,
                Formatter.formatShortFileSize(context, totalBytes - onDisk),
            )
        else ->
            stringResource(
                if (wifiOnly) R.string.setup_models_state_waiting
                else R.string.setup_models_state_waiting_metered,
            )
    }
}
