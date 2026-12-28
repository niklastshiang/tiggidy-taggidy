package ng.tshia.tiggidytaggidy.shell.index

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.pipeline.SettledItems
import ng.tshia.tiggidytaggidy.pipeline.suggestionStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** A library over files in [folder]; the stamps are the test's to set. */
private class FakeLibrary(private val folder: File) : Library {
    val stamps = mutableMapOf<Uri, FileStamp>()
    val failing = mutableSetOf<Uri>()
    var opened = 0
    var outcome = WriteResult.WRITTEN

    override fun openForReading(song: Song): OpenedSong {
        check(song.uri !in failing) { "cannot open" }
        opened++
        val file = File(folder, "f${song.generationAdded}").apply { writeBytes(byteArrayOf(1)) }
        return OpenedSong(
            song,
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY),
            stamps.getValue(song.uri),
        )
    }

    override suspend fun write(batch: List<SongResult>) =
        WriteOutcome(batch.associate { it.song.uri to outcome })
}

private class FakeThumbnails : Thumbnails {
    val files = mutableSetOf<String>()
    var works = true

    override fun create(cover: ByteArray, name: String): Boolean {
        if (works) files += name
        return works
    }

    override fun delete(name: String) {
        files -= name
    }
}

@RunWith(RobolectricTestRunner::class)
class SongIndexerTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "indexer-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var index: SongIndex
    private lateinit var library: FakeLibrary
    private val thumbnails = FakeThumbnails()
    private val dates = mutableMapOf<Uri, Long>()
    private val origins = mutableMapOf<Uri, Origin>()
    private var detailsOf: (Int) -> SongDetails = { details() }
    private var coverBytes: (Int) -> ByteArray? = { byteArrayOf(9) }
    private val gone = mutableListOf<Uri>()
    private val reallyGone = mutableListOf<Boolean>()
    private lateinit var indexer: SongIndexer
    private val folder = java.nio.file.Files.createTempDirectory("indexer").toFile()

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        index = SongIndex(db)
        library = FakeLibrary(folder)
        indexer =
            SongIndexer(
                library,
                index,
                thumbnails,
                { library.stamps[it] },
                { dates[it] },
                { origins[it.uri] },
                Dispatchers.Unconfined,
                { detailsOf(it) },
                { coverBytes(it) },
                onGone = { uri, really ->
                    gone += uri
                    reallyGone += really
                },
            )
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
        folder.deleteRecursively()
    }

    private fun song(id: Int): Song {
        val song =
            Song(
                Uri.parse("content://media/external/audio/media/$id"),
                "Download/",
                "song$id.mp3",
                "audio/mpeg",
                180_000L,
                id.toLong(),
            )
        library.stamps.putIfAbsent(song.uri, FileStamp(100L + id, 5, 7))
        dates.putIfAbsent(song.uri, 1_000L + id)
        origins.putIfAbsent(song.uri, Origin.NEW)
        return song
    }

    private fun details(
        lyrics: LyricsState = LyricsState(listOf(TimedLine(1000u, "la")), "la", false),
        cover: CoverInfo? = CoverInfo(1200u, 1200u, "image/jpeg"),
        file: FileFacts = FileFacts(Codec.FLAC, null, 44_100u, 16u.toUByte(), 2u.toUByte()),
        explicit: Boolean = false,
    ) =
        SongDetails(
            SongTags("T", "A", "Al", "AA", 200_000uL, lyrics),
            "AA",
            2001u.toUShort(),
            3u,
            "Rock",
            "Calm",
            100u,
            cover,
            explicit,
            file,
        )

    private fun update(song: Song) = runBlocking { indexer.update(song) }

    @Test
    fun oneSongIsIndexedWithTheRightFields() {
        val song = song(1)
        origins[song.uri] = Origin.BACKLOG
        assertEquals(IndexResult.INDEXED, update(song))
        val row = checkNotNull(index.get(song.uri))
        assertEquals(library.stamps[song.uri], row.stamp)
        assertEquals(song.displayName, row.displayName)
        assertEquals("T", row.title)
        assertEquals("AA", row.albumArtist)
        assertEquals(200_000uL, row.durationMs)
        assertEquals(CoverInfo(1200u, 1200u, "image/jpeg"), row.cover)
        assertEquals(LyricsStatus.SYNCED, row.lyrics)
        assertEquals(listOf(TimedLine(1000u, "la")), row.syncedLines)
        assertEquals("la", row.plainText)
        assertEquals(Light.GREEN, row.light)
        assertEquals(1_001L, row.dateAdded)
        assertEquals(Origin.BACKLOG, row.origin)
        assertEquals(setOf(row.thumbnail), thumbnails.files)
        assertEquals(thumbnailName(song.uri, row.stamp), row.thumbnail)
    }

    @Test
    fun theExplicitMarkComesFromTheSong() {
        val plain = song(1)
        val marked = song(2)
        val _ = update(plain)
        detailsOf = { details(explicit = true) }
        val _ = update(marked)
        assertEquals(false, checkNotNull(index.get(plain.uri)).explicit)
        assertEquals(true, checkNotNull(index.get(marked.uri)).explicit)
    }

    @Test
    fun theLyricsStatusFollowsWhatTheSongCarries() {
        fun status(lyrics: LyricsState): LyricsStatus {
            detailsOf = { details(lyrics) }
            val song = song(lyrics.hashCode().and(0xffff))
            library.stamps[song.uri] = FileStamp(1, 1, lyrics.hashCode().toLong())
            update(song)
            return checkNotNull(index.get(song.uri)).lyrics
        }
        assertEquals(LyricsStatus.INSTRUMENTAL, status(LyricsState(null, null, true)))
        assertEquals(LyricsStatus.PLAIN, status(LyricsState(null, "words", false)))
        assertEquals(LyricsStatus.NONE, status(LyricsState(null, null, false)))
    }

    @Test
    fun aSongWithoutACoverGetsNoThumbnailAndABadCoverReadIsTolerated() {
        detailsOf = { details(cover = null) }
        update(song(1))
        assertNull(index.get(song(1).uri)!!.thumbnail)
        detailsOf = { details() }
        coverBytes = { throw TagsException.Io("bad") }
        update(song(2))
        assertNull(index.get(song(2).uri)!!.thumbnail)
        assertTrue(thumbnails.files.isEmpty())
    }

    @Test
    fun aThumbnailThatCannotBeMadeLeavesTheNameEmpty() {
        thumbnails.works = false
        update(song(1))
        assertNull(index.get(song(1).uri)!!.thumbnail)
    }

    @Test
    fun anUnopenableOrUnreadableSongIsSkippedAndKeepsItsOldRow() {
        val song = song(1)
        update(song)
        val before = index.get(song.uri)
        library.stamps[song.uri] = FileStamp(1, 2, 3)
        library.failing += song.uri
        assertEquals(IndexResult.SKIPPED, update(song))
        library.failing.clear()
        detailsOf = { throw TagsException.Io("unreadable") }
        assertEquals(IndexResult.SKIPPED, update(song))
        assertEquals(before, index.get(song.uri))
        val other = song(2)
        assertEquals(IndexResult.SKIPPED, update(other))
        assertNull(index.get(other.uri))
    }

    @Test
    fun aGoneSongIsRemovedWithItsThumbnail() {
        val song = song(1)
        update(song)
        assertEquals(1, thumbnails.files.size)
        library.stamps.remove(song.uri)
        assertEquals(IndexResult.GONE, update(song))
        assertNull(index.get(song.uri))
        assertTrue(thumbnails.files.isEmpty())
        // SPEC-cover 13, from release 6 on: what the swipe found goes with the song.
        assertEquals(listOf(song.uri), gone)
    }

    @Test
    fun aCurrentRowIsNotReadAgainAndAChangedStampReplacesRowAndThumbnail() {
        val song = song(1)
        update(song)
        val first = index.get(song.uri)!!
        assertEquals(IndexResult.CURRENT, update(song))
        assertEquals(1, library.opened)
        library.stamps[song.uri] = FileStamp(500, 6, 8)
        detailsOf = { details().copy(mood = "Wild") }
        assertEquals(IndexResult.INDEXED, update(song))
        val second = index.get(song.uri)!!
        assertEquals("Wild", second.mood)
        assertFalse(first.thumbnail == second.thumbnail)
        assertEquals(setOf(second.thumbnail), thumbnails.files)
    }

    @Test
    fun aRowOfAnOlderReadVersionIsReadAgainAndThenCurrent() {
        val song = song(1)
        update(song)
        SongIndex(db, readVersion = 1).put(index.get(song.uri)!!)
        assertEquals(1, index.readVersionOf(song.uri))
        detailsOf = { details().copy(mood = "Fixed") }
        assertEquals(IndexResult.INDEXED, update(song))
        assertEquals("Fixed", index.get(song.uri)!!.mood)
        assertEquals(INDEX_READ_VERSION, index.readVersionOf(song.uri))
        assertEquals(setOf(index.get(song.uri)!!.thumbnail), thumbnails.files)
        assertEquals(IndexResult.CURRENT, update(song))
    }

    @Test
    fun aScanReadsOldVersionRowsOfUnchangedSongsAgain() {
        val songs = listOf(song(1), song(2))
        songs.forEach { update(it) }
        val old = SongIndex(db, readVersion = 1)
        songs.forEach { old.put(index.get(it.uri)!!) }
        val opened = library.opened
        runBlocking { IndexScan({ songs }, { songs }, indexer).run() }
        assertEquals(opened + 2, library.opened)
        assertEquals(
            listOf(INDEX_READ_VERSION, INDEX_READ_VERSION),
            songs.map { index.readVersionOf(it.uri) },
        )
    }

    @Test
    fun aMissingDateOrOriginFallsBackToTheOldRowThenToDefaults() {
        val song = song(1)
        dates.remove(song.uri)
        origins.remove(song.uri)
        update(song)
        assertEquals(0L, index.get(song.uri)!!.dateAdded)
        assertEquals(Origin.NEW, index.get(song.uri)!!.origin)
        dates[song.uri] = 77L
        origins[song.uri] = Origin.BACKLOG
        library.stamps[song.uri] = FileStamp(1, 1, 1)
        update(song)
        dates.remove(song.uri)
        origins.remove(song.uri)
        library.stamps[song.uri] = FileStamp(2, 2, 2)
        update(song)
        assertEquals(77L, index.get(song.uri)!!.dateAdded)
        assertEquals(Origin.BACKLOG, index.get(song.uri)!!.origin)
    }

    @Test
    fun theIndexerSaysWhetherTheFileIsReallyGoneOrOnlyLeftTheScope() {
        val song = song(1)
        update(song)
        // Left the scope: the media index still has a stamp for the file, so it still exists.
        runBlocking { indexer.remove(song.uri) }
        assertEquals(listOf(false), reallyGone)
        // Deleted: no stamp any more.
        update(song)
        library.stamps.remove(song.uri)
        assertEquals(IndexResult.GONE, update(song))
        assertEquals(listOf(false, true), reallyGone)
    }

    @Test
    fun removeDeletesTheRowAndItsThumbnail() {
        update(song(1))
        runBlocking { indexer.remove(song(1).uri) }
        assertNull(index.get(song(1).uri))
        assertTrue(thumbnails.files.isEmpty())
        assertEquals(listOf(song(1).uri), gone)
        runBlocking { indexer.remove(song(9).uri) }
    }

    @Test
    fun syncCountsProgressSkipsCurrentRowsAndDropsRowsOfUnknownSongs() {
        update(song(1))
        update(song(9))
        val opened = library.opened
        val done = mutableListOf<Int>()
        runBlocking { indexer.sync(listOf(song(1), song(2), song(3)), done::add) }
        assertEquals(listOf(1, 2, 3), done)
        assertEquals(opened + 2, library.opened)
        assertEquals(
            setOf(song(1).uri, song(2).uri, song(3).uri),
            index.all().map { it.uri }.toSet(),
        )
        assertEquals(3, thumbnails.files.size)
    }

    @Test
    fun theRowListenerReadsChangedSongsAndRemovesGoneOnes() {
        update(song(9))
        val listener = IndexRowListener(indexer)
        runBlocking { listener.rowsChanged(listOf(song(1), song(2)), listOf(song(9).uri)) }
        assertEquals(setOf(song(1).uri, song(2).uri), index.all().map { it.uri }.toSet())
        runBlocking { listener.rowsChanged(emptyList(), emptyList()) }
        assertEquals(2, index.all().size)
    }

    @Test
    fun theIndexingLibraryReadsAWrittenSongAgainAndNothingElse() {
        val written = song(1)
        val refused = song(2)
        update(written)
        val wrapped = IndexingLibrary(library, indexer)
        library.stamps[written.uri] = FileStamp(999, 9, 9)
        detailsOf = { details().copy(mood = "After write") }
        val batch = { s: Song -> SongResult(s, library.stamps.getValue(s.uri), {}) }
        runBlocking { wrapped.write(listOf(batch(written))) }
        assertEquals("After write", index.get(written.uri)!!.mood)
        library.outcome = WriteResult.REFUSED
        runBlocking { wrapped.write(listOf(batch(refused))) }
        assertNull(index.get(refused.uri))
        assertEquals(1, wrapped.openForReading(written).use { 1 })
    }

    @Test
    fun aSongWhoseCopyWentBackIsReadAgainTooBecauseTheMemoriesAreAtItsNewStamp() {
        val song = song(1)
        update(song)
        val before = library.stamps.getValue(song.uri)
        val after = FileStamp(101, 9, 9)
        for (result in listOf(WriteResult.FAILED, WriteResult.NO_ROOM)) {
            library.stamps[song.uri] = before
            update(song)
            val putBack =
                object : Library by library {
                    override suspend fun write(batch: List<SongResult>): WriteOutcome {
                        library.stamps[song.uri] = after
                        return WriteOutcome(
                            mapOf(song.uri to result),
                            after = mapOf(song.uri to after),
                        )
                    }
                }
            runBlocking {
                IndexingLibrary(putBack, indexer).write(listOf(SongResult(song, before, {})))
            }
            assertEquals("$result", after, index.get(song.uri)!!.stamp)
        }
    }

    @Test
    fun aFailingIndexNeverFailsTheWrite() {
        val song = song(1)
        library.stamps[song.uri] = FileStamp(1, 1, 1)
        detailsOf = { error("index broke") }
        val wrapped = IndexingLibrary(library, indexer)
        val outcome = runBlocking {
            wrapped.write(listOf(SongResult(song, FileStamp(1, 1, 1), {})))
        }
        assertEquals(WriteResult.WRITTEN, outcome.results[song.uri])
    }

    @Test
    fun aScanReportsProgressAndResumesWithoutRereading() {
        val songs = listOf(song(1), song(2), song(3))
        update(songs[0])
        val opened = library.opened
        val seen = mutableListOf<ScanProgress?>()
        val scan = IndexScan({ songs }, { songs }, indexer)
        val result = runBlocking {
            val collector = scan.progress
            assertNull(collector.value)
            val run = scan.run()
            seen += collector.value
            run
        }
        assertEquals(ScanResult.DONE, result)
        assertNull(seen.single())
        assertEquals(opened + 2, library.opened)
        assertEquals(3, index.all().size)
    }

    @Test
    fun theScanPublishesDoneOfTotalWhileItWorks() {
        val songs = listOf(song(1), song(2))
        val seen = mutableListOf<ScanProgress?>()
        lateinit var scan: IndexScan
        detailsOf = {
            seen += scan.progress.value
            details()
        }
        scan = IndexScan({ songs }, { songs }, indexer)
        runBlocking { scan.run() }
        assertEquals(listOf(ScanProgress(0, 2), ScanProgress(1, 2)), seen)
    }

    @Test
    fun aScanWithoutPermissionReadsNothing() {
        val scan = IndexScan({ null }, { error("no songs") }, indexer)
        assertEquals(ScanResult.PERMISSION_MISSING, runBlocking { scan.run() })
        assertEquals(0, library.opened)
    }

    @Test
    fun theNoesOfASongSurviveARenameAndLeavingTheScopeAndGoWithTheSongWhenItIsReallyGone() {
        val song = song(1)
        val real =
            SongIndexer(
                library,
                index,
                thumbnails,
                { library.stamps[it] },
                { dates[it] },
                { origins[it.uri] },
                Dispatchers.Unconfined,
                { detailsOf(it) },
                { coverBytes(it) },
                onGone = goneFollow(context, db),
            )
        assertEquals(IndexResult.INDEXED, runBlocking { real.update(song) })
        val declined = Declined(db)
        val suggestions = suggestionStore(context, db)
        val settled = SettledItems(suggestions, declined, index::get)
        // The file says "Al" for the album; the owner said no to a suggestion for it, and a
        // suggestion for the genre waits.
        declined.decline(song.uri, SuggestionItem.ALBUM, "Other", "Al")
        val first = checkNotNull(library.stamps[song.uri])
        suggestions.put(
            Suggestion(
                song.uri,
                first,
                SuggestionItem.GENRE,
                SuggestionKind.MENDS,
                "Rock",
                "[\"Grunge\"]",
                null,
                true,
            ),
        )
        assertTrue(settled.isThere(song.uri, first, SuggestionItem.ALBUM))

        // Renamed or moved: the media index keeps the id, the file has another name and place
        // and another stamp. The no still holds, and nothing is dropped on the word of the rename.
        val renamed =
            Song(
                song.uri,
                "Music/Moved/",
                "renamed.mp3",
                song.mimeType,
                song.durationMs,
                song.generationAdded,
            )
        val second = FileStamp(first.size, first.dateModified, first.generationModified + 1)
        library.stamps[song.uri] = second
        assertEquals(IndexResult.INDEXED, runBlocking { real.update(renamed) })
        assertEquals("renamed.mp3", checkNotNull(index.get(song.uri)).displayName)
        assertTrue(settled.isThere(song.uri, second, SuggestionItem.ALBUM))
        assertEquals(1, suggestions.all(song.uri).size)

        // It leaves the scope (the file is still there): the row of the index goes, the no and
        // the suggestion stay; back in the scope the no holds again.
        runBlocking { real.sync(emptyList()) }
        assertNull(index.get(song.uri))
        assertTrue(declined.holds(song.uri, SuggestionItem.ALBUM, null))
        assertEquals(1, suggestions.all(song.uri).size)
        assertEquals(IndexResult.INDEXED, runBlocking { real.update(renamed) })
        assertTrue(settled.isThere(song.uri, second, SuggestionItem.ALBUM))

        // Really gone from the media index: the song's noes and suggestions go with it.
        library.stamps.remove(song.uri)
        assertEquals(IndexResult.GONE, runBlocking { real.update(renamed) })
        assertFalse(declined.holds(song.uri, SuggestionItem.ALBUM, null))
        assertEquals(emptyList<Suggestion>(), suggestions.all(song.uri))
    }

    @Test
    fun aSongThatIsLeftOutIsNotReadAndItsRowGoes() = runBlocking {
        val song = song(1)
        assertEquals(IndexResult.INDEXED, indexer.update(song))
        val opened = library.opened
        val guarded =
            SongIndexer(
                library,
                index,
                thumbnails,
                { library.stamps[it] },
                { dates[it] },
                { origins[it.uri] },
                Dispatchers.Unconfined,
                { detailsOf(it) },
                { coverBytes(it) },
                leftOut = { it == song },
            )
        assertEquals(IndexResult.GONE, guarded.update(song))
        assertNull(index.get(song.uri))
        assertEquals(opened, library.opened)
        assertEquals(IndexResult.INDEXED, guarded.update(song(2)))
    }
}
