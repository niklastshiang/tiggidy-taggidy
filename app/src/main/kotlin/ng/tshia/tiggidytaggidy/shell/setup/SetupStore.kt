package ng.tshia.tiggidytaggidy.shell.setup

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * What the setup keeps across starts: whether it was finished, and how often the user refused each
 * step's runtime dialog (so a refusal two starts ago still counts: Android asks no more after two,
 * library-5). Its own preferences; not a setting of the owner.
 */
class SetupStore(private val prefs: SharedPreferences) {

    /** Whether the setup ran through to its end (after the last step, the scan). */
    var finished: Boolean
        get() = prefs.getBoolean(FINISHED_KEY, false)
        set(value) = prefs.edit { putBoolean(FINISHED_KEY, value) }

    /** How often [step]'s runtime dialog was refused. */
    fun refusals(step: SetupStep): Int = prefs.getInt(refusalKey(step), 0)

    /** Counts one more refusal of [step]'s runtime dialog. */
    fun recordRefusal(step: SetupStep) = prefs.edit { putInt(refusalKey(step), refusals(step) + 1) }

    private fun refusalKey(step: SetupStep) = "refusals_${step.name}"

    private companion object {
        const val FINISHED_KEY = "finished"
    }
}

/** The store on the app's "setup" preferences. */
fun setupStore(context: Context) =
    SetupStore(context.getSharedPreferences("setup", Context.MODE_PRIVATE))
