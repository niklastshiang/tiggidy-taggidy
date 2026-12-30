package ng.tshia.tiggidytaggidy.shell.settings

import java.time.LocalDate

/**
 * What Claude used to build the app, for the page "About" (SPEC-lively-look 11): the sum of all
 * records in `docs/usage/` up to [UNTIL]. `AboutPageTest` compares it with them; it is brought up
 * to date with each release.
 */
internal object AiUsage {
    const val TOKENS = 4_053_503_052L

    /** Of [TOKENS], context that was read again from the cache. */
    const val FROM_CACHE = 3_940_430_769L

    /** The last recorded day. */
    val UNTIL: LocalDate = LocalDate.of(2026, 12, 30)

    /** The newest release that was finished by then; the first one is 1. */
    const val LAST_RELEASE = 11
}
