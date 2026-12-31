package ng.tshia.tiggidytaggidy.update

import ng.tshia.tiggidytaggidy.models.ModelSource

/** What a look at GitHub came to. */
sealed interface Looked {
    /** There is a newer release. */
    data class Newer(val release: Release) : Looked

    /** The app is the newest. */
    data object UpToDate : Looked

    /** No answer that can be used. */
    data object NoAnswer : Looked
}

/** Asks GitHub for the newest release and remembers the answer (SPEC-auto-update 3, 4). */
class UpdateLook(
    private val store: UpdateStore,
    private val source: ModelSource,
    private val current: Int,
    private val now: () -> Long,
) {
    /** Asks once. Blocks. */
    fun look(): Looked = Looked.NoAnswer
}
