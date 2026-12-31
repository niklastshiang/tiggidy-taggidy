package ng.tshia.tiggidytaggidy.shell.wrapup

import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.WrapCounts
import ng.tshia.tiggidytaggidy.shell.news.NEWS_ENTRIES
import ng.tshia.tiggidytaggidy.shell.news.NewsEntry

/** Reads what a Wrap-Up is worked out from: the index, the counts and the app's releases. */
class WrapUpReader(
    private val db: QueueDatabase,
    private val entries: List<NewsEntry> = NEWS_ENTRIES,
    private val code: Int = BuildConfig.VERSION_CODE,
) {
    private val counts = WrapCounts(db)

    fun facts(span: WrapSpan): WrapFacts {
        // What was written before the count was there; nothing to do but the first time.
        counts.catchUp()
        return WrapFacts(
            songs(),
            counts.between(span.from, span.day),
            counts.firstDay(span.from, span.day),
            counts.shares(span.from, span.day),
            entries
                .filter { it.versionCode <= code }
                .mapNotNull { entry ->
                    entry.day?.let { entry.release to it }
                },
        )
    }

    /** The index without the lyrics and covers, which nothing here asks for. */
    private fun songs(): List<WrapSong> =
        db.readableDatabase
            .rawQuery(
                "SELECT title, display_name, artist, genre, mood, bpm, year, date_added, origin " +
                    "FROM song_index",
                null,
            )
            .use { rows ->
                buildList {
                    while (rows.moveToNext()) {
                        add(
                            WrapSong(
                                rows.getString(0)?.takeIf { it.isNotBlank() } ?: rows.getString(1),
                                rows.getString(2)?.takeIf { it.isNotBlank() },
                                rows.getString(3),
                                rows.getString(4),
                                if (rows.isNull(5)) null else rows.getInt(5),
                                if (rows.isNull(6)) null else rows.getInt(6),
                                rows.getLong(7),
                                rows.getString(8) == Origin.NEW.name,
                            ),
                        )
                    }
                }
            }
}
