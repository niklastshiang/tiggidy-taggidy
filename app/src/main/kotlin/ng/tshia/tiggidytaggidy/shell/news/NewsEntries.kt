package ng.tshia.tiggidytaggidy.shell.news

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import java.time.LocalDate
import ng.tshia.tiggidytaggidy.R

/** One point of a release's news: an icon, a line and a sentence (SPEC-whats-new 2). */
data class NewsPoint(
    @DrawableRes val icon: Int,
    @StringRes val title: Int,
    @StringRes val text: Int,
)

/**
 * What a release tells after an update: its [catcher] and at most [MAX_POINTS] [points]. The texts
 * are string resources in both languages (`news_<major>_*` up to release 11,
 * `news_<major>_<minor>_*` after it); nothing is loaded.
 */
data class NewsEntry(
    val release: ReleaseNumber,
    @StringRes val catcher: Int,
    val points: List<NewsPoint>,
    /** The day the release was published; the Wrap-Up asks for it (SPEC-wrap-up 7). */
    val day: LocalDate? = null,
) {
    /** The version code of the release (`app/build.gradle.kts` has the same rule). */
    val versionCode: Int
        get() = release.versionCode

    companion object {
        /** SPEC-whats-new 2: at most five points (three until release 8). */
        const val MAX_POINTS = 5
    }
}

/**
 * The version code release 6 has, which stores no number of its own: a completed setup without a
 * stored number counts as having opened release 6 (SPEC-whats-new 6).
 */
const val RELEASE_6_CODE = 7

/** The first release that tells its news; a check fails when a build from it on has no entry. */
val FIRST_NEWS_RELEASE = ReleaseNumber(7, 0)

/**
 * Every entry, oldest first. A release without an entry shows nothing; from [FIRST_NEWS_RELEASE] on
 * the checklist asks for one and `NewsEntriesTest` fails without it. The owner settles the texts
 * (CLAUDE.md, release notes).
 */
