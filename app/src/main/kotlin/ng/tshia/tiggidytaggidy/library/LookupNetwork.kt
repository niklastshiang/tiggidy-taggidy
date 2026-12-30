package ng.tshia.tiggidytaggidy.library

/** Whether a run's lookups may use the network there is now (SPEC-work-offline 2). */
interface LookupNetwork {
    /** A run begins, one the owner started when [manual]; called while it holds the run lock. */
    fun begin(manual: Boolean)

    /** Whether a request may be made now. */
    fun mayAsk(): Boolean

    /** No rule: every request may be made. */
    object Open : LookupNetwork {
        override fun begin(manual: Boolean) = Unit

        override fun mayAsk() = true
    }
}
