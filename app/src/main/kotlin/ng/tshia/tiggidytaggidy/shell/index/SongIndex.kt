package ng.tshia.tiggidytaggidy.shell.index

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import org.json.JSONArray
import org.json.JSONObject

/** Which lyrics a song carries; the list reads this without parsing the lines. */
enum class LyricsStatus {
    /** Synchronised lyrics (or an LRC text in a tag). */
    SYNCED,
    /** The instrumental marker. */
    INSTRUMENTAL,
    /** Plain lyrics only. */
    PLAIN,
    /** No lyrics. */
    NONE,
}

/**
 * One row of the index (SPEC-app-shell, *The index*): what reading the song once gave (`tags`
 * details, `quality` facts and light), valid for [stamp]. The bar result is not kept; it is decided
 * from [toDetails] and the settings when drawn. [syncedLines] and [plainText] are the lyrics
 * themselves (owner, 2026-12-02), so the song view shows them without reading the file; they are
 * null when the song has none of that kind. [displayName] is the file name, the list's title when
 * the song has none. [thumbnail] is the name of a file in the app's cache.
 */
data class IndexedSong(
    val uri: Uri,
    val stamp: FileStamp,
    val displayName: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val year: UShort?,
    val trackNumber: UInt?,
    val genre: String?,
    val mood: String?,
    val bpm: UInt?,
    val durationMs: ULong,
    val cover: CoverInfo?,
    val lyrics: LyricsStatus,
    val syncedLines: List<TimedLine>?,
    val plainText: String?,
    /** Whether the file is marked as explicit (SPEC-explicit). */
    val explicit: Boolean,
    val file: FileFacts,
    val light: Light,
    val dateAdded: Long,
    val origin: Origin,
    val thumbnail: String?,
    /** The disc the song is on (SPEC-more-tags). */
    val discNumber: UInt? = null,
    /** The track gain in hundredths of a decibel (SPEC-more-tags). */
    val trackGain: Int? = null,
) {
    /** The row as `check_bar` and the song view take it. */
    fun toDetails(): SongDetails =
        SongDetails(
            tags =
                SongTags(
                    title,
                    artist,
                    album,
                    albumArtist,
                    durationMs,
                    LyricsState(
                        synced = syncedLines,
                        plain = plainText,
                        instrumental = lyrics == LyricsStatus.INSTRUMENTAL,
                    ),
                ),
            albumArtist = albumArtist,
            year = year,
            trackNumber = trackNumber,
            genre = genre,
            mood = mood,
            bpm = bpm,
            cover = cover,
            explicit = explicit,
            file = file,
            discNumber = discNumber,
            trackGain = trackGain,
        )
}

/**
 * The index table in the queue's database: one row per in-scope song, keyed by URI. Each row keeps
 * the [readVersion] it was written with; a row of another version is not current (see
 * [INDEX_READ_VERSION]). Tests pass another version to stand for an older or newer app.
 */
