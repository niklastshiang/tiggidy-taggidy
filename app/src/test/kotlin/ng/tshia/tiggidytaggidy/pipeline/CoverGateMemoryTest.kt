package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Choice
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.Picture
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.cover.AlbumSongs
import ng.tshia.tiggidytaggidy.cover.BeforeCovers
import ng.tshia.tiggidytaggidy.cover.CoverArchive
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.cover.Coverer
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.DoneFor
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.Identifier
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.SearchResult
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.settings.CoverSwitches
import ng.tshia.tiggidytaggidy.shell.settings.onAtFirst
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The cover gate of SPEC-says-what-it-does 19 and 24: what `due`, `read`, `wanted` and the album
 * requeue do for each pair of the two cover switches, each kind of song and each memory. The
 * expected answers are written out here from the rule ("a song with a cover is the improve
 * switch's, one without the fill switch's"), not taken from `CoverSwitches.wants`. The reader of
 * the file's cover is a fake that answers what the real one does (`coverOf` catches and answers
 * null; bytes that are no picture are bytes).
 */
@RunWith(RobolectricTestRunner::class)
class CoverGateMemoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val dbName = "gate-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var covers: CoverMemory
    private lateinit var folder: File
    private val index = mutableMapOf<Uri, IndexedSong>()
    private val requeued = mutableListOf<Uri>()
    private var switches = CoverSwitches(fill = true, improve = true)
    private var bar = BarItem.entries.filter { it.onAtFirst }.toSet()
    private val readCovers = mutableListOf<Int>()
    private var fileCover: ByteArray? = null

    private fun png(side: Int) =
        ByteArrayOutputStream()
            .also {
                ImageIO.write(BufferedImage(side, side, BufferedImage.TYPE_INT_RGB), "png", it)
            }
            .toByteArray()

    private val archive =
        object : CoverArchive {
            override fun front(groupId: String, releaseId: String) = FrontResult.NoneThere

            override fun small(groupId: String) = FrontResult.NoneThere
        }

    /** A song as the index holds it ([row]) and as the file is ([file]); they may disagree. */
    private class Kind(val name: String, val row: CoverInfo?, val file: ByteArray?)

    private val kinds by lazy {
        listOf(
            Kind("no cover", null, null),
            Kind("small cover", CoverInfo(300u, 300u, "image/jpeg"), png(300)),
            Kind("good cover", CoverInfo(700u, 700u, "image/png"), png(700)),
            Kind("too large cover", CoverInfo(2000u, 2000u, "image/png"), png(1300)),
            // The file holds bytes that no decoder reads; the index may know nothing of them.
            Kind("cover that does not decode", null, byteArrayOf(1, 2, 3)),
            // A back cover alone: the index sees a cover, the reader of the cover to replace none.
            Kind("back cover alone", CoverInfo(600u, 600u, "image/jpeg"), null),
        )
    }

    private enum class Memory {
        NEW,
        NONE_FOUND,
        DONE,
    }

    private val song =
        Song(Uri.parse("content://media/external/audio/media/1"), "Download/", "a.mp3", "", 1, 1)
    private val stamp = TestRows.stamp

    @Before
    fun open() {
        db = QueueDatabase(context, dbName)
        covers = CoverMemory(db)
        folder = File(context.filesDir, "gate-${System.nanoTime()}")
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(dbName)
        folder.deleteRecursively()
    }

    private fun extras() =
        TagsAndCover(
            identifier =
                Identifier(
                    search = { _, _ -> SearchResult.Answer(Choice.NotFound) },
                    memory = IdentityMemory(db),
                    today = { 20_000 },
                    lookUp = { null },
                ),
            identities = IdentityMemory(db),
            coverer =
                Coverer(
                    archive,
                    covers,
                    BeforeCovers(folder),
                    readCover = { null },
                    minSide = { 600u },
                    maxSide = { null },
                    today = { 20_000 },
                ),
            covers = covers,
            coversFound = CoversFound(db, File(folder, "found")),
            quality = QualityMemory(db),
            genres = GenreMoodMemory(db),
            albumSongs = AlbumSongs({ index.values.toList() }) { _, _ -> null },
            indexed = { index[it] },
            allIndexed = { index.values.toList() },
            requeue = { requeued += it },
            bar = { bar },
            minSide = { 600u },
            coverSwitches = { switches },
            readDetails = { complete() },
            readCover = { fd ->
                readCovers += fd
                fileCover
            },
            emptyFields = { emptyList() },
            pictureOf = { Picture(1200u, 1200u, 4u) },
            fingerprintOf = { "AQAA" },
        )

    private fun complete(): SongDetails =
        SongDetails(
            tags = SongTags("Song", "Band", "LP", null, 200_000u, LyricsState(null, null, false)),
            albumArtist = null,
            year = 1990u,
            trackNumber = 3u,
            genre = "Shoegaze",
            mood = null,
            bpm = null,
            cover = null,
            explicit = false,
            file = FileFacts(Codec.MP3, 320u, 44_100u, null, 2u),
        )

    private fun seed(memory: Memory) {
        when (memory) {
            Memory.NEW -> Unit
            Memory.NONE_FOUND ->
                covers.remember(song.uri, stamp, CoverRecalled.NoneFound(1u, 1_000))
            Memory.DONE ->
                covers.remember(song.uri, stamp, CoverRecalled.Done(null), DoneFor(600u, null))
        }
    }

    private fun row(kind: Kind) = TestRows.complete(1).copy(cover = kind.row)

    /** What the rule says: does the memory ask, and does the pair of switches want this cover. */
    private fun asks(memory: Memory) = memory != Memory.DONE

    private fun wants(pair: CoverSwitches, hasCover: Boolean) =
        if (hasCover) pair.improve else pair.fill

    @Test
    fun everyCombinationOfSwitchesSongAndMemory() {
        val pairs =
            listOf(true, false).flatMap { fill ->
                listOf(true, false).map { CoverSwitches(fill, it) }
            }
        var cases = 0
        for (pair in pairs) {
            for (kind in kinds) {
                for (memory in Memory.entries) {
                    val label = "$pair / ${kind.name} / $memory"
                    switches = pair
                    index.clear()
                    index[song.uri] = row(kind)
                    fileCover = kind.file
                    covers.forget(song.uri)
                    seed(memory)
                    val before = covers.recall(song.uri, stamp)
                    val extras = extras()
                    // due(): the index's row decides which switch is asked.
                    val due = extras.due().contains(song.uri)
                    assertEquals("due: $label", asks(memory) && wants(pair, kind.row != null), due)
                    // read(): the file's own answer decides, not the row's.
                    readCovers.clear()
                    val read = extras.read(song, stamp, -1, null)
                    assertEquals(
                        "read: $label",
                        asks(memory) && wants(pair, kind.file != null),
                        read != null,
                    )
                    // Nothing is remembered by looking; a song the switches do not want keeps its
                    // memory.
                    assertEquals("memory: $label", before, covers.recall(song.uri, stamp))
                    // The file is opened for its cover only when the memory asks and a switch is
                    // on.
                    assertEquals(
                        "the cover is read: $label",
                        asks(memory) && (pair.fill || pair.improve),
                        readCovers.isNotEmpty(),
                    )
                    // With nothing but the cover on the bar, the job has work only if a switch is
                    // on.
                    bar = setOf(BarItem.COVER)
                    assertEquals("wanted: $label", pair.fill || pair.improve, extras.wanted())
                    bar = BarItem.entries.filter { it.onAtFirst }.toSet()
                    cases++
                }
            }
        }
        assertEquals(4 * 6 * 3, cases)
    }

    @Test
    fun noMemoryWhileGatedAndDueWhenOn() {
        // SPEC-says-what-it-does 24, CLAUDE.md "Work left": a song examined while a switch was off
        // has no memory, and is due the moment the switch goes on.
        val bare = kinds.first { it.name == "no cover" }
        index[song.uri] = row(bare)
        fileCover = bare.file
        switches = CoverSwitches(fill = false, improve = true)
        val extras = extras()
        assertTrue(extras.due().isEmpty())
        assertNull(extras.read(song, stamp, -1, null))
        assertEquals(CoverRecalled.New, covers.recall(song.uri, stamp))
        switches = CoverSwitches(fill = true, improve = true)
        assertEquals(listOf(song.uri), extras.due())
        assertNotNull(extras.read(song, stamp, -1, null))
        // And the other way round: a good cover with improve off, then on.
        val small = kinds.first { it.name == "small cover" }
        index[song.uri] = row(small)
        fileCover = small.file
        switches = CoverSwitches(fill = true, improve = false)
        assertTrue(extras.due().isEmpty())
        assertNull(extras.read(song, stamp, -1, null))
        assertEquals(CoverRecalled.New, covers.recall(song.uri, stamp))
        switches = CoverSwitches(fill = true, improve = true)
        assertEquals(listOf(song.uri), extras.due())
    }

    @Test
    fun coverWriteLeavesSwitchesAlone() {
        // SPEC-says-what-it-does 23 (CLAUDE.md "Triggers"): the job's own cover write is no change
        // of the owner's switches; a listener on the settings sees nothing, and no song is
        // improved in the same run by the switch the fill write was made under.
        val settings = ng.tshia.tiggidytaggidy.shell.settings.settingsStore(context)
        settings.coverFill = true
        settings.coverImprove = false
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val before = prefs.all.toMap()
        val touched = mutableListOf<String?>()
        val listener =
            android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                touched += key
            }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        switches = settings.coverSwitches
        val bare = kinds.first { it.name == "no cover" }
        index[song.uri] = row(bare)
        fileCover = bare.file
        val extras = extras()
        assertEquals(listOf(song.uri), extras.due())
        extras.written(
            song,
            stamp,
            TestRows.stamp.copy(size = 7),
            ExtrasFound.Write(null, png(700), null, emptyList()),
        )
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        assertEquals(emptyList<String?>(), touched)
        assertEquals(before, prefs.all.toMap())
        assertEquals(CoverSwitches(fill = true, improve = false), settings.coverSwitches)
    }

    @Test
    fun aFillWriteIsNotImprovedInTheSameRun() {
        // After a fill write the memory of the new file says done: improve does not take the cover
        // that was just written, though improve is on.
        switches = CoverSwitches(fill = true, improve = true)
        val after = TestRows.stamp.copy(size = 7)
        val bare = kinds.first { it.name == "no cover" }
        index[song.uri] = row(bare)
        fileCover = bare.file
        val extras = extras()
        extras.written(song, stamp, after, ExtrasFound.Write(null, png(700), null, emptyList()))
        assertEquals(CoverRecalled.Done(null), covers.recall(song.uri, after))
        index[song.uri] =
            TestRows.complete(1).copy(stamp = after, cover = CoverInfo(700u, 700u, "image/png"))
        fileCover = png(700)
        assertTrue(extras.due().isEmpty())
        assertNull(extras.read(song, after, -1, null))
    }

    @Test
    fun theAlbumRequeueQueuesOnlySongsTheSwitchesWant() {
        val bare = TestRows.complete(2).copy(cover = null)
        val small = TestRows.complete(3).copy(cover = CoverInfo(300u, 300u, "image/jpeg"))
        val good = TestRows.complete(4)
        for (row in listOf(bare, small, good)) {
            index[row.uri] = row
            covers.remember(row.uri, row.stamp, CoverRecalled.NoneFound(1u, 20_000))
        }
        val album = listOf(bare.uri, small.uri, good.uri)
        val expected =
            mapOf(
                CoverSwitches(true, true) to listOf(bare.uri, small.uri),
                CoverSwitches(true, false) to listOf(bare.uri),
                CoverSwitches(false, true) to listOf(small.uri),
                CoverSwitches(false, false) to emptyList(),
            )
        for ((pair, queued) in expected) {
            switches = pair
            requeued.clear()
            for (row in listOf(bare, small)) {
                covers.remember(row.uri, row.stamp, CoverRecalled.NoneFound(1u, 20_000))
            }
            val write = ExtrasFound.Write(null, png(700), null, album)
            extras().written(song, stamp, null, write)
            assertEquals("requeued with $pair", queued, requeued)
            // A song left out keeps its memory: nothing is forgotten on the word of a switch.
            for (row in listOf(bare, small)) {
                val forgotten = covers.recall(row.uri, row.stamp) == CoverRecalled.New
                assertEquals("$pair forgot ${row.uri}", row.uri in queued, forgotten)
            }
        }
    }
}
