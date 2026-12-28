package ng.tshia.tiggidytaggidy.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import androidx.core.graphics.scale
import java.io.ByteArrayOutputStream
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.SongDetails
import org.json.JSONArray
import org.json.JSONObject

/** The items a change record can hold (SPEC-changes-shown 1 and 4), in the order the card shows. */
enum class ChangeItem(val key: String) {
    TITLE("title"),
    ARTIST("artist"),
    ALBUM("album"),
    /** Shown since release 10, when the app began to write it (SPEC-more-tags 13). */
    ALBUM_ARTIST("album_artist"),
    YEAR("year"),
    TRACK("track"),
    DISC("disc"),
    COVER("cover"),
    LYRICS("lyrics"),
    GENRE("genre"),
    MOOD("mood"),
    BPM("bpm"),
    /** The track gain in hundredths of a decibel (SPEC-more-tags 7). */
    LOUDNESS("loudness"),
    EXPLICIT("explicit"),
    /** The `.lrc` next to the song: created, or changed, with its line counts. */
    LRC("lrc"),
}

/** Of which kind a song's lyrics are. */
enum class LyricsKind {
    PLAIN,
    SYNCED,
    INSTRUMENTAL,
}

/** One side of an item. An empty side (no text, no cover, no lyrics) is null in [ChangedItem]. */
sealed interface ChangeValue {
    /** A text as the file says it, cut at [ChangeRecords.TEXT_LIMIT] characters ([cut]). */
    data class Text(val text: String, val cut: Boolean = false) : ChangeValue

    data class Number(val value: Long) : ChangeValue

    data class Mark(val on: Boolean) : ChangeValue

    /** Lyrics by their kind and counts, never by their text. */
    data class Lyrics(val kind: LyricsKind, val lines: Int, val timed: Int) : ChangeValue

    /**
     * A cover by its size and type, and a small JPEG of it ([thumb], null when the picture could
     * not be decoded or the thumbnail would be too large).
     */
    data class Picture(
        val width: Int?,
        val height: Int?,
        val mime: String?,
        val thumb: String?,
    ) : ChangeValue

    /** The lines of a `.lrc`. */
    data class Lines(val count: Int) : ChangeValue
}

/**
 * One item that differs between the file before and after. A null side is empty; [beforeRead] is
 * false when that side could not be read (then [before] is null and means "not read").
 */
data class ChangedItem(
    val item: ChangeItem,
    val before: ChangeValue?,
    val after: ChangeValue?,
    val beforeRead: Boolean = true,
)

/**
 * What a write changed, kept with its undo step (SPEC-changes-shown 1): the items that differ, both
 * sides each. [beforeRead] false: the core could not read the song before the write, so nothing is
 * known of the items. JSON, version 1; keys it does not know are ignored when read.
 */
data class ChangeRecord(val items: List<ChangedItem>, val beforeRead: Boolean = true) {
    /** The record with [item] added, or in place of the item of the same kind. */
    fun with(item: ChangedItem): ChangeRecord =
        copy(items = items.filter { it.item != item.item } + item)

    fun toJson(): String =
        JSONObject()
            .put("v", ChangeRecords.VERSION)
            .put("before_read", beforeRead)
            .put(
                "items",
                JSONArray().also { array ->
                    for (c in items) {
                        array.put(
                            JSONObject()
                                .put("k", c.item.key)
                                .put("b", c.before?.toJson() ?: JSONObject.NULL)
                                .put("a", c.after?.toJson() ?: JSONObject.NULL)
                                .put("br", c.beforeRead),
                        )
                    }
                },
            )
            .toString()

