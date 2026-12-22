package ng.tshia.tiggidytaggidy.shell.setup

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import ng.tshia.tiggidytaggidy.R

/**
 * From this many songs on, the sentence says that the work takes many nights (the owner,
 * 2026-12-22).
 */
internal const val MANY_NIGHTS_FROM = 100

/** Which sentence the mode step says about the songs already on the phone. */
internal sealed interface ExistingNote {
    /** The switch is off: only new songs are worked on. */
    data object Off : ExistingNote

    /** The number is not known, or zero (a scope that hides the files may say zero): no number. */
    data object Unknown : ExistingNote

    /** 1 to 99 songs: the number, and no claim about time. */
    data class Few(val count: Int) : ExistingNote

    /** 100 songs or more: the number, and "many nights". */
    data class Many(val count: Int) : ExistingNote
}

/**
 * The sentence for the switch [on] and the [count] of songs read from the media store; a number is
 * named only when it is above zero (SPEC-says-what-it-does 2).
 */
internal fun existingNote(on: Boolean, count: Int?): ExistingNote =
    when {
        !on -> ExistingNote.Off
        count == null || count <= 0 -> ExistingNote.Unknown
        count < MANY_NIGHTS_FROM -> ExistingNote.Few(count)
        else -> ExistingNote.Many(count)
    }

/** The sentence's words. */
@Composable
internal fun ExistingNote.text(): String =
    when (this) {
        ExistingNote.Off -> stringResource(R.string.setup_existing_note_off)
        ExistingNote.Unknown -> stringResource(R.string.setup_existing_note_unknown)
        is ExistingNote.Few -> pluralStringResource(R.plurals.setup_existing_note_few, count, count)
        is ExistingNote.Many ->
            pluralStringResource(R.plurals.setup_existing_note_many, count, count)
    }
