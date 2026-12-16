package ng.tshia.tiggidytaggidy.shell.settings

import ng.tshia.tiggidytaggidy.shell.owner.AcceptAllNumbers

/** What the settings say after a tap on the mode (SPEC-suggestions 7, app-shell-76). */
enum class ModeNoteKind {
    /** Switched to "Ask first". */
    MANUAL,

    /** Switched to "Ask first" while a run of "Accept all" is at work: it goes on. */
    MANUAL_RUN_GOES_ON,

    /** Switched to "Just do it" and the run for the waiting suggestions began. */
    STARTED,

    /** Not switched: a run of "Accept all" is at work. */
    RUN_AT_WORK,

    /** Not switched: what waits could not be counted. */
    COULD_NOT_ASK,

    /** Not switched: the run could not be begun, nothing was written. */
    COULD_NOT_START,

    /** The choice could not be saved: the mode is what it was. */
    COULD_NOT_SAVE,

    /**
     * The run the owner agreed to began, but "Just do it" could not be saved: still "Ask first".
     */
    STARTED_NOT_SAVED,
}

/** A [kind] of note, with the number of [songs] it names where it names one. */
data class ModeNote(val kind: ModeNoteKind, val songs: Int = 0)

/** The question while the owner is asked, and the note of the last switch. */
data class ModeSwitch(val question: AcceptAllNumbers? = null, val note: ModeNote? = null)
