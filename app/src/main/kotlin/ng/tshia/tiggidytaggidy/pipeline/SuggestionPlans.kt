package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import java.security.MessageDigest
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.library.CoverNotes
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.loudness.asSuggested
import ng.tshia.tiggidytaggidy.loudness.suggestedGain
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import org.json.JSONArray
import org.json.JSONObject

/**
 * What a write of the app's own is made of, as the items of a song (SPEC-suggestions 1): the parts
 * of a [SongResult] that a suggestion keeps, and what puts them together again for "Accept".
 */
class PlannedWrite(
    val lines: List<TimedLine>?,
    val lrc: String?,
    val basic: BasicTags?,
    val cover: ByteArray?,
    val bpm: UInt?,
    val names: NewNames?,
    val genres: List<String>?,
    val moods: List<String>?,
    val coverNotes: CoverNotes? = null,
    /**
     * The album, year and track number that differ from the ones in the file and were ticked: they
     * come in place of the file's own, where [basic] only fills (SPEC-suggestions 3).
     */
    val replacing: BasicTags? = null,
    val trackGain: TrackGain? = null,
) {
    /** What the file holds of the basic tags after the write: [basic] and [replacing] together. */
    val allBasic: BasicTags?
        get() =
            if (replacing == null) {
                basic
            } else {
                BasicTags(
                    basic?.title,
                    basic?.artist,
                    replacing.album ?: basic?.album,
                    replacing.year ?: basic?.year,
                    replacing.trackNumber ?: basic?.trackNumber,
                    basic?.albumArtist,
                    basic?.discNumber,
                )
            }

    /**
     * The write the automatic mode would hand to `SongExtras.written` for this plan, so that
     * "Accept" does the same bookkeeping.
     */
    fun extrasFound(): ExtrasFound.Write =
        ExtrasFound.Write(
            allBasic,
            cover,
            coverNotes?.replaced,
            coverNotes?.album.orEmpty(),
            bpm,
            coverNotes?.standIn,
            genres,
            moods,
            trackGain = trackGain,
        )
}

/** What became of a plan handed to [SuggestionPlans.store]. */
enum class Stored {
    /** Every item that was not declined is kept. */
    YES,

    /** The file is not at the stamp of the plan any more: nothing was kept. */
    CHANGED,

    /** The file is gone: nothing was kept. */
    GONE,
}

/**
 * The manual mode's side of the gate: a [SongResult] the app would have written is kept as
 * suggestions instead (SPEC-suggestions 5), one per item, beside those the song has already. What
 * the file says now ([indexed], valid for the result's stamp only) is the "before" and decides
 * whether an item fills (nothing there) or mends; without a row for that stamp the item reads as
 * filling, which changes nothing in how it is ticked or written. Both are ticked, a suggestion of a
 * song the owner declined (same value, same file) is not kept again.
 */
