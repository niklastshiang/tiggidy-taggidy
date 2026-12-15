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
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteGuard
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.inspectWithCore
import ng.tshia.tiggidytaggidy.lyrics.CancelHandle
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.minimalFlacBytes
import ng.tshia.tiggidytaggidy.silentMp3Bytes
import ng.tshia.tiggidytaggidy.sineFlacBytes
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The main test of SPEC-suggestions ("Testing Strategy"): in the manual mode every path of the app
 * that writes by itself, over built files of the formats the test fixtures can make (MP3, FLAC,
 * FLAC with comments, a FLAC with audio) and an `.lrc` the app owns, leaves the SHA-256 of every
 * file as it was and puts no new file beside them. The paths: the job (lyrics, the cleaning of
 * names, the extras' tags, cover, tempo, genre and mood), the service (alignment, the genre heard,
 * the check of LRCLIB's lyrics) and the repair at start. The same run in the automatic mode must
 * change the files, which is what shows that the test sees a write; with the gate left open the
 * manual run changes them too and this test is red.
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
        )
    private val lrcName = "mp3-lyrics-and-tags.lrc"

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

        override fun requestWriteAccess(uris: List<Uri>) = Unit

        override fun openWrite(uri: Uri): ParcelFileDescriptor? =
            ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_WRITE)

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
    private val inner by lazy { MediaLibrary(files, { _, _ -> }, guard, settle = {}, pause = {}) }

    private fun sha(file: File) =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") {
            "%02x".format(it)
        }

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
                        BasicTags("Song", "Band", "Album", 1999u.toUShort(), 3u),
                        picture,
                        null,
                        emptyList(),
                        bpm = 128u,
                        genres = listOf("Hardstyle"),
                        moods = listOf("energetic"),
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
                { _, _, _, _ -> LookupResult.Answer(Found.Synced(lines)) },
                memory,
                today = { 20_000 },
                extras = extras,
                cleaning = NameCleaning({ BarItem.entries.toSet() }),
            )
        runBlocking {
            // The job: lyrics and tags and cover and tempo and genre, the cleaning of names.
            for (id in 1..3) pipeline.process(song(id))
        }
        // The service: song 4 waits for its alignment, song 5 for its check, song 6 to be heard.
        val stamp4 = files.stamp(uri(4))!!
        val stamp5 = files.stamp(uri(5))!!
        val stamp6 = files.stamp(uri(6))!!
        memory.remember(uri(4), stamp4, Memory.Waiting("one\ntwo"))
        memory.rememberCheck(uri(5), stamp5, lines)
        val hearing =
            GenreHearing(
                { listOf(SongToHear(song(6), stamp6, Origin.NEW)) },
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

    @Test
    fun inTheManualModeNoByteOfAnySongOrLrcChangesAndNoFileIsAdded() {
        setUp()
        val before = snapshot()
        val suggestions = Suggestions(db, File(folder.root, "suggestions"))
        runEverything(WriteMode.MANUAL, suggestions)
        assertEquals(before, snapshot())
        // Work was done and kept: every song that had something to say has its suggestions.
        for (id in listOf(1, 2, 3, 4, 5, 6)) {
            val stamp = files.stamp(uri(id))!!
            assertTrue("song $id has suggestions", suggestions.of(uri(id), stamp).isNotEmpty())
        }
    }

    @Test
    fun theSameRunInTheAutomaticModeDoesChangeTheFilesSoTheTestSeesAWrite() {
        setUp()
        val before = snapshot()
        runEverything(WriteMode.AUTOMATIC, Suggestions(db, File(folder.root, "suggestions")))
        val after = snapshot()
        val changed = before.filter { (name, sha) -> after[name] != sha }.keys
        assertNotEquals(emptySet<String>(), changed)
        for ((id, name, _) in built.filter { it.first in 1..4 || it.first == 6 }) {
            assertTrue("$name changed", "Music/$name" in changed)
        }
    }
}
