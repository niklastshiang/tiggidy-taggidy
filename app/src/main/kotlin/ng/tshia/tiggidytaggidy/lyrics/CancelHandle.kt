package ng.tshia.tiggidytaggidy.lyrics

import ng.tshia.tiggidytaggidy.core.CancelToken

/**
 * A cancel request that creates the core's [CancelToken] only when the real align asks for it, so
 * tests need no native object. (Moved from the debug code for `pipeline`'s alignment loop.)
 */
class CancelHandle {
    private var made: CancelToken? = null

    /** True once [cancel] was called. */
    @get:Synchronized
    var isCancelled = false
        private set

    /** The core's token; cancelled at once when [cancel] came first. */
    @Synchronized
    fun token(): CancelToken =
        made
            ?: CancelToken().also {
                made = it
                if (isCancelled) it.cancel()
            }

    /** Asks the run to stop between two steps. */
    @Synchronized
    fun cancel() {
        isCancelled = true
        made?.cancel()
    }
}