class SuggestionPlans(
    private val suggestions: Suggestions,
    private val declined: Declined,
    private val indexed: (Uri) -> IndexedSong?,
) {
    /**
     * Keeps the items of [result] as one transaction; what the owner declined for this file is left
     * out. [current] reads the file's stamp now (null: gone) and is asked inside the transaction: a
     * plan whose stamp is not the one the file has then keeps nothing (SPEC-suggestions, "Review of
     * phase 2, races", 3).
     */
    fun store(result: SongResult, current: () -> FileStamp? = { result.stamp }): Stored {
        requireAutomatic(result)
        val uri = result.song.uri
        val row = indexed(uri)?.takeIf { it.stamp == result.stamp }
        val plans = mutableListOf<Pair<Suggestion, ByteArray?>>()
        for (item in itemsOf(result, row)) {
            val after = item.value ?: item.after
            // A file that says nothing there is "" for a no; no row for this stamp: not known.
            val fileSays = if (row != null) item.before ?: "" else null
            if (declined.isDeclined(uri, item.item, after, fileSays)) continue
            plans +=
                Suggestion(
                    uri,
                    result.stamp,
                    item.item,
                    item.kind,
                    item.before,
                    item.after,
                    result.sources[item.item],
                    ticked = item.kind != SuggestionKind.DIFFERS,
                    coverNotes = item.coverNotes,
                ) to item.cover
        }
        var seen: FileStamp? = result.stamp
        val kept =
            suggestions.putAll(plans) {
                seen = current()
                seen == result.stamp
            }
        return when {
            kept -> Stored.YES
            seen == null -> Stored.GONE
            else -> Stored.CHANGED
        }
    }

    /** The file of [uri] went from [before] to [after] by the app's own write or putting back. */
    fun follow(uri: Uri, before: FileStamp, after: FileStamp) =
        suggestions.follow(uri, before, after)

    /**
     * A caller holding [stamp] found [uri]'s file changed: its own stamp's rows go, and no other
     * stamp's (its stamp may be behind a write the rows followed).
     */
    fun dropStale(uri: Uri, stamp: FileStamp) {
        suggestions.removeAll(uri, stamp)
    }

    private class Item(
        val item: SuggestionItem,
        val kind: SuggestionKind,
        val before: String?,
        val after: String,
        val cover: ByteArray? = null,
        /** The cover's bookkeeping, kept with its row. */
        val coverNotes: CoverNotes? = null,
        /** What a no is kept for, when it is not [after] (the picture's checksum). */
        val value: String? = null,
    )

    private fun itemsOf(r: SongResult, row: IndexedSong?): List<Item> {
        val items = mutableListOf<Item>()
        fun kind(missing: Boolean) = if (missing) SuggestionKind.FILLS else SuggestionKind.MENDS
        val basic = r.basic
        val titleOrArtist = r.names != null || basic?.title != null || basic?.artist != null
        if (titleOrArtist) {
            val after =
                JSONObject()
                    .apply {
                        r.names?.let { put("names", JSONArray(listOf(it.title, it.artist))) }
                        if (basic?.title != null || basic?.artist != null) {
                            put("basic", JSONArray(listOf(basic.title, basic.artist)))
                        }
                    }
                    .toString()
            items +=
                Item(
                    SuggestionItem.NAME,
                    if (r.names != null) SuggestionKind.MENDS else SuggestionKind.FILLS,
                    row?.let { said(it, SuggestionItem.NAME) },
                    after,
                )
        }
        basic?.album?.let {
            items +=
                Item(
                    SuggestionItem.ALBUM,
                    kind(row?.album.isNullOrBlank()),
                    row?.let { x -> said(x, SuggestionItem.ALBUM) },
                    it,
                )
        }
        basic?.year?.let {
            items +=
                Item(
                    SuggestionItem.YEAR,
                    kind(row?.year == null),
                    row?.let { x -> said(x, SuggestionItem.YEAR) },
                    "$it",
                )
        }
        basic?.trackNumber?.let {
            items +=
                Item(
                    SuggestionItem.TRACK,
                    kind(row?.trackNumber == null),
                    row?.let { x -> said(x, SuggestionItem.TRACK) },
                    "$it",
                )
        }
        basic?.albumArtist?.let {
            items +=
                Item(
                    SuggestionItem.ALBUM_ARTIST,
                    kind(row?.albumArtist.isNullOrBlank()),
                    row?.let { x -> said(x, SuggestionItem.ALBUM_ARTIST) },
                    "$it",
                )
        }
        basic?.discNumber?.let {
            items +=
                Item(
                    SuggestionItem.DISC,
                    kind(row?.discNumber == null),
                    row?.let { x -> said(x, SuggestionItem.DISC) },
                    "$it",
                )
        }
        r.cover?.let {
            items +=
                Item(
                    SuggestionItem.COVER,
                    kind(row?.cover == null),
                    row?.let { x -> said(x, SuggestionItem.COVER) },
                    "",
                    cover = it,
                    coverNotes = r.coverNotes,
                    value = sha256(it),
                )
        }
        r.lyrics?.let { lines ->
            val after =
                JSONObject()
                    .put(
                        "lines",
                        JSONArray(lines.map { JSONArray(listOf(it.startMs?.toLong(), it.text)) }),
                    )
                    .put("lrc", r.lrc ?: JSONObject.NULL)
                    .toString()
            items +=
                Item(
                    SuggestionItem.LYRICS,
                    kind(row == null || row.lyrics == LyricsStatus.NONE),
                    row?.let { x -> said(x, SuggestionItem.LYRICS) },
                    after,
                )
        }
        r.genres?.let {
            items +=
                Item(
                    SuggestionItem.GENRE,
                    kind(row?.genre.isNullOrBlank()),
                    row?.let { x -> said(x, SuggestionItem.GENRE) },
                    JSONArray(it).toString(),
                )
        }
        r.moods?.let {
            items +=
                Item(
                    SuggestionItem.MOOD,
                    kind(row?.mood.isNullOrBlank()),
                    row?.let { x -> said(x, SuggestionItem.MOOD) },
                    JSONArray(it).toString(),
                )
        }
        r.bpm?.let {
            items +=
                Item(
                    SuggestionItem.BPM,
                    kind(row?.bpm == null),
                    row?.let { x -> said(x, SuggestionItem.BPM) },
                    "$it",
                )
        }
        r.trackGain?.let {
            items +=
                Item(
                    SuggestionItem.LOUDNESS,
                    kind(row?.trackGain == null),
                    row?.let { x -> said(x, SuggestionItem.LOUDNESS) },
                    it.asSuggested(),
                )
        }
        return items
    }

    companion object {
        /**
         * What the file says now for [item], as a suggestion keeps it for its "before" and a no
         * keeps it for "what the file said then"; null when it says nothing. Only for a row of the
         * file's own stamp.
         */
        fun said(row: IndexedSong, item: SuggestionItem): String? =
            when (item) {
                SuggestionItem.NAME -> Declined.nameSaid(row.title, row.artist)
                SuggestionItem.ALBUM -> row.album
                SuggestionItem.YEAR -> row.year?.toString()
                SuggestionItem.TRACK -> row.trackNumber?.toString()
                SuggestionItem.COVER -> row.cover?.let { "${it.width}x${it.height}" }
                SuggestionItem.LYRICS -> row.lyrics.name.lowercase()
                SuggestionItem.GENRE -> row.genre
                SuggestionItem.MOOD -> row.mood
                SuggestionItem.BPM -> row.bpm?.toString()
                SuggestionItem.ALBUM_ARTIST -> row.albumArtist
                SuggestionItem.DISC -> row.discNumber?.toString()
                SuggestionItem.LOUDNESS -> row.trackGain?.toString()
            }

        /** The explicit mark and the clean-up of lyrics are the owner's taps: never kept. */
        fun requireAutomatic(result: SongResult) =
            require(result.explicit == null && result.replaced == null) {
                "the explicit mark and the clean-up of lyrics are the owner's taps, never kept"
            }

        private fun sha256(bytes: ByteArray) =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                "%02x".format(it)
            }

        /**
         * The write the suggestions of one song put together again (the cover's picture from
         * [pictureOf]); the parts of items there are none of stay null.
         */
        fun plannedOf(list: List<Suggestion>, pictureOf: (Suggestion) -> ByteArray?): PlannedWrite {
            fun of(item: SuggestionItem) = list.firstOrNull { it.item == item }
            // A difference comes in place of what the file has; a fill goes only into an empty
            // field.
            fun fills(item: SuggestionItem) =
                of(item)?.takeIf { it.kind != SuggestionKind.DIFFERS }?.after
            fun differs(item: SuggestionItem) =
                of(item)?.takeIf { it.kind == SuggestionKind.DIFFERS }?.after
            fun text(value: String?) = value?.let { JSONArray(it) }
            fun JSONArray.strings() = List(length()) { if (isNull(it)) null else getString(it) }
            val name = of(SuggestionItem.NAME)?.let { JSONObject(it.after) }
            val names = name?.optJSONArray("names")?.strings()?.let { NewNames(it[0], it[1]) }
            val basicName = name?.optJSONArray("basic")?.strings()
            val album = fills(SuggestionItem.ALBUM)
            val year = fills(SuggestionItem.YEAR)?.toUShort()
            val track = fills(SuggestionItem.TRACK)?.toUInt()
            val replaceAlbum = differs(SuggestionItem.ALBUM)
            val replaceYear = differs(SuggestionItem.YEAR)?.toUShort()
            val replaceTrack = differs(SuggestionItem.TRACK)?.toUInt()
            val replacing =
                BasicTags(null, null, replaceAlbum, replaceYear, replaceTrack).takeUnless {
                    replaceAlbum == null && replaceYear == null && replaceTrack == null
                }
            val basic =
                BasicTags(
                        basicName?.get(0),
                        basicName?.get(1),
                        album,
                        year,
                        track,
                        fills(SuggestionItem.ALBUM_ARTIST),
                        fills(SuggestionItem.DISC)?.toUInt(),
                    )
                    .takeUnless { it == BasicTags(null, null, null, null, null) }
            val lyrics = of(SuggestionItem.LYRICS)?.let { JSONObject(it.after) }
            return PlannedWrite(
                lines =
                    lyrics?.getJSONArray("lines")?.let { array ->
                        List(array.length()) {
                            val line = array.getJSONArray(it)
                            TimedLine(
                                if (line.isNull(0)) null else line.getLong(0).toUInt(),
                                line.getString(1),
                            )
                        }
                    },
                lrc = lyrics?.let { if (it.isNull("lrc")) null else it.getString("lrc") },
                basic = basic,
                cover = of(SuggestionItem.COVER)?.let(pictureOf),
                coverNotes = of(SuggestionItem.COVER)?.coverNotes,
                bpm = of(SuggestionItem.BPM)?.after?.toUInt(),
                names = names,
                genres = text(of(SuggestionItem.GENRE)?.after)?.strings()?.filterNotNull(),
                moods = text(of(SuggestionItem.MOOD)?.after)?.strings()?.filterNotNull(),
                replacing = replacing,
                trackGain = of(SuggestionItem.LOUDNESS)?.after?.let(::suggestedGain),
            )
        }
    }
}
