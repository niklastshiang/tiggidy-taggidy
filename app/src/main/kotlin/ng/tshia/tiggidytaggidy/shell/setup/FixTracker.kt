package ng.tshia.tiggidytaggidy.shell.setup

/**
 * Remembers which notice's or requirement's [Fix] was started last, so that when the system dialog
 * comes back a still missing permission counts as a refusal, the way the setup counts it
 * ([SetupStore.recordRefusal]): after two refusals the fix opens the app's settings page. Shared by
 * the screens that offer fixes outside the setup (the list's notices, the settings' requirements).
 */
class FixTracker(
    private val steps: () -> List<StepStatus>,
    private val recordRefusal: (SetupStep) -> Unit,
) {
    private var asked: StepStatus? = null

    /** [status]'s fix is about to be started. */
    fun started(status: StepStatus) {
        asked = status
    }

    /**
     * The fix came back: counts a refusal when it was a runtime dialog that left the step unmet.
     */
    fun returned() {
        val status = asked ?: return
        asked = null
        if (status.fix !is Fix.RequestPermission) return
        if (steps().any { it.step == status.step && !it.met }) recordRefusal(status.step)
    }
}
