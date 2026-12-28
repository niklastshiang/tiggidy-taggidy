package ng.tshia.tiggidytaggidy.library

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.core.readSongDetails
import ng.tshia.tiggidytaggidy.minimalFlacBytes
import ng.tshia.tiggidytaggidy.minimalM4aBytes
import ng.tshia.tiggidytaggidy.minimalOpusBytes
import ng.tshia.tiggidytaggidy.minimalWavBytes
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Every kind of write leaves a step with its change record, and a write that is put back leaves
 * neither (SPEC-changes-shown 1, 10, 13); the writes are the real core's, over files of four
 * formats. Every write of the app goes through `MediaLibrary.write` and one call of `keepStep`.
 */
@RunWith(RobolectricTestRunner::class)
class UndoChangesAllPathsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dir = Files.createTempDirectory("tiggidy-changes-paths").toFile()
    private val db = QueueDatabase(context, null)
    private val queue = SongQueue(db)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private val song = Song(uri, "Music/", "a.audio", "audio/mpeg", 1, 1)
    private val file = File(dir, "a.audio")
    private var undoRoom = Long.MAX_VALUE
    private val parts = UndoParts(File(dir, "undo")) { undoRoom }
    private val copies = SafetyCopies(File(dir, "safety")) { Long.MAX_VALUE }
    private val steps = UndoSteps(db)
    private val rows = SafetyRows(db)
    private var lrc: String? = null
    private var inspections = 0
    private var failFirstInspection = false
    private var thumbnails = Thumbnails.PLATFORM

    private val disk =
        object : MediaFiles by ContentFiles(mutableMapOf(uri to file)) {
            override fun stamp(uri: Uri): FileStamp? =
                file
                    .takeIf { it.exists() }
                    ?.let { FileStamp(it.length(), it.readBytes().contentHashCode().toLong(), 1) }

            override fun findLrc(placement: LrcPlacement): LrcFile? = lrc?.let {
                LrcFile(Uri.parse("content://media/external/file/900"), true)
            }

            override fun createLrc(placement: LrcPlacement, text: String): Uri? {
                lrc = text
                return Uri.parse("content://media/external/file/900")
            }

            override fun updateLrc(uri: Uri, text: String) {
                lrc = text
            }

            override fun readLrc(uri: Uri): String? = lrc
        }

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    private val formats =
        listOf(
            "mp3" to ::silentMp3Bytes,
            "flac" to ::minimalFlacBytes,
            "m4a" to ::minimalM4aBytes,
            "opus" to ::minimalOpusBytes,
        )

    private fun inspect(descriptor: ParcelFileDescriptor): SongDetails {
        if (failFirstInspection && inspections++ == 0) error("the core cannot read the song")
        return inspectWithCore(descriptor)
    }

    private fun write(result: SongResult): WriteResult = runBlocking {
        MediaLibrary(
                disk,
                queue,
                WriteGuard(
                    copies,
                    rows,
                    ::inspect,
                    active = ActiveWrites(),
                    undo = UndoStore(parts, steps),
                    thumbnails = thumbnails,
                ),
                settle = {},
            )
            .write(listOf(result))
            .results
            .getValue(uri)
    }

    private fun resultOf(
        edit: (ParcelFileDescriptor) -> Unit,
        lrc: String? = null,
        lyrics: List<TimedLine>? = null,
        basic: BasicTags? = null,
        cover: ByteArray? = null,
        explicit: Boolean? = null,
        bpm: UInt? = null,
        names: NewNames? = null,
        genres: List<String>? = null,
        moods: List<String>? = null,
        replaced: ReplacedLyrics? = null,
        trackGain: TrackGain? = null,
    ) =
        SongResult(
            song,
            disk.stamp(uri)!!,
            edit,
            lrc = lrc,
            lyrics = lyrics,
            basic = basic,
            cover = cover,
            explicit = explicit,
            bpm = bpm,
            names = names,
            genres = genres,
            moods = moods,
            replaced = replaced,
            trackGain = trackGain,
        )

    private fun recordOfNewest(): ChangeRecord =
        ChangeRecord.parse(steps.newest(uri)!!.changes).also { assertNotNull(it) }!!

    private fun itemsOfNewest() = recordOfNewest().items.map { it.item }

    private fun jpeg(side: Int, color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        return ByteArrayOutputStream()
            .also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            .toByteArray()
    }

    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(2_000u, "two"))

    private fun details() =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
            readSongDetails(it.fd)
        }

    @Test
    fun everyKindOfWriteLeavesAStepWithTheRecordOfWhatItChanged() {
        for ((format, bytes) in formats) {
            steps.all().forEach { steps.delete(it.id) }
            file.writeBytes(bytes())
            val tag = "$format:"
            fun check(
                what: String,
                result: SongResult,
                expected: Set<ChangeItem>,
            ) {
                assertEquals(tag + what, WriteResult.WRITTEN, write(result))
                assertEquals(tag + what, expected, itemsOfNewest().toSet())
            }
            check(
                "lyrics",
                resultOf(syncedLyricsEdit(lines), lyrics = lines),
                setOf(ChangeItem.LYRICS),
            )
            check(
                "album, year, track",
                resultOf(
                    songEdit(null, null, null, replacing = BasicTags(null, null, "LP", 1999u, 3u)),
                    basic = BasicTags(null, null, "LP", 1999u, 3u),
                ),
                setOf(ChangeItem.ALBUM, ChangeItem.YEAR, ChangeItem.TRACK),
            )
            val more = BasicTags(null, null, null, null, null, "Various Artists", 2u)
            check(
                "album artist, disc",
                resultOf(songEdit(null, null, null, replacing = more), basic = more),
                setOf(ChangeItem.ALBUM_ARTIST, ChangeItem.DISC),
            )
            check(
                "loudness",
                resultOf(
                    songEdit(null, null, null, trackGain = TrackGain(-650, 988_553u)),
                    trackGain = TrackGain(-650, 988_553u),
                ),
                setOf(ChangeItem.LOUDNESS),
            )
            check(
                "names",
                resultOf(
                    songEdit(null, null, null, names = NewNames("Title", "Artist")),
                    names = NewNames("Title", "Artist"),
                ),
                setOf(ChangeItem.TITLE, ChangeItem.ARTIST),
            )
            check(
                "explicit",
                resultOf(songEdit(null, null, null, explicit = true), explicit = true),
                setOf(ChangeItem.EXPLICIT),
            )
            check(
                "bpm",
                resultOf(songEdit(null, null, null, bpm = 120u), bpm = 120u),
                setOf(ChangeItem.BPM),
            )
            check(
                "genre",
                resultOf(
                    songEdit(null, null, null, genres = listOf("Rock", "Pop")),
                    genres = listOf("Rock", "Pop"),
                ),
                setOf(ChangeItem.GENRE),
            )
            check(
                "mood",
                resultOf(
                    songEdit(null, null, null, moods = listOf("calm")),
                    moods = listOf("calm"),
                ),
                setOf(ChangeItem.MOOD),
            )
            val red = jpeg(300, Color.RED)
            check(
                "cover",
                resultOf(songEdit(null, null, red), cover = red),
                setOf(ChangeItem.COVER),
            )
            val cover = recordOfNewest().items.single()
            assertNull(tag + "no cover before", cover.before)
            val picture = cover.after as ChangeValue.Picture
            assertEquals(tag, 300, picture.width)
            assertNotNull(tag, picture.thumb)
            // The same picture again is no change of the cover.
            check("same cover", resultOf(songEdit(null, null, red), cover = red), emptySet())
            // The song is rewritten and no item differs: an empty list, not a missing record.
            assertEquals(tag, emptyList<ChangedItem>(), recordOfNewest().items)
            assertTrue(tag, recordOfNewest().beforeRead)
            val green = jpeg(200, Color.GREEN)
            check(
                "another cover",
                resultOf(songEdit(null, null, green), cover = green),
                setOf(ChangeItem.COVER),
            )
            assertNotNull(
                tag,
                (recordOfNewest().items.single().before as ChangeValue.Picture).thumb,
            )
            check(
                "replaced lyrics",
                resultOf(
                    replacedLyricsEdit(ReplacedLyrics.Synced(listOf(TimedLine(1_000u, "uno")))),
                    replaced = ReplacedLyrics.Synced(listOf(TimedLine(1_000u, "uno"))),
                ),
                setOf(ChangeItem.LYRICS),
            )
        }
    }

    @Test
    fun theLrcIsPartOfTheRecordOfTheStepThatWroteItAndAnLrcOfAnotherKindOfFileHasARecordOfItsOwn() {
        file.writeBytes(silentMp3Bytes())
        assertEquals(
            WriteResult.WRITTEN,
            write(
                resultOf(
                    syncedLyricsEdit(lines),
                    lrc = "[00:01.00]one\n[00:02.00]two",
                    lyrics = lines,
                ),
            ),
        )
        val created = recordOfNewest()
        assertEquals(
            setOf(ChangeItem.LYRICS, ChangeItem.LRC),
            created.items.map { it.item }.toSet(),
        )
        assertEquals(
            ChangedItem(ChangeItem.LRC, null, ChangeValue.Lines(2)),
            created.items.first { it.item == ChangeItem.LRC },
        )
        val newer = listOf(TimedLine(1_000u, "uno"))
        assertEquals(
            WriteResult.WRITTEN,
            write(resultOf(syncedLyricsEdit(newer), lrc = "[00:01.00]uno", lyrics = newer)),
        )
        assertEquals(
            ChangedItem(ChangeItem.LRC, ChangeValue.Lines(2), ChangeValue.Lines(1)),
            recordOfNewest().items.first { it.item == ChangeItem.LRC },
        )
        // A file whose tags the core does not write: the step of the `.lrc` alone has its record.
        steps.all().forEach { steps.delete(it.id) }
        file.writeBytes(minimalWavBytes())
        lrc = null
        assertEquals(
            WriteResult.UNSUPPORTED,
            write(resultOf(syncedLyricsEdit(lines), lrc = "[00:01.00]one", lyrics = lines)),
        )
        val only = steps.newest(uri)!!
        assertNull(only.part)
        assertEquals(
            ChangeRecord(listOf(ChangedItem(ChangeItem.LRC, null, ChangeValue.Lines(1)))),
            ChangeRecord.parse(only.changes),
        )
    }

    @Test
    fun aWriteThatIsPutBackLeavesNeitherAStepNorARecord() {
        val bytes = silentMp3Bytes()
        file.writeBytes(bytes)
        // No room for the step.
        undoRoom = 0
        assertEquals(WriteResult.NO_ROOM, write(resultOf(syncedLyricsEdit(lines), lyrics = lines)))
        undoRoom = Long.MAX_VALUE
        assertEquals(emptyList<UndoStep>(), steps.all())
        assertEquals(0L, steps.changesBytes())
        // A check that fails (the lines read back are not the ones given).
        val other = listOf(TimedLine(9_000u, "other"))
        assertEquals(WriteResult.FAILED, write(resultOf(syncedLyricsEdit(lines), lyrics = other)))
        assertEquals(emptyList<UndoStep>(), steps.all())
        assertEquals(bytes.toList(), file.readBytes().toList())
        // What comes with the step fails: step and record are in one transaction.
        val failing =
            resultOf(syncedLyricsEdit(lines), lyrics = lines).let {
                SongResult(
                    it.song,
                    it.stamp,
                    it.edit,
                    lyrics = lines,
                    alongsideStep = { error("the bookkeeping failed") },
                )
            }
        assertEquals(WriteResult.NO_ROOM, write(failing))
        assertEquals(emptyList<UndoStep>(), steps.all())
        assertEquals(0L, steps.changesBytes())
    }

    @Test
    fun aCoreThatCannotReadTheSongBeforeStillWritesAndTheRecordSaysSo() {
        file.writeBytes(silentMp3Bytes())
        failFirstInspection = true
        assertEquals(WriteResult.WRITTEN, write(resultOf(syncedLyricsEdit(lines), lyrics = lines)))
        val record = recordOfNewest()
        assertEquals(false, record.beforeRead)
        assertEquals(emptyList<ChangedItem>(), record.items)
    }

    @Test
    fun aDecoderThatThrowsOrReturnsNothingStillEndsWrittenWithTheCoverItemAndNoThumbnail() {
        for (broken in listOf(Thumbnails { null }, Thumbnails { error("decoder") })) {
            steps.all().forEach { steps.delete(it.id) }
            file.writeBytes(silentMp3Bytes())
            thumbnails = broken
            val red = jpeg(120, Color.RED)
            assertEquals(
                WriteResult.WRITTEN,
                write(resultOf(songEdit(null, null, red), cover = red)),
            )
            val picture = recordOfNewest().items.single().after as ChangeValue.Picture
            assertEquals(120, picture.width)
            assertNull(picture.thumb)
        }
    }

    @Test
    fun aCoverAboveTheLimitIsNeitherComparedNorDecodedAndTheWriteStillEndsWrittenWithItsStep() {
        file.writeBytes(silentMp3Bytes())
        // A picture with trailing bytes after its end: still a picture, above the limit.
        val red = jpeg(120, Color.RED).let { it + ByteArray(ChangeRecords.COVER_LIMIT) }
        var decoded = 0
        thumbnails = Thumbnails {
            decoded++
            null
        }
        assertEquals(
            WriteResult.WRITTEN,
            write(resultOf(songEdit(null, null, red), cover = red)),
        )
        val item = recordOfNewest().items.single()
        assertEquals(ChangeItem.COVER, item.item)
        assertNull(item.before)
        val picture = item.after as ChangeValue.Picture
        assertEquals(120, picture.width)
        assertNull(picture.thumb)
        assertEquals(0, decoded)
        assertEquals(1, steps.all().size)
    }

    @Test
    fun aPictureTheWriteGaveAboveTheLimitIsNotCompared() {
        file.writeBytes(silentMp3Bytes())
        val huge = ByteArray(ChangeRecords.COVER_LIMIT + 1)
        val sides = CoverSides(before = { null }, after = { error("not read") }, given = huge)
        val details = details()
        var decoded = 0
        val record =
            ChangeRecords.build(
                details,
                details,
                sides,
                Thumbnails {
                    decoded++
                    null
                },
            )
        assertEquals(0, decoded)
        val picture = record.items.single().after as ChangeValue.Picture
        assertEquals(ChangeItem.COVER, record.items.single().item)
        assertNull(picture.thumb)
    }

    @Test
    fun aRecordBuilderThatThrowsAnErrorStillEndsWrittenWithTheStepAndNoRecord() {
        file.writeBytes(silentMp3Bytes())
        thumbnails = Thumbnails { throw OutOfMemoryError("the picture") }
        val red = jpeg(120, Color.RED)
        assertEquals(
            WriteResult.WRITTEN,
            write(resultOf(songEdit(null, null, red), cover = red)),
        )
        val step = steps.newest(uri)!!
        assertNull(step.changes)
        assertTrue(steps.all().size == 1)
    }

    @Test
    fun everyWayAStepGoesTakesItsRecordAlongAndTheRoomFigureCountsIt() {
        file.writeBytes(silentMp3Bytes())
        val store = UndoStore(parts, steps)
        assertEquals(WriteResult.WRITTEN, write(resultOf(syncedLyricsEdit(lines), lyrics = lines)))
        val partBytes = parts.bytes()
        assertTrue(steps.changesBytes() > 0)
        assertEquals(partBytes + steps.changesBytes(), store.bytes())
        // Taken back.
        val taker = UndoTaker(disk, steps, parts, copies, rows, queue, ActiveWrites(), {}, {})
        assertEquals(TakeBackResult.TAKEN_BACK, runBlocking { taker.takeBack(song).result })
        assertEquals(0L, steps.changesBytes())
        assertEquals(emptyList<UndoStep>(), steps.all())
        // Forgotten (changed outside), and "Delete undo data".
        file.writeBytes(silentMp3Bytes())
        assertEquals(WriteResult.WRITTEN, write(resultOf(syncedLyricsEdit(lines), lyrics = lines)))
        store.forget(uri)
        assertEquals(0L, steps.changesBytes())
        file.writeBytes(silentMp3Bytes())
        assertEquals(WriteResult.WRITTEN, write(resultOf(syncedLyricsEdit(lines), lyrics = lines)))
        store.clear()
        assertEquals(0L, store.bytes())
        // The sweep of a song that is gone.
        file.writeBytes(silentMp3Bytes())
        assertEquals(WriteResult.WRITTEN, write(resultOf(syncedLyricsEdit(lines), lyrics = lines)))
        file.delete()
        store.sweep(disk)
        assertEquals(0L, steps.changesBytes())
        assertEquals(emptyList<UndoStep>(), steps.all())
    }
}