    companion object {
        /**
         * The record in [json]; null when there is none, it does not parse, or its version is not
         * one this build knows (SPEC-changes-shown 7).
         */
        fun parse(json: String?): ChangeRecord? =
            try {
                json?.let { parseObject(JSONObject(it)) }
            } catch (e: Exception) {
                Log.w("TiggidyLibrary", "a change record does not parse: $e")
                null
            }

        private fun parseObject(o: JSONObject): ChangeRecord? {
            if (o.optInt("v", -1) != ChangeRecords.VERSION) return null
            val array = o.getJSONArray("items")
            val items =
                (0 until array.length()).mapNotNull { i ->
                    val c = array.getJSONObject(i)
                    // An item this build does not know is left out, not an error.
                    val kind = ChangeItem.entries.firstOrNull { it.key == c.getString("k") }
                    kind?.let {
                        ChangedItem(
                            it,
                            c.optJSONObject("b")?.let(::valueOf),
                            c.optJSONObject("a")?.let(::valueOf),
                            c.optBoolean("br", true),
                        )
                    }
                }
            return ChangeRecord(items, o.optBoolean("before_read", true))
        }

        private fun valueOf(o: JSONObject): ChangeValue =
            when (val type = o.getString("t")) {
                "text" -> ChangeValue.Text(o.getString("s"), o.optBoolean("cut", false))
                "num" -> ChangeValue.Number(o.getLong("n"))
                "mark" -> ChangeValue.Mark(o.getBoolean("on"))
                "lyrics" ->
                    ChangeValue.Lyrics(
                        LyricsKind.valueOf(o.getString("kind")),
                        o.getInt("lines"),
                        o.getInt("timed"),
                    )
                "pic" ->
                    ChangeValue.Picture(
                        o.optInt("w", -1).takeIf { it >= 0 },
                        o.optInt("h", -1).takeIf { it >= 0 },
                        o.optString("mime", "").ifEmpty { null },
                        o.optString("thumb", "").ifEmpty { null },
                    )
                "lines" -> ChangeValue.Lines(o.getInt("n"))
                else -> throw IllegalArgumentException("unknown value type $type")
            }
    }
}

private fun ChangeValue.toJson(): JSONObject =
    when (this) {
        is ChangeValue.Text ->
            JSONObject().put("t", "text").put("s", text).also { if (cut) it.put("cut", true) }
        is ChangeValue.Number -> JSONObject().put("t", "num").put("n", value)
        is ChangeValue.Mark -> JSONObject().put("t", "mark").put("on", on)
        is ChangeValue.Lyrics ->
            JSONObject()
                .put("t", "lyrics")
                .put("kind", kind.name)
                .put("lines", lines)
                .put("timed", timed)
        is ChangeValue.Picture ->
            JSONObject().put("t", "pic").also {
                width?.let { w -> it.put("w", w) }
                height?.let { h -> it.put("h", h) }
                mime?.let { m -> it.put("mime", m) }
                thumb?.let { t -> it.put("thumb", t) }
            }
        is ChangeValue.Lines -> JSONObject().put("t", "lines").put("n", count)
    }

/** A small JPEG of a cover's bytes; null when there is none to make (see [ChangeRecords]). */
fun interface Thumbnails {
    fun of(picture: ByteArray): ByteArray?

    companion object {
        /**
         * The platform's decoder, bounded by sampling: memory grows with 96 px, not the picture.
         */
        val PLATFORM = Thumbnails { picture ->
            try {
                platformThumbnail(picture)
            } catch (e: Exception) {
                // A picture the decoder gives up on is a picture without a thumbnail.
                Log.w("TiggidyLibrary", "a cover cannot be decoded: $e")
                null
            }
        }

        private fun platformThumbnail(picture: ByteArray): ByteArray? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(picture, 0, picture.size, bounds)
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            if (longest <= 0) return null
            var sample = 1
            while (longest / (sample * 2) >= ChangeRecords.THUMB_EDGE) sample *= 2
            val decoded =
                BitmapFactory.decodeByteArray(
                    picture,
                    0,
                    picture.size,
                    BitmapFactory.Options().apply { inSampleSize = sample },
                ) ?: return null
            val scale = ChangeRecords.THUMB_EDGE.toFloat() / maxOf(decoded.width, decoded.height)
            val small =
                if (scale < 1f) {
                    decoded.scale(
                        maxOf(1, (decoded.width * scale).toInt()),
                        maxOf(1, (decoded.height * scale).toInt()),
                    )
                } else {
                    decoded
                }
            val out = ByteArrayOutputStream()
            small.compress(Bitmap.CompressFormat.JPEG, 80, out)
            return out.toByteArray().takeIf { it.size <= ChangeRecords.THUMB_LIMIT }
        }
    }
}

