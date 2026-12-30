package ng.tshia.tiggidytaggidy.shell.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.models.ModelProblem

/** The short reason of a group of failures (SPEC-changes-shown 20). */
@get:StringRes
internal val ModelProblem.reasonRes: Int
    get() =
        when (this) {
            ModelProblem.MISSING -> R.string.model_problem_missing
            ModelProblem.BUSY -> R.string.model_problem_busy
            ModelProblem.WRONG -> R.string.model_problem_wrong
            ModelProblem.INTERRUPTED -> R.string.model_problem_interrupted
            ModelProblem.NO_SPACE -> R.string.model_problem_space
            ModelProblem.OTHER -> R.string.model_problem_other
        }

/** What the owner can do about a group of failures, and what the app does by itself. */
@get:StringRes
internal val ModelProblem.nextRes: Int
    get() =
        when (this) {
            ModelProblem.MISSING -> R.string.model_problem_missing_next
            ModelProblem.BUSY -> R.string.model_problem_busy_next
            ModelProblem.WRONG -> R.string.model_problem_wrong_next
            ModelProblem.INTERRUPTED -> R.string.model_problem_interrupted_next
            ModelProblem.NO_SPACE -> R.string.model_problem_space_next
            ModelProblem.OTHER -> R.string.model_problem_other_next
        }

/**
 * "Failed: the server is busy": the short reason of the stored [reason], never the stored text
 * itself (it may be a platform text with a host name in it). Only a text is chosen here; nothing is
 * retried, deleted or restored on the word of the group.
 */
@Composable
internal fun failedReason(reason: String): String =
    stringResource(
        R.string.settings_model_failed,
        stringResource(ModelProblem.of(reason).reasonRes),
    )

/** The next step for the stored [reason]; [metered] when any network will do. */
@Composable
internal fun failedNextStep(reason: String, metered: Boolean): String {
    val problem = ModelProblem.of(reason)
    return stringResource(
        if (metered && problem == ModelProblem.INTERRUPTED) {
            R.string.model_problem_interrupted_next_metered
        } else {
            problem.nextRes
        },
    )
}
