package ng.tshia.tiggidytaggidy.shell.setup

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.GrantPath
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.models.ModelGroup

/** The nine steps of the first setup, in order (SPEC-app-shell, *First start*). */
enum class SetupStep(val requirement: Requirement?) {
    READ_MEDIA_AUDIO(Requirement.READ_MEDIA_AUDIO),
    ACCESS_MEDIA_LOCATION(Requirement.ACCESS_MEDIA_LOCATION),

    /**
     * "Shall I just do it, or ask first?" (SPEC-suggestions 18): before any file can be written.
     */
    WRITE_MODE(null),

    /**
     * "What does a song need to get on your stage?" (SPEC-setup-bar): the bar's items, asked before
     * the permissions.
     */
    BAR(null),
    MANAGE_MEDIA(Requirement.MANAGE_MEDIA),
    POST_NOTIFICATIONS(Requirement.POST_NOTIFICATIONS),

    /** GrapheneOS's Network permission. */
    NETWORK(Requirement.INTERNET),

    /** The battery setting "Unrestricted". */
    BATTERY(null),

    /** The consent to the lyrics' model download. */
    MODELS(null),

    /**
     * The consent to the genre-and-mood model download, with its own licence (SPEC-genre-mood 10).
     */
    GENRE_MOOD_MODELS(null),
}

/** What the setup reads from the system; the one input of [stepStatuses]. */
data class SetupFacts(
    /** `library`'s state of the permissions, and whether the device runs GrapheneOS. */
    val permissions: PermissionState,
    /** Battery optimisation is off for the app. */
    val batteryExempt: Boolean,
    /** Every model file is ready. */
    val modelsReady: Boolean,
    /** The user agreed to the model download. */
    val modelsConsented: Boolean,
    /** The size in bytes of the model files the download has to fetch: at first, all of them. */
    val modelBytes: Long,
    /** The bytes of those files already on the disk (finished files and part files). */
    val modelBytesOnDisk: Long = 0L,
    /**
     * How many files that is when it is only a part of them, as after an update that brings a new
     * model; 0 when it is all (SPEC-lyrics-speed 16).
     */
    val modelsPart: Int = 0,
    /** Why the last download attempt failed; null when it did not. */
    val modelFailure: String? = null,
    /** Every file of the genre-and-mood models is ready. */
    val genreMoodReady: Boolean = false,
    /** The user agreed to the genre-and-mood download (its own consent). */
    val genreMoodConsented: Boolean = false,
    /** The size of the genre-and-mood model files in bytes. */
    val genreMoodBytes: Long = 0L,
    /** The bytes of the genre-and-mood files already on the disk. */
    val genreMoodOnDisk: Long = 0L,
    /** Why the last genre-and-mood download attempt failed; null when it did not. */
    val genreMoodFailure: String? = null,
    /** The owner has chosen between "Just do it" and "Ask first" (stored). */
    val modeChosen: Boolean = false,
    /**
     * The items on the bar as the settings store holds them (the cover while either switch is on).
     */
    val bar: Set<BarItem> = BarChoice.DEFAULT.items,
    /** The owner has answered the bar step (`bar_chosen`, stored in the setup's own store). */
    val barChosen: Boolean = false,
    /** The switch "Download models on mobile data too", for both groups. */
    val modelsMetered: Boolean = false,
    /** The downloads may use the network there is now (SPEC-models-mobile 6). */
    val modelsMayRun: Boolean = true,
)

/** What the button of a step does. The screen starts the dialog or opens the page. */
sealed interface Fix {
    /** Ask for [permission] in the system's runtime dialog. */
    data class RequestPermission(val permission: String) : Fix

    /** The choice between "Just do it" and "Ask first": the screen holds the choice. */
    data object ChooseMode : Fix

    /** The choice of the bar's items: the screen holds the choice. */
    data object ChooseBar : Fix

    /** Open Settings, "Media management apps". */
    data object ManageMediaSettings : Fix

    /**
     * Open the app's own Settings page: for the Network permission and the battery setting, and for
     * a runtime permission Android no longer asks for after two refusals.
     */
    data object AppSettings : Fix

