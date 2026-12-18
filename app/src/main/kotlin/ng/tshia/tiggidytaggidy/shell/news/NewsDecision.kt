package ng.tshia.tiggidytaggidy.shell.news

/**
 * What the start of the app decides about the news: the entries to show (newest first; empty: no
 * window) and whether the opened version is to be set at once ([setNow]; otherwise when the window
 * is closed, so that a process that dies with the window open shows it once more).
 */
data class NewsDecision(val show: List<NewsEntry>, val setNow: Boolean)

/**
 * SPEC-whats-new 1, 3, 4, 6. [current] is this build's version code, [opened] the highest version
 * code the app was opened with (null: none stored), [setupFinished] whether the setup is complete
 * and [wanted] whether the tick is set.
 *
 * Never a window: with a setup that is not finished (a fresh install; the version is set at once),
 * with a version that is not higher than the one opened (a downgrade or the same one), with the
 * tick out (the version is still set). A finished setup without a stored number is release 6; a
 * start that has no number and nothing to tell sets it too, so every start after has one.
 */
fun decideNews(
    current: Int,
    opened: Int?,
    setupFinished: Boolean,
    wanted: Boolean,
    entries: List<NewsEntry>,
): NewsDecision {
    if (!setupFinished)
        return NewsDecision(emptyList(), setNow = opened == null || current > opened)
    val last = opened ?: RELEASE_6_CODE
    if (current <= last) return NewsDecision(emptyList(), setNow = opened == null)
    val show =
        if (!wanted) emptyList()
        else
            entries
                .filter { it.versionCode in (last + 1)..current }
                .sortedByDescending { it.release }
    return NewsDecision(show, setNow = show.isEmpty())
}
