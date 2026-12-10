package ng.tshia.tiggidytaggidy.library

import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.readCover
import ng.tshia.tiggidytaggidy.core.readSongDetails
import ng.tshia.tiggidytaggidy.core.writeBasicTags
import ng.tshia.tiggidytaggidy.core.writeBpm
import ng.tshia.tiggidytaggidy.core.writeCover
import ng.tshia.tiggidytaggidy.core.writeExplicit
import ng.tshia.tiggidytaggidy.flacWithComments
import ng.tshia.tiggidytaggidy.minimalFlacBytes
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The write check of the basic tags, the cover and the "explicit" mark (SPEC-identify "library",
 * SPEC-cover rule 7, SPEC-explicit 6), and one edit that carries lyrics, tags and cover (SPEC-cover
 * rule 8), on the real core.
 */
@RunWith(RobolectricTestRunner::class)
class WriteCheckTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dir = Files.createTempDirectory("tiggidy-check").toFile()
    private val db = QueueDatabase(context, null)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(2_500u, "two"))
    private val tags = BasicTags("Song", "Band", "LP", 1990u, 3u)
    private val genres = listOf("Electronic", "Hardstyle")
    private val moods = listOf("Energetic", "Dark")

    /** The stamps the library kept as the app's own write left them, by song. */
    private val kept = mutableMapOf<Uri, FileStamp?>()

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    /** The header of a PNG of [side] × [side] px: enough for the core to take it as a PNG. */
    private fun png(side: Int, tail: Byte = 0): ByteArray =
        byteArrayOf(-119, 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10) +
            byteArrayOf(0, 0, 0, 13) +
            "IHDR".toByteArray() +
            byteArrayOf(0, 0, (side shr 8).toByte(), side.toByte()) +
            byteArrayOf(0, 0, (side shr 8).toByte(), side.toByte()) +
            byteArrayOf(8, 2, 0, 0, 0, tail)

    private fun write(bytes: ByteArray, name: String, result: (Song, FileStamp) -> SongResult) =
        File(dir, name)
            .also { it.writeBytes(bytes) }
            .let { song ->
                val files = ContentFiles(mutableMapOf(uri to song))
                val guard =
                    WriteGuard(
                        SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE },
                        SafetyRows(db),
                        ::inspectWithCore,
                    )
                val library =
                    MediaLibrary(
                        files,
                        { uri, stamp -> kept[uri] = stamp },
                        guard,
                        settle = {},
                        pause = {},
                    )
                val outcome = runBlocking {
                    library
                        .write(
                            listOf(result(Song(uri, "Music/", name, "", 1, 1), files.stamp(uri)!!)),
                        )
                        .results
                        .getValue(uri)
                }
                outcome to song
            }

    private fun <T> read(file: File, block: (Int) -> T): T =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { block(it.fd) }

    @Test
    fun lyricsTagsAndCoverGoInOneEditAndReadBackAsWritten() {
        for ((bytes, name) in listOf(silentMp3Bytes() to "a.mp3", minimalFlacBytes() to "a.flac")) {
            val cover = png(600)
            val (outcome, song) =
                write(bytes, name) { s, stamp ->
                    SongResult(
                        s,
                        stamp,
                        songEdit(lines, tags, cover),
                        lyrics = lines,
                        basic = tags,
                        cover = cover,
                    )
                }
            assertEquals(name, WriteResult.WRITTEN, outcome)
            val details = read(song) { readSongDetails(it) }
            assertEquals("Song", details.tags.title)
            assertEquals(3u, details.trackNumber)
            assertEquals(2, details.tags.lyrics.synced.orEmpty().size)
            assertArrayEquals(cover, read(song) { readCover(it) })
        }
    }

    @Test
    fun basicTagsThatDoNotReadBackAsDeclaredPutTheCopyBack() {
        val bytes = silentMp3Bytes()
        val (outcome, song) =
            write(bytes, "a.mp3") { s, stamp ->
                SongResult(
                    s,
                    stamp,
                    { writeBasicTags(it.fd, tags) },
                    basic = tags.copy(album = "Another LP"),
                )
            }
        assertEquals(WriteResult.FAILED, outcome)
        assertArrayEquals(bytes, song.readBytes())
    }

    @Test
    fun aCoverThatDoesNotReadBackAsDeclaredPutsTheCopyBack() {
        val bytes = minimalFlacBytes()
        val (outcome, song) =
            write(bytes, "a.flac") { s, stamp ->
                SongResult(s, stamp, { writeCover(it.fd, png(600)) }, cover = png(600, tail = 1))
            }
        assertEquals(WriteResult.FAILED, outcome)
        assertArrayEquals(bytes, song.readBytes())
    }

    @Test
    fun replacedLyricsThatDoNotReadBackAsDeclaredPutTheCopyBack() {
        val bytes = flacWithComments("LYRICS" to "[00:01.00]one\n[00:02.00]two")
        val one = TimedLine(1_000u, "one")
        for ((declared, expected) in
            listOf(
                ReplacedLyrics.Synced(listOf(one)) to WriteResult.WRITTEN,
                ReplacedLyrics.Synced(listOf(one.copy(text = "One"))) to WriteResult.FAILED,
                ReplacedLyrics.Plain("one") to WriteResult.FAILED,
            )) {
            val edit = replacedLyricsEdit(ReplacedLyrics.Synced(listOf(one)))
            val (outcome, song) =
                write(bytes, "a.flac") { s, stamp ->
                    SongResult(s, stamp, edit, replaced = declared)
                }
            assertEquals("$declared", expected, outcome)
            if (expected == WriteResult.FAILED) assertArrayEquals(bytes, song.readBytes())
        }
    }

    @Test
    fun replacedPlainLyricsThatDoNotReadBackAsDeclaredPutTheCopyBack() {
        val bytes = flacWithComments("LYRICS" to "one\ntwo")
        for ((declared, expected) in
            listOf("one" to WriteResult.WRITTEN, "two" to WriteResult.FAILED)) {
            val edit = replacedLyricsEdit(ReplacedLyrics.Plain("one"))
            val (outcome, song) =
                write(bytes, "a.flac") { s, stamp ->
                    SongResult(s, stamp, edit, replaced = ReplacedLyrics.Plain(declared))
                }
            assertEquals(declared, expected, outcome)
            if (expected == WriteResult.FAILED) assertArrayEquals(bytes, song.readBytes())
        }
    }

    @Test
    fun theExplicitMarkIsSetAndRemovedAndReadBack() {
        for ((bytes, name) in listOf(silentMp3Bytes() to "a.mp3", minimalFlacBytes() to "a.flac")) {
            val (set, marked) =
                write(bytes, name) { s, stamp ->
                    SongResult(s, stamp, songEdit(null, null, null, true), explicit = true)
                }
            assertEquals(name, WriteResult.WRITTEN, set)
            assertEquals(name, true, read(marked) { readSongDetails(it) }.explicit)
            val (removed, plain) =
                write(marked.readBytes(), name) { s, stamp ->
                    SongResult(s, stamp, songEdit(null, null, null, false), explicit = false)
                }
            assertEquals(name, WriteResult.WRITTEN, removed)
            assertEquals(name, false, read(plain) { readSongDetails(it) }.explicit)
        }
    }

    @Test
    fun aMarkThatDoesNotReadBackAsDeclaredPutsTheCopyBack() {
        for (declared in listOf(true, false)) {
            val bytes = silentMp3Bytes()
            val (outcome, song) =
                write(bytes, "a.mp3") { s, stamp ->
                    SongResult(s, stamp, { writeExplicit(it.fd, !declared) }, explicit = declared)
                }
            assertEquals("$declared", WriteResult.FAILED, outcome)
            assertArrayEquals(bytes, song.readBytes())
        }
    }

    @Test
    fun theTempoIsWrittenAndReadBackElseTheCopyGoesBack() {
        for ((bytes, name) in listOf(silentMp3Bytes() to "a.mp3", minimalFlacBytes() to "a.flac")) {
            val (outcome, song) =
                write(bytes, name) { s, stamp ->
                    SongResult(s, stamp, songEdit(null, null, null, bpm = 98u), bpm = 98u)
                }
            assertEquals(name, WriteResult.WRITTEN, outcome)
            assertEquals(name, 98u, read(song) { readSongDetails(it) }.bpm)
            val (other, untouched) =
                write(bytes, name) { s, stamp ->
                    SongResult(s, stamp, songEdit(null, null, null, bpm = 98u), bpm = 99u)
                }
            assertEquals(name, WriteResult.FAILED, other)
            assertArrayEquals(name, bytes, untouched.readBytes())
        }
    }

    @Test
    fun coverAndMarkGoInOneEdit() {
        val cover = png(600)
        val (outcome, song) =
            write(minimalFlacBytes(), "a.flac") { s, stamp ->
                val edit = songEdit(null, null, cover, true)
                SongResult(s, stamp, edit, cover = cover, explicit = true)
            }
        assertEquals(WriteResult.WRITTEN, outcome)
        assertEquals(true, read(song) { readSongDetails(it) }.explicit)
        assertArrayEquals(cover, read(song) { readCover(it) })
    }

    @Test
    fun anEditWithOnlyTagsLeavesLyricsAndCoverAlone() {
        val (outcome, song) =
            write(silentMp3Bytes(), "a.mp3") { s, stamp ->
                SongResult(s, stamp, songEdit(null, tags, null), basic = tags)
            }
        assertEquals(WriteResult.WRITTEN, outcome)
        assertEquals("LP", read(song) { readSongDetails(it) }.tags.album)
        assertEquals(null, read(song) { readCover(it) })
        assertEquals(null, read(song) { readSongDetails(it) }.tags.lyrics.synced)
    }

    /** A song that came with the names of a download, and an album. */
    private fun downloaded(bytes: ByteArray, name: String): ByteArray {
        val before = BasicTags("Band - Song (Official Video)", "Band - Topic", "LP", null, null)
        val (outcome, song) =
            write(bytes, name) { s, stamp -> SongResult(s, stamp, songEdit(null, before, null)) }
        assertEquals(name, WriteResult.WRITTEN, outcome)
        return song.readBytes()
    }

    @Test
    fun theNamesComeInPlaceOfTheSongsOwnAndAreReadBack() {
        for ((bytes, name) in listOf(silentMp3Bytes() to "a.mp3", minimalFlacBytes() to "a.flac")) {
            val names = NewNames("Song", "Band")
            val (outcome, song) =
                write(downloaded(bytes, name), name) { s, stamp ->
                    SongResult(s, stamp, songEdit(null, null, null, names = names), names = names)
                }
            assertEquals(name, WriteResult.WRITTEN, outcome)
            val tags = read(song) { readSongDetails(it) }.tags
            assertEquals(
                name,
                listOf("Song", "Band", "LP"),
                listOf(tags.title, tags.artist, tags.album),
            )
        }
    }

    @Test
    fun aNameThatIsNotGivenStaysAndIsNotCompared() {
        val names = NewNames("Song", null)
        val (outcome, song) =
            write(downloaded(minimalFlacBytes(), "a.flac"), "a.flac") { s, stamp ->
                SongResult(s, stamp, songEdit(null, null, null, names = names), names = names)
            }
        assertEquals(WriteResult.WRITTEN, outcome)
        val tags = read(song) { readSongDetails(it) }.tags
        assertEquals("Song" to "Band - Topic", tags.title to tags.artist)
    }

    @Test
    fun namesThatDoNotReadBackAsDeclaredPutTheCopyBack() {
        for ((bytes, name) in listOf(silentMp3Bytes() to "a.mp3", minimalFlacBytes() to "a.flac")) {
            val before = downloaded(bytes, name)
            for ((written, declared) in
                listOf(
                    NewNames("Song", "Band") to NewNames("Song", "Bands"),
                    NewNames("Song", "Band") to NewNames("Other", "Band"),
                    NewNames("Song", null) to NewNames("Song", "Band"),
                    NewNames(null, "Band") to NewNames("Song", "Band"),
                )) {
                val (outcome, song) =
                    write(before, name) { s, stamp ->
                        val edit = songEdit(null, null, null, names = written)
                        SongResult(s, stamp, edit, names = declared)
                    }
                assertEquals("$name $declared", WriteResult.FAILED, outcome)
                assertArrayEquals("$name $declared", before, song.readBytes())
            }
        }
    }

    @Test
    fun theGenreAndTheMoodAreWrittenAndReadBackAsOneValueEach() {
        for ((bytes, name) in listOf(silentMp3Bytes() to "a.mp3", minimalFlacBytes() to "a.flac")) {
            val (outcome, song) =
                write(bytes, name) { s, stamp ->
                    val edit = songEdit(null, null, null, genres = genres, moods = moods)
                    SongResult(s, stamp, edit, genres = genres, moods = moods)
                }
            assertEquals(name, WriteResult.WRITTEN, outcome)
            val details = read(song) { readSongDetails(it) }
            assertEquals(name, "Electronic; Hardstyle", details.genre)
            assertEquals(name, "Energetic; Dark", details.mood)
        }
    }

    @Test
    fun aGenreWithoutAMoodLeavesTheMoodAloneAndNotCompared() {
        val before = flacWithComments("MOOD" to "Calm")
        val (outcome, song) =
            write(before, "a.flac") { s, stamp ->
                SongResult(
                    s,
                    stamp,
                    songEdit(null, null, null, genres = genres),
                    genres = genres,
                )
            }
        assertEquals(WriteResult.WRITTEN, outcome)
        val details = read(song) { readSongDetails(it) }
        assertEquals("Electronic; Hardstyle" to "Calm", details.genre to details.mood)
    }

    @Test
    fun aGenreOrAMoodThatDoesNotReadBackAsDeclaredPutsTheCopyBack() {
        for ((bytes, name) in listOf(silentMp3Bytes() to "a.mp3", minimalFlacBytes() to "a.flac")) {
            for ((declaredGenres, declaredMoods) in
                listOf(
                    listOf("Electronic") to moods,
                    genres.reversed() to moods,
                    genres to listOf("Energetic"),
                    genres to moods.reversed(),
                    listOf("Electronic; Hardstyle") to moods,
                )) {
                val (outcome, song) =
                    write(bytes, name) { s, stamp ->
                        val edit = songEdit(null, null, null, genres = genres, moods = moods)
                        SongResult(s, stamp, edit, genres = declaredGenres, moods = declaredMoods)
                    }
                val case = "$name $declaredGenres $declaredMoods"
                // Joined, the last one is what the file holds: it is the same value.
                val expected =
                    if (declaredGenres == listOf("Electronic; Hardstyle") && declaredMoods == moods)
                        WriteResult.WRITTEN
                    else WriteResult.FAILED
                assertEquals(case, expected, outcome)
                if (expected == WriteResult.FAILED) assertArrayEquals(case, bytes, song.readBytes())
            }
        }
    }

    @Test
    fun aGenreOrAMoodTheFileDoesNotHoldAtAllPutsTheCopyBack() {
        for (declared in listOf(genres to null, null to moods)) {
            val bytes = silentMp3Bytes()
            val (outcome, song) =
                write(bytes, "a.mp3") { s, stamp ->
                    SongResult(
                        s,
                        stamp,
                        { writeBpm(it.fd, 98u) },
                        genres = declared.first,
                        moods = declared.second,
                    )
                }
            assertEquals("$declared", WriteResult.FAILED, outcome)
            assertArrayEquals("$declared", bytes, song.readBytes())
        }
    }

    @Test
    fun theAppsOwnWriteOfAGenreAndAMoodKeepsTheStampItLeft() {
        for ((bytes, name) in listOf(silentMp3Bytes() to "a.mp3", minimalFlacBytes() to "a.flac")) {
            kept.clear()
            val before = bytes.size.toLong()
            val (outcome, song) =
                write(bytes, name) { s, stamp ->
                    val edit = songEdit(null, null, null, genres = genres, moods = moods)
                    SongResult(s, stamp, edit, genres = genres, moods = moods)
                }
            assertEquals(name, WriteResult.WRITTEN, outcome)
            // The stamp of the file as the write left it, so that the song is not new again.
            val stamp = kept.getValue(uri)
            assertEquals(name, FileStamp(song.length(), 1, 1), stamp)
            assertNotEquals(name, before, stamp?.size)
        }
    }

    @Test
    fun aGenreNameThatLooksLikeAnId3v1ReferenceIsWrittenAsItIsAndNotJudgedFailed() {
        // Review of tags-25: lofty reads "(Post) Punk" as "Post" from an ID3v2 tag; the app reads
        // it as
        // the tag holds it.
        val genre = listOf("(Post) Punk")
        val (outcome, song) =
            write(silentMp3Bytes(), "a.mp3") { s, stamp ->
                SongResult(s, stamp, songEdit(null, null, null, genres = genre), genres = genre)
            }
        assertEquals(WriteResult.WRITTEN, outcome)
        assertEquals("(Post) Punk", read(song) { readSongDetails(it) }.genre)
    }

    @Test
    fun aGenreNameThatIsAnOldReferenceIsRefusedForAnMp3AndTheFileStaysButWrittenToAFlac() {
        for (genre in listOf("17", "(17)", "RX", "CR", "(17)Rock")) {
            val names = listOf(genre)
            val mp3 = silentMp3Bytes()
            val (refused, song) =
                write(mp3, "a.mp3") { s, stamp ->
                    SongResult(s, stamp, songEdit(null, null, null, genres = names), genres = names)
                }
            assertEquals(genre, WriteResult.UNSUPPORTED, refused)
            assertArrayEquals(genre, mp3, song.readBytes())
            val (written, flac) =
                write(minimalFlacBytes(), "a.flac") { s, stamp ->
                    SongResult(s, stamp, songEdit(null, null, null, genres = names), genres = names)
                }
            assertEquals(genre, WriteResult.WRITTEN, written)
            assertEquals(genre, genre, read(flac) { readSongDetails(it) }.genre)
        }
    }
}
