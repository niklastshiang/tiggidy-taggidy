package ng.tshia.tiggidytaggidy.shell.settings

import java.time.LocalDate

/**
 * What Claude used to build the app, for the page "About" (SPEC-lively-look 11): the sum of all
 * records in `docs/usage/` up to [UNTIL]. `AboutPageTest` compares it with them; it is brought up
 * to date with each release.
 */
internal object AiUsage {
    const val TOKENS = 4_093_766_103L

    /** Of [TOKENS], context that was read again from the cache. */
    const val FROM_CACHE = 3_979_665_326L

    /** The last recorded day. */
    val UNTIL: LocalDate = LocalDate.of(2026, 12, 30)

    /** The release this figure is brought up to date for; its work is counted up to [UNTIL]. */
    const val LAST_RELEASE = 13
}
