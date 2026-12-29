package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.Aligned
import ng.tshia.tiggidytaggidy.core.AlignedLine
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.CheckVerdict
import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.flacWithComments
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LrcFile
import ng.tshia.tiggidytaggidy.library.LrcPlacement
import ng.tshia.tiggidytaggidy.library.MediaFiles
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SafetyCopies
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteGuard
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.inspectWithCore
import ng.tshia.tiggidytaggidy.lyrics.CancelHandle
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.minimalFlacBytes
import ng.tshia.tiggidytaggidy.minimalM4aBytes
import ng.tshia.tiggidytaggidy.minimalOggVorbisBytes
import ng.tshia.tiggidytaggidy.minimalOpusBytes
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import ng.tshia.tiggidytaggidy.sineFlacBytes
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The main test of SPEC-suggestions ("Testing Strategy"): in the manual mode every path of the app
 * that writes by itself, over built files of MP3, FLAC (bare, with comments, with audio), M4A, Ogg
 * Vorbis and Opus and an `.lrc` the app owns, leaves the SHA-256, length and time of change of
 * every file as it was, puts no new file beside them, asks for no write access and opens nothing
 * for writing. Each format meets each path: the job (lyrics, the cleaning of names, the extras'
 * tags, cover, tempo, genre and mood), the service (alignment, the genre heard, the check of
 * LRCLIB's lyrics) and the repair at start. For every song the suggestions are asserted, so that
 * "nothing changed" does not mean "nothing to do". The same run in the automatic mode must change
 * the file of every song (the check's song: its `.lrc` or the file), which is what shows that the
 * test sees a write: with the gate left open the manual run changes them too and this test is red.
 */
@RunWith(RobolectricTestRunner::class)
class ManualModeWritesNothingTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val queue = SongQueue(db)
    private val memory = PipelineMemory(db)
    private val music by lazy { File(folder.root, "Music").also { it.mkdirs() } }
    private val picture = png(700)

    @After fun tearDown() = db.close()

    private fun png(side: Int): ByteArray =
        byteArrayOf(-119, 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10) +
            byteArrayOf(0, 0, 0, 13) +
            "IHDR".toByteArray() +
            byteArrayOf(0, 0, (side shr 8).toByte(), side.toByte()) +
            byteArrayOf(0, 0, (side shr 8).toByte(), side.toByte()) +
            byteArrayOf(8, 2, 0, 0, 0, 0)

    /** The songs of the test: id, file name and the bytes of the file built for it. */
    private val built =
        listOf(
            Triple(1, "mp3-lyrics-and-tags.mp3", silentMp3Bytes()),
            Triple(2, "flac-only-extras.flac", minimalFlacBytes()),
            Triple(
                3,
                "flac-junk-name.flac",
                flacWithComments("TITLE" to "Song (Official Video)", "ARTIST" to "Band - Topic"),
            ),
            Triple(4, "flac-waits-for-alignment.flac", sineFlacBytes(3)),
            Triple(5, "mp3-lyrics-to-check.mp3", silentMp3Bytes()),
            Triple(6, "flac-genre-to-hear.flac", sineFlacBytes(3)),
            // M4A, Ogg Vorbis and Opus: one song for each place of the app that writes by itself.
            Triple(7, "m4a-lyrics-and-tags.m4a", minimalM4aBytes()),
            Triple(8, "ogg-lyrics-and-tags.ogg", minimalOggVorbisBytes()),
            Triple(9, "opus-lyrics-and-tags.opus", minimalOpusBytes()),
            Triple(10, "m4a-waits-for-alignment.m4a", minimalM4aBytes()),
            Triple(11, "ogg-waits-for-alignment.ogg", minimalOggVorbisBytes()),
            Triple(12, "opus-waits-for-alignment.opus", minimalOpusBytes()),
            Triple(13, "m4a-lyrics-to-check.m4a", minimalM4aBytes()),
            Triple(14, "ogg-lyrics-to-check.ogg", minimalOggVorbisBytes()),
            Triple(15, "opus-lyrics-to-check.opus", minimalOpusBytes()),
            Triple(16, "m4a-genre-to-hear.m4a", minimalM4aBytes()),
            Triple(17, "ogg-genre-to-hear.ogg", minimalOggVorbisBytes()),
            Triple(18, "opus-genre-to-hear.opus", minimalOpusBytes()),
        )
    private val lrcName = "mp3-lyrics-and-tags.lrc"

    /** The songs of each place: the job, the alignment, the check of LRCLIB's text, the hearing. */
    private val jobIds = listOf(1, 2, 3, 7, 8, 9)
    private val alignIds = listOf(4, 10, 11, 12)
    private val checkIds = listOf(5, 13, 14, 15)
    private val hearIds = listOf(6, 16, 17, 18)

    /** How often the app asked for write access or opened a file for writing. */
    private var writeAccessAsked = 0
    private var openedForWriting = 0

    private fun uri(id: Int): Uri = Uri.parse("content://media/external/audio/media/$id")

    private fun song(id: Int) =
        Song(uri(id), "Music/", built.first { it.first == id }.second, "", 1, id.toLong())

    /**
     * The media store over real files: the stamps move with the bytes, an `.lrc` is a file beside.
     */
    private inner class FolderFiles : MediaFiles {
        override fun stamp(uri: Uri): FileStamp? =
            file(uri)?.takeIf { it.exists() }?.let { FileStamp(it.length(), it.lastModified(), 1) }

        private fun file(uri: Uri) =
            built.firstOrNull { uri(it.first) == uri }?.let { File(music, it.second) }

        override fun canSee() = true

        override fun openRead(uri: Uri): ParcelFileDescriptor =
            ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)

        override fun requestWriteAccess(uris: List<Uri>) {
            writeAccessAsked++
        }

        override fun hasWriteGrant(uris: List<Uri>): Set<Uri> = uris.toSet()

        override fun openWrite(uri: Uri): ParcelFileDescriptor? {
            openedForWriting++
            return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_WRITE)
        }

        override fun findLrc(placement: LrcPlacement): LrcFile? =
            File(music, placement.displayName)
                .takeIf { it.exists() }
                ?.let {
                    LrcFile(
                        Uri.parse("content://media/external/file/${it.name}"),
                        ownedByApp = true,
                    )
                }

        override fun createLrc(placement: LrcPlacement, text: String): Uri? {
            File(music, placement.displayName).writeText(text)
            return Uri.parse("content://media/external/file/${placement.displayName}")
        }

        override fun updateLrc(uri: Uri, text: String) {
            File(music, uri.lastPathSegment!!).writeText(text)
        }

        override fun readLrc(uri: Uri): String? = File(music, uri.lastPathSegment!!).readText()
    }

    private val files = FolderFiles()
    private val guard by lazy {
        WriteGuard(
            SafetyCopies(File(folder.root, "safety")) { Long.MAX_VALUE },
            SafetyRows(db),
            ::inspectWithCore,
        )
    }
    private val inner by lazy { MediaLibrary(files, { _, _ -> }, guard, settle = {}) }

    /** The checksum of the bytes, and the stamp (length and time of the last change) with it. */
    private fun sha(file: File) =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") {
            "%02x".format(it)
        } + " ${file.length()} ${file.lastModified()}"

    /** Every file under the music folder with its checksum, and the folder's own files. */
    private fun snapshot(): Map<String, String> =
        folder.root
            .walkTopDown()
            .filter { it.isFile && "safety" !in it.path && "suggestions" !in it.path }
            .associate { it.relativeTo(folder.root).path to sha(it) }

    private val lines = listOf(TimedLine(1_000u, "one"), TimedLine(2_500u, "two"))
    private val extras =
        object : SongExtras {
            override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?) =
                PendingExtras {
                    ExtrasFound.Write(
                        BasicTags("Song", "Band", "Album", 1999u.toUShort(), 3u, "Band", 1u),
                        picture,
                        null,
                        emptyList(),
                        bpm = 128u,
                        genres = listOf("Hardstyle"),
                        moods = listOf("energetic"),
                        trackGain = TrackGain(-650, 988_553u),
                    )
                }

            override fun written(
                song: Song,
                before: FileStamp,
                after: FileStamp?,
                found: ExtrasFound.Write?,
            ) = Unit
        }

    private fun setUp() {
        music.mkdirs()
        for ((id, name, bytes) in built) File(music, name).writeBytes(bytes)
        File(music, lrcName).writeText("[00:00.50]old\n")
        queue.enqueue("external_primary", built.map { song(it.first) }, 10)
    }

    private fun runEverything(mode: WriteMode, suggestions: Suggestions) {
        val self =
            GatedLibrary(inner, { mode }, SuggestionPlans(suggestions, Declined(db)) { null })
        val pipeline =
            Pipeline(
                self,
                { _, _, _, _, _ -> LookupResult.Answer(Found.Synced(lines)) },
                memory,
                today = { 20_000 },
                extras = extras,
                cleaning = NameCleaning({ BarItem.entries.toSet() }),
            )
        runBlocking {
            // The job: lyrics and tags and cover and tempo and genre, the cleaning of names.
            for (id in jobIds) pipeline.process(song(id))
        }
        // The service: song 4 waits for its alignment, song 5 for its check, song 6 to be heard.
        for (id in alignIds) {
            memory.remember(uri(id), files.stamp(uri(id))!!, Memory.Waiting("one\ntwo"))
        }
        for (id in checkIds) memory.rememberCheck(uri(id), files.stamp(uri(id))!!, lines)
        val hearing =
            GenreHearing(
                { hearIds.map { SongToHear(song(it), files.stamp(uri(it))!!, Origin.NEW) } },
                { true },
                GenreMoodMemory(db),
                { "model" },
                { _, _ -> listOf("Hardstyle") },
            )
        val loop =
            AlignmentLoop(
                self,
                memory,
                { _, _, _, _, _ ->
                    Aligned(
                        listOf(AlignedLine("one", 1_000u, 0.9), AlignedLine("two", 2_500u, 0.9)),
                        0.9f,
                    )
                },
                { true },
                object : AlignmentNotice {
                    override fun aligning(title: String, n: Int, m: Int, uri: String) = Unit

                    override fun hearing(title: String, n: Int, m: Int, uri: String) = Unit

                    override fun progress(done: Int, total: Int) = Unit

                    override fun modelProblem(reason: String) = Unit

                    override fun batteryLow(waiting: Int) = Unit

                    override fun clear() = Unit
                },
                CancelHandle(),
                { 20_000 },
                decide = { _, _ -> CheckVerdict.Replace(listOf(TimedLine(9_000u, "different"))) },
                genre = hearing,
            )
        runBlocking {
            loop.run()
            // The repair at start: with no interrupted write it leaves every file as it is.
            guard.restoreInterrupted(files)
        }
    }

    /**
     * What each place found for each song: the job everything it was given, the service one item.
     */
    private val expectedFound: Map<Int, Set<SuggestionItem>> = built.associate { (id, _, _) ->
        id to
            when (id) {
                in jobIds -> SuggestionItem.entries.toSet()
                in alignIds,
                in checkIds -> setOf(SuggestionItem.LYRICS)
                else -> setOf(SuggestionItem.GENRE)
            }
    }

    private fun foundFor(suggestions: Suggestions): Map<Int, Set<SuggestionItem>> =
        built.associate { (id, _, _) ->
            id to suggestions.of(uri(id), files.stamp(uri(id))!!).map { it.item }.toSet()
        }

    @Test
    fun inTheManualModeNoByteOfAnySongOrLrcChangesAndNoFileIsAdded() {
        setUp()
        val before = snapshot()
        val suggestions = Suggestions(db, File(folder.root, "suggestions"))
        runEverything(WriteMode.MANUAL, suggestions)
        assertEquals(before, snapshot())
        assertEquals("write access asked", 0, writeAccessAsked)
        assertEquals("files opened for writing", 0, openedForWriting)
        // Work was done and kept, so that "nothing changed" is not just "nothing to do".
        assertEquals(expectedFound, foundFor(suggestions))
    }

    @Test
    fun theSameRunInTheAutomaticModeDoesChangeEveryFileSoTheTestSeesAWrite() {
        setUp()
        val before = snapshot()
        runEverything(WriteMode.AUTOMATIC, Suggestions(db, File(folder.root, "suggestions")))
        val after = snapshot()
        val changed = after.filter { (name, sha) -> before[name] != sha }.keys
        for ((id, name, _) in built) {
            val stem = name.substringBeforeLast('.')
            assertTrue(
                "$name: neither the file nor an .lrc beside it changed",
                "Music/$name" in changed || "Music/$stem.lrc" in changed,
            )
            if (id !in checkIds) assertTrue("$name changed", "Music/$name" in changed)
        }
        assertTrue("some file was opened for writing", openedForWriting > 0)
    }
}