    /**
     * Ask for the consent to download [totalBytes] bytes of models, on an unmetered network only
     * ([wifiOnly]) or, with the owner's switch on, on any; [consented] when the user already agreed
     * and the download is yet to finish; then [onDisk] bytes say whether any have arrived, and
     * [failure] why the last attempt failed.
     */
    data class DownloadModels(
        val totalBytes: Long,
        val wifiOnly: Boolean,
        val consented: Boolean,
        val onDisk: Long = 0L,
        val failure: String? = null,
        /** The group of files this consent and download are for. */
        val group: ModelGroup = ModelGroup.LYRICS,
        /** How many files are to be fetched when they are only a part of the group; 0: all. */
        val part: Int = 0,
        /** The download may use the network there is now; false also without one. */
        val mayRun: Boolean = true,
    ) : Fix {
        /** Bytes have arrived and more are to come: what the download bar shows. */
        val underWay: Boolean
            get() = consented && failure == null && onDisk > 0
    }
}

/** One step of the setup: whether it is [met] and what its button does ([fix]). */
data class StepStatus(val step: SetupStep, val met: Boolean, val fix: Fix)

/** After this many refusals Android no longer shows a runtime dialog (library-5). */
const val REFUSALS_BEFORE_SETTINGS = 2

/**
 * The state of every step that applies, in order, from [facts]; [refusals] says how often the user
 * refused a step's runtime dialog. The setup's steps and the list's notices both read this, so they
 * cannot disagree (SPEC-app-shell).
 *
 * The Network step applies on GrapheneOS and wherever the permission is off (nothing in the code
 * says more than `library`'s GrapheneOS check, which rests on one system package, so a phone that
 * check misses still gets the step when it matters).
 */
fun stepStatuses(facts: SetupFacts, refusals: (SetupStep) -> Int = { 0 }): List<StepStatus> =
    SetupStep.entries.mapNotNull { step ->
        val requirement = step.requirement
        val met =
            when (step) {
                SetupStep.BATTERY -> facts.batteryExempt
                SetupStep.MODELS -> facts.modelsReady
                SetupStep.GENRE_MOOD_MODELS -> facts.genreMoodReady
                SetupStep.WRITE_MODE -> facts.modeChosen
                SetupStep.BAR -> facts.barChosen
                else -> facts.permissions.granted[requirement] == true
            }
        if (step == SetupStep.NETWORK && !facts.permissions.grapheneOs && met) {
            return@mapNotNull null
        }
        // A model step applies only while the bar asks for what it downloads (SPEC-setup-bar 6).
        if (step == SetupStep.MODELS && BarItem.SYNCED_LYRICS !in facts.bar) {
            return@mapNotNull null
        }
        if (
            step == SetupStep.GENRE_MOOD_MODELS &&
                BarItem.SUBGENRE !in facts.bar &&
                BarItem.MOOD !in facts.bar
        ) {
            return@mapNotNull null
        }
        val fix: Fix =
            when {
                step == SetupStep.BATTERY -> Fix.AppSettings
                step == SetupStep.WRITE_MODE -> Fix.ChooseMode
                step == SetupStep.BAR -> Fix.ChooseBar
                step == SetupStep.MODELS ->
                    Fix.DownloadModels(
                        facts.modelBytes,
                        wifiOnly = !facts.modelsMetered,
                        facts.modelsConsented,
                        facts.modelBytesOnDisk,
                        facts.modelFailure,
                        part = facts.modelsPart,
                        mayRun = facts.modelsMayRun,
                    )
                step == SetupStep.GENRE_MOOD_MODELS ->
                    Fix.DownloadModels(
                        facts.genreMoodBytes,
                        wifiOnly = !facts.modelsMetered,
                        facts.genreMoodConsented,
                        facts.genreMoodOnDisk,
                        facts.genreMoodFailure,
                        ModelGroup.GENRE_MOOD,
                        mayRun = facts.modelsMayRun,
                    )
                requirement == null -> Fix.AppSettings
                requirement.grant == GrantPath.MANAGE_MEDIA_SETTINGS -> Fix.ManageMediaSettings
                requirement.grant == GrantPath.APP_SETTINGS -> Fix.AppSettings
                refusals(step) >= REFUSALS_BEFORE_SETTINGS -> Fix.AppSettings
                else -> Fix.RequestPermission(requirement.permission)
            }
        StepStatus(step, met, fix)
    }

/**
 * The steps that are not met: the list's notices, each with what fixes it. The mode step is not
 * one: an update from release 6 never saw it and stays automatic, and the owner is asked once, in
 * the setup (SPEC-suggestions 18). Nor is the bar step: an update keeps its bar and never saw it
 * (SPEC-setup-bar 8).
 */
fun missingSteps(statuses: List<StepStatus>): List<StepStatus> = statuses.filter {
    !it.met && it.step != SetupStep.WRITE_MODE && it.step != SetupStep.BAR
}
