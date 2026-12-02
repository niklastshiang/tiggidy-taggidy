package ng.tshia.tiggidytaggidy.shell.setup

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import ng.tshia.tiggidytaggidy.R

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