val NEWS_ENTRIES: List<NewsEntry> =
    listOf(
        NewsEntry(
            release = ReleaseNumber(7, 0),
            day = LocalDate.of(2026, 12, 21),
            catcher = R.string.news_7_catcher,
            points =
                listOf(
                    NewsPoint(
                        R.drawable.ic_setup_mode,
                        R.string.news_7_1_title,
                        R.string.news_7_1_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_suggest,
                        R.string.news_7_2_title,
                        R.string.news_7_2_text,
                    ),
                    NewsPoint(R.drawable.ic_check, R.string.news_7_3_title, R.string.news_7_3_text),
                ),
        ),
        // Release 8, approved by the owner on 2026-12-28.
        NewsEntry(
            release = ReleaseNumber(8, 0),
            day = LocalDate.of(2026, 12, 28),
            catcher = R.string.news_8_catcher,
            points =
                listOf(
                    NewsPoint(
                        R.drawable.ic_setup_info,
                        R.string.news_8_1_title,
                        R.string.news_8_1_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_declined,
                        R.string.news_8_2_title,
                        R.string.news_8_2_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_line_changes,
                        R.string.news_8_3_title,
                        R.string.news_8_3_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_swipe_picture,
                        R.string.news_8_4_title,
                        R.string.news_8_4_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_setup_mode,
                        R.string.news_8_5_title,
                        R.string.news_8_5_text,
                    ),
                ),
        ),
        // Release 9: the catcher was chosen by the owner on 2026-12-28.
        NewsEntry(
            release = ReleaseNumber(9, 0),
            day = LocalDate.of(2026, 12, 28),
            catcher = R.string.news_9_catcher,
            points =
                listOf(
                    NewsPoint(
                        R.drawable.ic_settings,
                        R.string.news_9_1_title,
                        R.string.news_9_1_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_setup_music,
                        R.string.news_9_2_title,
                        R.string.news_9_2_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_place_log,
                        R.string.news_9_3_title,
                        R.string.news_9_3_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_search,
                        R.string.news_9_4_title,
                        R.string.news_9_4_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_filter,
                        R.string.news_9_5_title,
                        R.string.news_9_5_text,
                    ),
                ),
        ),
        // Release 10: the catcher was chosen by the owner on 2026-12-29.
        NewsEntry(
            release = ReleaseNumber(10, 0),
            day = LocalDate.of(2026, 12, 29),
            catcher = R.string.news_10_catcher,
            points =
                listOf(
                    NewsPoint(
                        R.drawable.ic_setup_models,
                        R.string.news_10_1_title,
                        R.string.news_10_1_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_fact_sound,
                        R.string.news_10_2_title,
                        R.string.news_10_2_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_fact_tags,
                        R.string.news_10_3_title,
                        R.string.news_10_3_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_swipe_picture,
                        R.string.news_10_4_title,
                        R.string.news_10_4_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_setup_music,
                        R.string.news_10_5_title,
                        R.string.news_10_5_text,
                    ),
                ),
        ),
        // The catcher is the owner's choice (2026-12-29); eleven is the release and the languages.
        NewsEntry(
            release = ReleaseNumber(11, 0),
            day = LocalDate.of(2026, 12, 30),
            catcher = R.string.news_11_catcher,
            points =
                listOf(
                    NewsPoint(
                        R.drawable.ic_setup_network,
                        R.string.news_11_1_title,
                        R.string.news_11_1_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_settings,
                        R.string.news_11_2_title,
                        R.string.news_11_2_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_filter,
                        R.string.news_11_3_title,
                        R.string.news_11_3_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_open_page,
                        R.string.news_11_4_title,
                        R.string.news_11_4_text,
                    ),
                ),
        ),
        // The catcher is the owner's choice from three proposals (2026-12-30).
        NewsEntry(
            release = ReleaseNumber(12, 0),
            day = LocalDate.of(2026, 12, 30),
            catcher = R.string.news_12_0_catcher,
            points =
                listOf(
                    NewsPoint(
                        R.drawable.ic_swipe_picture,
                        R.string.news_12_0_1_title,
                        R.string.news_12_0_1_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_file,
                        R.string.news_12_0_2_title,
                        R.string.news_12_0_2_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_fact_both,
                        R.string.news_12_0_3_title,
                        R.string.news_12_0_3_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_search,
                        R.string.news_12_0_4_title,
                        R.string.news_12_0_4_text,
                    ),
                ),
        ),
        // The catcher is the owner's choice from three proposals (2026-12-30).
        NewsEntry(
            release = ReleaseNumber(12, 1),
            day = LocalDate.of(2026, 12, 30),
            catcher = R.string.news_12_1_catcher,
            points =
                listOf(
                    NewsPoint(
                        R.drawable.ic_settings,
                        R.string.news_12_1_1_title,
                        R.string.news_12_1_1_text,
                    ),
                ),
        ),
        // The catcher is the owner's choice from three proposals (2026-12-30).
        NewsEntry(
            release = ReleaseNumber(13, 0),
            day = LocalDate.of(2026, 12, 30),
            catcher = R.string.news_13_0_catcher,
            points =
                listOf(
                    NewsPoint(
                        R.drawable.ic_setup_network,
                        R.string.news_13_0_1_title,
                        R.string.news_13_0_1_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_sync,
                        R.string.news_13_0_2_title,
                        R.string.news_13_0_2_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_setup_info,
                        R.string.news_13_0_3_title,
                        R.string.news_13_0_3_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_check,
                        R.string.news_13_0_4_title,
                        R.string.news_13_0_4_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_file,
                        R.string.news_13_0_5_title,
                        R.string.news_13_0_5_text,
                    ),
                ),
        ),
        // The catcher is the owner's choice from three proposals (2026-12-30).
        NewsEntry(
            release = ReleaseNumber(14, 0),
            day = LocalDate.of(2026, 12, 31),
            catcher = R.string.news_14_0_catcher,
            points =
                listOf(
                    NewsPoint(
                        R.drawable.ic_source_note,
                        R.string.news_14_0_1_title,
                        R.string.news_14_0_1_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_search,
                        R.string.news_14_0_2_title,
                        R.string.news_14_0_2_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_sync,
                        R.string.news_14_0_3_title,
                        R.string.news_14_0_3_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_settings,
                        R.string.news_14_0_4_title,
                        R.string.news_14_0_4_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_hourglass,
                        R.string.news_14_0_5_title,
                        R.string.news_14_0_5_text,
                    ),
                ),
        ),
        // The catcher is the owner's choice from three proposals (2026-12-31).
        NewsEntry(
            release = ReleaseNumber(15, 0),
            day = LocalDate.of(2026, 12, 31),
            catcher = R.string.news_15_0_catcher,
            points =
                listOf(
                    NewsPoint(
                        R.drawable.ic_suggest_star,
                        R.string.news_15_0_1_title,
                        R.string.news_15_0_1_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_place_log,
                        R.string.news_15_0_2_title,
                        R.string.news_15_0_2_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_swipe_picture,
                        R.string.news_15_0_3_title,
                        R.string.news_15_0_3_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_setup_music,
                        R.string.news_15_0_4_title,
                        R.string.news_15_0_4_text,
                    ),
                ),
        ),
        // The catcher is the owner's choice from three proposals (2027-01-01).
        NewsEntry(
            release = ReleaseNumber(16, 0),
            day = LocalDate.of(2027, 1, 2),
            catcher = R.string.news_16_0_catcher,
            points =
                listOf(
                    NewsPoint(
                        R.drawable.ic_sync,
                        R.string.news_16_0_1_title,
                        R.string.news_16_0_1_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_search,
                        R.string.news_16_0_2_title,
                        R.string.news_16_0_2_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_suggest_star,
                        R.string.news_16_0_3_title,
                        R.string.news_16_0_3_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_check,
                        R.string.news_16_0_4_title,
                        R.string.news_16_0_4_text,
                    ),
                ),
        ),
        // The catcher is the owner's choice from three proposals (2027-01-02).
        NewsEntry(
            release = ReleaseNumber(16, 1),
            day = LocalDate.of(2027, 1, 2),
            catcher = R.string.news_16_1_catcher,
            points =
                listOf(
                    NewsPoint(
                        R.drawable.ic_sync,
                        R.string.news_16_1_1_title,
                        R.string.news_16_1_1_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_setup_info,
                        R.string.news_16_1_2_title,
                        R.string.news_16_1_2_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_hourglass,
                        R.string.news_16_1_3_title,
                        R.string.news_16_1_3_text,
                    ),
                    NewsPoint(
                        R.drawable.ic_suggest_star,
                        R.string.news_16_1_4_title,
                        R.string.news_16_1_4_text,
                    ),
                ),
        ),
    )
