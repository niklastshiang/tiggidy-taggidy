package ng.tshia.tiggidytaggidy.models

/**
 * The group a stored failure reason belongs to (SPEC-changes-shown 18 to 21): what the screens say
 * instead of the raw text. It only chooses a text; nothing is deleted, restored or retried on the
 * word of a group.
 */
enum class ModelProblem {
    /** The server has no such file (HTTP 404 and the like, redirects the app does not follow). */
    MISSING,

    /** The server is busy (408, 429, 5xx); the worker tries again by itself. */
    BUSY,

    /** The file is not the expected one (hash mismatch, too large); no more automatic tries. */
    WRONG,

    /** The download was interrupted; the part stays and the next try resumes. */
    INTERRUPTED,

    /** Not enough storage. */
    NO_SPACE,

    /** Anything else, including a text a build of the past stored. */
    OTHER;

    companion object {
        /** The group of [reason]; total: every string, the empty one included, gives a group. */
        fun of(reason: String): ModelProblem =
            when {
                reason == TOO_LARGE || reason == HASH_MISMATCH -> WRONG
                reason == "incomplete" || reason == NETWORK_REASON -> INTERRUPTED
                reason == NO_SPACE_REASON -> NO_SPACE
                reason == "too many redirects" || reason.startsWith("refusing ") -> MISSING
                REDIRECT.matches(reason) -> MISSING
                else -> statusOf(reason)?.let(::ofStatus) ?: OTHER
            }

        /** "redirect <status> without a Location" (HttpModelSource). */
        private val REDIRECT = Regex("redirect [0-9]{1,3} without a Location")

        /** The number of "HTTP <status>", only when it is a status code (100 to 599). */
        private fun statusOf(reason: String): Int? =
            reason
                .takeIf { it.startsWith("HTTP ") }
                ?.substring(5)
                ?.takeIf { it.length in 3..3 && it.all { c -> c in '0'..'9' } }
                ?.toInt()
                ?.takeIf { it in 100..599 }

        private fun ofStatus(status: Int) =
            if (status == 408 || status == 429 || status >= 500) BUSY else MISSING
    }
}
