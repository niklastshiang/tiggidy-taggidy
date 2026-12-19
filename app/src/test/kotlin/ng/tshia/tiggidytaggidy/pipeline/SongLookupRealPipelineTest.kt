package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.GenreLookup
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LrcFile
import ng.tshia.tiggidytaggidy.library.LrcPlacement
import ng.tshia.tiggidytaggidy.library.MediaFiles
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.NewNames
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
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.silentMp3Bytes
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
 * "Look for suggestions" (SPEC-suggestions 17) over the REAL `Pipeline` and the real gate, a built
 * MP3 and the real stores; only the services (LRCLIB, the tags and cover the step finds) are
 * scripted. The main test of the owner's lookup, in the manner of `ManualModeWritesNothingTest`: in
 * the manual mode no byte, no file and no write access, and what was found waits as suggestions; in
 * the automatic mode the file is written (which shows that the first test sees a write). With the
 * gate left open on purpose the manual test is red.
 */
@RunWith(RobolectricTestRunner::class)
class SongLookupRealPipelineTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val queue = SongQueue(db)
    private val music by lazy { File(folder.root, "Music").also { it.mkdirs() } }
    private val name = "lookup.mp3"
    private val uri: Uri = TestRows.uri(1)
    private val song = Song(uri, "Music/", name, "", 1, 1)
    private var writeAccessAsked = 0
    private var openedForWriting = 0

    @After fun tearDown() = db.close()

    private inner class FolderFiles : MediaFiles {
        private fun file() = File(music, name)

        override fun stamp(uri: Uri): FileStamp? =
            file().takeIf { it.exists() }?.let { FileStamp(it.length(), it.lastModified(), 1) }

        override fun canSee() = true

        override fun openRead(uri: Uri): ParcelFileDescriptor =
            ParcelFileDescriptor.open(file(), ParcelFileDescriptor.MODE_READ_ONLY)

        override fun requestWriteAccess(uris: List<Uri>) {
            writeAccessAsked++
        }

        override fun hasWriteGrant(uris: List<Uri>): Set<Uri> = uris.toSet()

        override fun openWrite(uri: Uri): ParcelFileDescriptor? {
            openedForWriting++
            return ParcelFileDescriptor.open(file(), ParcelFileDescriptor.MODE_READ_WRITE)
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
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val index = SongIndex(db)

    private val extras =
        object : SongExtras {
            override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?) =
                PendingExtras {
                    ExtrasFound.Write(
                        BasicTags("Song", "Band", "Album", 1999u.toUShort(), 3u),
                        null,
                        null,
                        emptyList(),
                    )
                }

            override fun written(
                song: Song,
                before: FileStamp,
                after: FileStamp?,
                found: ExtrasFound.Write?,
            ) = Unit
        }

    /** The row the index holds: the file as it is now, as `IndexingLibrary` keeps it. */
    private fun rowNow(): IndexedSong =
        TestRows.complete(1).copy(stamp = files.stamp(uri)!!, displayName = name)

    private fun lookup(mode: () -> WriteMode): SongLookup {
        val memory = PipelineMemory(db)
        val self = GatedLibrary(inner, mode, SuggestionPlans(suggestions, Declined(db)) { null })
        val pipeline =
            Pipeline(
                self,
                { _, _, _, _, _ ->
                    LookupResult.Answer(Found.Synced(listOf(TimedLine(1_000u, "one"))))
                },
                memory,
                today = { 20_000 },
                extras = extras,
                cleaning = NameCleaning({ BarItem.entries.toSet() }),
            )
        val differs =
            TagDiffers(
                IdentityMemory(db),
                suggestions,
                Declined(db),
                GenreMoodMemory(db),
                index::get,
            ) {
                index.all()
            }
        return SongLookup(
            parts = {
                LookupParts(pipeline, ServiceBreaker(), LyricsLater()) { _, _ ->
                    GenreLookup.Answer(emptyList())
                }
            },
            pipeline = memory,
            identities = IdentityMemory(db),
            covers = CoverMemory(db),
            genres = GenreMoodMemory(db),
            suggestions = suggestions,
            indexed = { if (files.stamp(it) == null) null else rowNow() },
            genreWanted = { false },
            judge = { differs.sync(it) },
            exclusively = { work -> work() },
        )
    }

    private fun setUp() {
        File(music, name).writeBytes(silentMp3Bytes())
        index.put(rowNow())
        queue.enqueue("external_primary", listOf(song), 10)
    }

    private fun sha(file: File) =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") {
            "%02x".format(it)
        } + " ${file.length()} ${file.lastModified()}"

    private fun snapshot(): Map<String, String> =
        folder.root
            .walkTopDown()
            .filter { it.isFile && "safety" !in it.path && "suggestions" !in it.path }
            .associate { it.relativeTo(folder.root).path to sha(it) }

    @Test
    fun inTheManualModeTheLookupWritesNoByteAndNoFileAndWhatItFindsWaitsAsSuggestions() {
        setUp()
        val before = snapshot()
        val stamp = files.stamp(uri)!!
        val result = runBlocking { lookup { WriteMode.MANUAL }.lookUp(song) }
        assertEquals(before, snapshot())
        assertEquals("write access asked", 0, writeAccessAsked)
        assertEquals("files opened for writing", 0, openedForWriting)
        assertEquals(stamp, files.stamp(uri))
        // Work was done and kept: "nothing changed" is not "nothing to do".
        val items = suggestions.of(uri, stamp).map { it.item }.toSet()
        assertTrue("lyrics wait: $items", SuggestionItem.LYRICS in items)
        assertTrue(
            "the tags wait: $items",
            SuggestionItem.NAME in items || SuggestionItem.ALBUM in items,
        )
        assertTrue(
            result.toString(),
            result is LookedUp.Found && !result.written && result.suggested > 0,
        )
    }

    @Test
    fun theSameLookupInTheAutomaticModeDoesWriteTheFileSoTheTestSeesAWrite() {
        setUp()
        val before = snapshot()
        val result = runBlocking { lookup { WriteMode.AUTOMATIC }.lookUp(song) }
        val changed = snapshot().filter { (name, sha) -> before[name] != sha }.keys
        assertTrue("the file or an .lrc beside it changed: $changed", changed.isNotEmpty())
        assertTrue("opened for writing", openedForWriting > 0)
        assertTrue(result.toString(), result is LookedUp.Found && result.written)
        // What the job would write is in the file: nothing of it is left waiting beside it.
        assertTrue(
            suggestions.of(uri, files.stamp(uri)!!).none { it.item == SuggestionItem.LYRICS },
        )
    }
}