/** What the builder needs from the covers; lazy, because most writes leave the cover alone. */
class CoverSides(
    /** The chosen cover of the file before, or null; may throw when it cannot be read. */
    val before: () -> ByteArray?,
    /** The chosen cover of the file after, or null; may throw. */
    val after: () -> ByteArray?,
    /** The picture the write gave as the cover, when it gave one. */
    val given: ByteArray? = null,
)

object ChangeRecords {
    const val VERSION = 1
    const val TEXT_LIMIT = 200
    const val THUMB_EDGE = 96

    /** A thumbnail larger than this is left out (Claude's choice, library-84's measurement). */
    const val THUMB_LIMIT = 24 * 1024

    /**
     * A cover larger than this many bytes is not compared and not made small: the record says the
     * cover changed and holds no thumbnail (SPEC-changes-shown 13). The app's own limit for a
     * picture it uses (README: over 10 MB is not used).
     */
    const val COVER_LIMIT = 10_000_000

    /**
     * The record of a write from the two reads of the song ([before] null: the core could not read
     * it, so the record is empty and says so). "Differs" is judged on what the core reads, not on
     * what the write meant to change (SPEC-changes-shown 2).
     */
    fun build(
        before: SongDetails?,
        after: SongDetails,
        covers: CoverSides,
        thumbnails: Thumbnails = Thumbnails.PLATFORM,
    ): ChangeRecord {
        if (before == null) return ChangeRecord(emptyList(), beforeRead = false)
        val items = mutableListOf<ChangedItem>()
        fun text(item: ChangeItem, a: String?, b: String?) {
            if (a != b) items += ChangedItem(item, textOf(a), textOf(b))
        }
        fun number(item: ChangeItem, a: Long?, b: Long?) {
            if (a != b) {
                items += ChangedItem(item, a?.let(ChangeValue::Number), b?.let(ChangeValue::Number))
            }
        }
        text(ChangeItem.TITLE, before.tags.title, after.tags.title)
        text(ChangeItem.ARTIST, before.tags.artist, after.tags.artist)
        text(ChangeItem.ALBUM, before.tags.album, after.tags.album)
        text(ChangeItem.ALBUM_ARTIST, before.albumArtist, after.albumArtist)
        number(ChangeItem.YEAR, before.year?.toLong(), after.year?.toLong())
        number(ChangeItem.TRACK, before.trackNumber?.toLong(), after.trackNumber?.toLong())
        number(ChangeItem.DISC, before.discNumber?.toLong(), after.discNumber?.toLong())
        coverItem(before, after, covers, thumbnails)?.let { items += it }
        val lyricsBefore = lyricsOf(before.tags.lyrics)
        val lyricsAfter = lyricsOf(after.tags.lyrics)
        // Different text with the same counts is a change too; "no lyrics" in two spellings is not.
        if (
            (lyricsBefore != null || lyricsAfter != null) && before.tags.lyrics != after.tags.lyrics
        ) {
            items += ChangedItem(ChangeItem.LYRICS, lyricsBefore, lyricsAfter)
        }
        text(ChangeItem.GENRE, before.genre, after.genre)
        text(ChangeItem.MOOD, before.mood, after.mood)
        number(ChangeItem.BPM, before.bpm?.toLong(), after.bpm?.toLong())
        number(ChangeItem.LOUDNESS, before.trackGain?.toLong(), after.trackGain?.toLong())
        if (before.explicit != after.explicit) {
            items +=
                ChangedItem(
                    ChangeItem.EXPLICIT,
                    ChangeValue.Mark(before.explicit),
                    ChangeValue.Mark(after.explicit),
                )
        }
        return ChangeRecord(items)
    }

    /** The `.lrc` item: [textBefore] null for a file the write created. */
    fun lrcItem(textBefore: String?, textAfter: String): ChangedItem =
        ChangedItem(
            ChangeItem.LRC,
            textBefore?.let { ChangeValue.Lines(lrcLines(it)) },
            ChangeValue.Lines(lrcLines(textAfter)),
        )

