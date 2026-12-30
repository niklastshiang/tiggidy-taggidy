package ng.tshia.tiggidytaggidy.shell.list

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep

/** The language of the screen's resources, for dates. */
@Composable internal fun currentLocale(): Locale = LocalResources.current.configuration.locales[0]

/**
 * [skeleton] ("dMMM") laid out the way [locale] writes dates ("9 Dec", "9. Dez."). Working the
 * layout out is slow (more than half of what the song view took to come up, measured on the Pixel 6
 * on 2026-12-04), so each one is made once and kept.
 */
internal fun formatter(skeleton: String, locale: Locale): DateTimeFormatter =
    formatters.getOrPut(skeleton to locale) {
        DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
    }

private val formatters = ConcurrentHashMap<Pair<String, Locale>, DateTimeFormatter>()

/** The words of a group's label (SPEC-app-shell, *New songs*). */
@Composable
internal fun GroupLabel.text(): String {
    val locale = currentLocale()
    return when (this) {
        GroupLabel.ThisWeek -> stringResource(R.string.group_this_week)
        GroupLabel.LastWeek -> stringResource(R.string.group_last_week)
        is GroupLabel.Week -> stringResource(R.string.group_week, week, year)
        GroupLabel.Today -> stringResource(R.string.group_today)
        GroupLabel.Yesterday -> stringResource(R.string.group_yesterday)
        is GroupLabel.Day -> date.format(formatter("yMMMd", locale))
        is GroupLabel.Month -> month.atDay(1).format(formatter("yMMMM", locale))
    }
}

/** "3 songs", or "1 of 3 songs" when the filter hides some of the group. */
@Composable
internal fun SongGroup.countText(): String =
    if (rows.size == total) {
        pluralStringResource(R.plurals.group_count, total, total)
    } else {
        pluralStringResource(R.plurals.group_count_filtered, total, rows.size, total)
    }

/** The line of a row for what `pipeline` does with its lyrics. */
@Composable
internal fun LyricsLine.rowText(): String {
    val locale = currentLocale()
    return when (this) {
        LyricsLine.WaitingForAlignment -> stringResource(R.string.row_lyrics_waiting)
        is LyricsLine.NothingFound ->
            askedAgainOn?.let {
                stringResource(R.string.row_lyrics_nothing_again, it.short(locale))
            } ?: stringResource(R.string.row_lyrics_nothing)
        LyricsLine.Failed -> stringResource(R.string.row_lyrics_failed)
        LyricsLine.Queued -> stringResource(R.string.row_lyrics_queued)
        LyricsLine.TakenBack -> stringResource(R.string.row_lyrics_taken_back)
        LyricsLine.OwnWaiting -> stringResource(R.string.row_lyrics_waiting)
        LyricsLine.OwnMisfit -> stringResource(R.string.row_own_text_misfit)
        LyricsLine.OwnCannot -> stringResource(R.string.row_own_text_cannot)
    }
}

private fun LocalDate.short(locale: Locale): String = format(formatter("dMMM", locale))

/** What a notice says: a title and one line; both from resources. */
internal data class NoticeText(val title: String, val text: String)

/**
 * The notice for an unmet [step]; [waiting] songs wait for alignment, [size] is the models' size,
 * [oneModel] says that only one lyrics model is to come, and [metered] that mobile data will do.
 */
@Composable
internal fun SetupStep.noticeText(
    waiting: Int,
    size: String,
    oneModel: Boolean = false,
    metered: Boolean = false,
): NoticeText =
    when (this) {
        SetupStep.READ_MEDIA_AUDIO ->
            NoticeText(
                stringResource(R.string.notice_music_title),
                stringResource(R.string.notice_music_text),
            )
        SetupStep.ACCESS_MEDIA_LOCATION ->
            NoticeText(
                stringResource(R.string.notice_location_title),
                stringResource(R.string.notice_location_text),
            )
        SetupStep.WRITE_MODE,
        SetupStep.BAR ->
            NoticeText(
                stringResource(R.string.setup_mode_title),
                stringResource(R.string.setup_mode_text),
            )
        SetupStep.MANAGE_MEDIA ->
            NoticeText(
                stringResource(R.string.notice_manage_title),
                stringResource(R.string.notice_manage_text),
            )
        SetupStep.POST_NOTIFICATIONS ->
            NoticeText(
                stringResource(R.string.notice_notifications_title),
                stringResource(R.string.notice_notifications_text),
            )
        SetupStep.NETWORK ->
            NoticeText(
                stringResource(R.string.notice_network_title),
                stringResource(R.string.notice_network_text),
            )
        SetupStep.BATTERY ->
            NoticeText(
                stringResource(R.string.notice_battery_title),
                if (waiting > 0) {
                    pluralStringResource(R.plurals.notice_battery_waiting, waiting, waiting)
                } else {
                    stringResource(R.string.notice_battery_text)
                },
            )
        SetupStep.MODELS ->
            NoticeText(
                stringResource(
                    if (oneModel) R.string.notice_model_title else R.string.notice_models_title,
                ),
                stringResource(
                    if (metered) R.string.notice_models_text_metered
                    else R.string.notice_models_text,
                    size,
                ),
            )
        SetupStep.GENRE_MOOD_MODELS ->
            NoticeText(
                stringResource(R.string.list_genre_mood_title),
                stringResource(
                    if (metered) R.string.list_genre_mood_text_metered
                    else R.string.list_genre_mood_text,
                    size,
                ),
            )
    }