class SongIndex(
    private val db: QueueDatabase,
    private val readVersion: Int = INDEX_READ_VERSION,
) {

    /** Writes [song], replacing the row of the same URI. */
    fun put(song: IndexedSong) {
        val row = ContentValues()
        row.put("uri", song.uri.toString())
        row.put("size", song.stamp.size)
        row.put("date_modified", song.stamp.dateModified)
        row.put("generation_modified", song.stamp.generationModified)
        row.put("display_name", song.displayName)
        row.put("title", song.title)
        row.put("artist", song.artist)
        row.put("album", song.album)
        row.put("album_artist", song.albumArtist)
        row.put("year", song.year?.toLong())
        row.put("track_number", song.trackNumber?.toLong())
        row.put("genre", song.genre)
        row.put("mood", song.mood)
        row.put("bpm", song.bpm?.toLong())
        row.put("duration_ms", song.durationMs.toLong())
        row.put("has_cover", if (song.cover != null) 1 else 0)
        row.put("cover_width", song.cover?.width?.toLong())
        row.put("cover_height", song.cover?.height?.toLong())
        row.put("cover_mime", song.cover?.mime)
        row.put("lyrics", song.lyrics.name)
        row.put("synced_lines", song.syncedLines?.let(::encodeLines))
        row.put("plain_lyrics", song.plainText)
        row.put("explicit", if (song.explicit) 1 else 0)
        row.put("codec", song.file.codec.name)
        row.put("bitrate_kbps", song.file.audioBitrateKbps?.toLong())
        row.put("sample_rate_hz", song.file.sampleRateHz?.toLong())
        row.put("bit_depth", song.file.bitDepth?.toLong())
        row.put("channels", song.file.channels?.toLong())
        row.put("light", song.light.name)
        row.put("date_added", song.dateAdded)
        row.put("origin", song.origin.name)
        row.put("thumbnail", song.thumbnail)
        row.put("disc_number", song.discNumber?.toLong())
        row.put("track_gain", song.trackGain)
        row.put("read_version", readVersion)
        db.writableDatabase.insertWithOnConflict(
            TABLE,
            null,
            row,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    /** The row of [uri], or null. */
    fun get(uri: Uri): IndexedSong? =
        db.readableDatabase
            .rawQuery("SELECT * FROM $TABLE WHERE uri = ?", arrayOf(uri.toString()))
            .use { if (it.moveToFirst()) it.toSong() else null }

    /** Every row, the most recently added song first. */
    fun all(): List<IndexedSong> =
        db.readableDatabase
            .rawQuery("SELECT * FROM $TABLE ORDER BY date_added DESC, uri", null)
            .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.toSong()) } }

    /** Removes the row of [uri] (the song is gone); an unknown URI is ignored. */
    fun delete(uri: Uri) {
        db.writableDatabase.delete(TABLE, "uri = ?", arrayOf(uri.toString()))
    }

    /** The read version the row of [uri] was written with, or null when there is no row. */
    fun readVersionOf(uri: Uri): Int? =
        db.readableDatabase
            .rawQuery("SELECT read_version FROM $TABLE WHERE uri = ?", arrayOf(uri.toString()))
            .use { if (it.moveToFirst()) it.getInt(0) else null }

    /**
     * Whether a row of [uri] exists, was read for exactly [stamp] and with this index's read
     * version; false means read again.
     */
    fun isCurrent(uri: Uri, stamp: FileStamp): Boolean =
        db.readableDatabase
            .rawQuery(
                """
                SELECT 1 FROM $TABLE
                WHERE uri = ? AND size = ? AND date_modified = ? AND generation_modified = ?
                  AND read_version = ?
                """
                    .trimIndent(),
                arrayOf(
                    uri.toString(),
                    stamp.size.toString(),
                    stamp.dateModified.toString(),
                    stamp.generationModified.toString(),
                    readVersion.toString(),
                ),
            )
            .use { it.moveToFirst() }

    private fun Cursor.toSong(): IndexedSong {
        fun text(name: String) = getString(getColumnIndexOrThrow(name))

        fun long(name: String): Long? =
            getColumnIndexOrThrow(name).let { if (isNull(it)) null else getLong(it) }

        return IndexedSong(
            uri = Uri.parse(text("uri")),
            stamp =
                FileStamp(
                    getLong(getColumnIndexOrThrow("size")),
                    getLong(getColumnIndexOrThrow("date_modified")),
                    getLong(getColumnIndexOrThrow("generation_modified")),
                ),
            displayName = text("display_name"),
            title = text("title"),
            artist = text("artist"),
            album = text("album"),
            albumArtist = text("album_artist"),
            year = long("year")?.toUShort(),
            trackNumber = long("track_number")?.toUInt(),
            genre = text("genre"),
            mood = text("mood"),
            bpm = long("bpm")?.toUInt(),
            durationMs = checkNotNull(long("duration_ms")).toULong(),
            cover =
                if (checkNotNull(long("has_cover")) == 1L) {
                    CoverInfo(
                        long("cover_width")?.toUInt(),
                        long("cover_height")?.toUInt(),
                        text("cover_mime"),
                    )
                } else {
                    null
                },
            lyrics = LyricsStatus.valueOf(text("lyrics")),
            syncedLines = text("synced_lines")?.let(::decodeLines),
            plainText = text("plain_lyrics"),
            explicit = long("explicit") == 1L,
            file =
                FileFacts(
                    Codec.valueOf(text("codec")),
                    long("bitrate_kbps")?.toUInt(),
                    long("sample_rate_hz")?.toUInt(),
                    long("bit_depth")?.toUByte(),
                    long("channels")?.toUByte(),
                ),
            light = Light.valueOf(text("light")),
            dateAdded = checkNotNull(long("date_added")),
            origin = Origin.valueOf(text("origin")),
            thumbnail = text("thumbnail"),
            discNumber = long("disc_number")?.toUInt(),
            trackGain = long("track_gain")?.toInt(),
        )
    }

    private companion object {
        const val TABLE = "song_index"

        /** The lines as a JSON array of `[start or null, text]` pairs; exact in both fields. */
        fun encodeLines(lines: List<TimedLine>): String {
            val array = JSONArray()
            for (line in lines) {
                array.put(JSONArray().put(line.startMs?.toLong() ?: JSONObject.NULL).put(line.text))
            }
            return array.toString()
        }

        fun decodeLines(json: String): List<TimedLine> {
            val array = JSONArray(json)
            return List(array.length()) {
                val pair = array.getJSONArray(it)
                TimedLine(
                    if (pair.isNull(0)) null else pair.getLong(0).toUInt(),
                    pair.getString(1),
                )
            }
        }
    }
}