    private fun lrcLines(text: String) = text.lines().count { it.isNotBlank() }

    private fun textOf(text: String?): ChangeValue? =
        text
            ?.takeIf { it.isNotBlank() }
            ?.let {
                if (it.length > TEXT_LIMIT) ChangeValue.Text(it.take(TEXT_LIMIT), cut = true)
                else ChangeValue.Text(it)
            }

    private fun lyricsOf(state: LyricsState): ChangeValue? {
        val synced = state.synced.orEmpty()
        return when {
            synced.isNotEmpty() ->
                ChangeValue.Lyrics(
                    LyricsKind.SYNCED,
                    synced.size,
                    synced.count { it.startMs != null },
                )
            state.instrumental -> ChangeValue.Lyrics(LyricsKind.INSTRUMENTAL, 0, 0)
            !state.plain.isNullOrBlank() ->
                ChangeValue.Lyrics(LyricsKind.PLAIN, lrcLines(state.plain!!), 0)
            else -> null
        }
    }

    /**
     * The cover item, or null when the cover is the same. Every answer of the readers: no cover on
     * a side (empty side); a read that throws (that side "not read", and the item stays only when
     * the other facts say it differs); a picture the platform cannot decode (sizes and type, no
     * thumbnail).
     */
    private fun coverItem(
        before: SongDetails,
        after: SongDetails,
        covers: CoverSides,
        thumbnails: Thumbnails,
    ): ChangedItem? {
        val infoDiffers = before.cover != after.cover
        if (!infoDiffers && covers.given == null) return null
        var beforeRead = true
        val oldBytes =
            try {
                covers.before()
            } catch (e: Exception) {
                Log.w("TiggidyLibrary", "the cover before the write cannot be read: $e")
                beforeRead = false
                null
            }
        val newBytes =
            covers.given
                ?: try {
                    covers.after()
                } catch (e: Exception) {
                    Log.w("TiggidyLibrary", "the cover after the write cannot be read: $e")
                    null
                }
        // Above the limit nothing is compared and nothing is decoded: the cover changed, whatever
        // the bytes are (the picture the write gave counts too).
        if (oldBytes.isTooLarge() || newBytes.isTooLarge()) {
            fun side(info: CoverInfo?, bytes: ByteArray?) =
                if (bytes.isTooLarge()) {
                    ChangeValue.Picture(
                        info?.width?.toInt(),
                        info?.height?.toInt(),
                        info?.mime,
                        null,
                    )
                } else {
                    pictureOf(info, bytes, thumbnails)
                }
            return ChangedItem(
                ChangeItem.COVER,
                if (beforeRead) side(before.cover, oldBytes) else null,
                side(after.cover, newBytes),
                beforeRead,
            )
        }
        val same =
            !infoDiffers &&
                beforeRead &&
                oldBytes != null &&
                newBytes != null &&
                oldBytes.contentEquals(newBytes)
        if (same) return null
        // Not read before and the facts say nothing changed: nothing is claimed.
        if (!infoDiffers && !beforeRead) return null
        return ChangedItem(
            ChangeItem.COVER,
            if (beforeRead) pictureOf(before.cover, oldBytes, thumbnails) else null,
            pictureOf(after.cover, newBytes, thumbnails),
            beforeRead,
        )
    }

    private fun ByteArray?.isTooLarge() = this != null && size > COVER_LIMIT

    private fun pictureOf(
        info: CoverInfo?,
        bytes: ByteArray?,
        thumbnails: Thumbnails,
    ): ChangeValue? {
        if (info == null && bytes == null) return null
        val thumb = bytes?.let {
            try {
                thumbnails.of(it)
            } catch (e: Exception) {
                // A decoder that throws is a picture without a thumbnail.
                Log.w("TiggidyLibrary", "a cover cannot be made small: $e")
                null
            }
        }
        return ChangeValue.Picture(
            info?.width?.toInt(),
            info?.height?.toInt(),
            info?.mime,
            thumb?.let { Base64.encodeToString(it, Base64.NO_WRAP) },
        )
    }
}
