package ng.tshia.tiggidytaggidy.debug

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import ng.tshia.tiggidytaggidy.core.Aligned
import ng.tshia.tiggidytaggidy.core.AlignedLine
import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.LyricsException
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.lyrics.CancelHandle
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Answers the media store query of [MediaStoreSongOpener] and opens one file. */
class FakeMediaProvider : ContentProvider() {
    var selectionArgs: List<String>? = null
    var file: File? = null
    var found = true

    override fun onCreate() = true

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        args: Array<String>?,
        sortOrder: String?,
    ): Cursor {
        selectionArgs = args?.toList()
        return MatrixCursor(arrayOf("_id")).apply { if (found) addRow(arrayOf<Any>(42L)) }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?) = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<String>?,
    ) = 0
}

private val TAGS =
    SongTags(
        "Title",
        "Artist",
        "Album",
        "Album Artist",
        180_400uL,
        LyricsState(synced = null, plain = null, instrumental = false),
    )

private const val LRC = "[00:01.00]one\n[00:05.50]two\n[Chorus]\n\n[00:09.00]three\n"

@RunWith(RobolectricTestRunner::class)
class LyricsDebugTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val filesDir = File(app.filesDir, "lyrics-test")
    private val songFile = File(app.cacheDir, "song.mp3")
    private val log = mutableListOf<String>()
    private var tags = { _: Int -> TAGS }
    private var result: LookupResult =
        LookupResult.Answer(Found.Synced(listOf(TimedLine(1000u, "one"), TimedLine(5500u, "two"))))
    private var queries = mutableListOf<List<Any?>>()
    private val albumArtists = mutableListOf<String?>()
    private var align:
        (String, String, CancelHandle, ng.tshia.tiggidytaggidy.core.Progress) -> Aligned =
        { _, _, _, progress ->
            progress.step(1u, 2u)
            progress.step(2u, 2u)
            ALIGNED
        }
    private var clock = 0L
    private var opens = true
    private var status: String? = "VmHWM:\t 2048000 kB\n"
    private val running = RunningAlign()

    @Before
    fun setUp() {
        filesDir.deleteRecursively()
        songFile.writeText("x")
        clock = 0
    }

    @After
    fun tearDown() {
        filesDir.deleteRecursively()
    }

    private fun controller() =
        LyricsDebugController(
            filesDir,
            {
                if (opens) ParcelFileDescriptor.open(songFile, ParcelFileDescriptor.MODE_READ_ONLY)
                else null
            },
            LyricsDebugHooks(
                readTags = { tags(it) },
                lookup = { title, artist, album, ms, albumArtist ->
                    queries += listOf(title, artist, album, ms)
                    albumArtists += albumArtist
                    clock += 250
                    result
                },
                align = { _, hint, text, dir, progress, cancel ->
                    queries += listOf(hint, text, dir)
                    clock += 1500
                    align(text, dir, cancel, progress)
                },
                status = { status },
                nowMs = { clock },
            ),
            running,
            { log += it },
        )

    @Test
    fun parsesActions() {
        assertEquals(LyricsAction.LOOKUP, parseLyricsAction("lookup"))
        assertEquals(LyricsAction.ALIGN, parseLyricsAction("align"))
        assertEquals(LyricsAction.CANCEL, parseLyricsAction("cancel"))
        assertNull(parseLyricsAction("nope"))
        assertNull(parseLyricsAction(null))
        assertEquals("lookup|align|cancel", LYRICS_ACTION_USAGE)
    }

    @Test
    fun lookupLogsQueryResultAndWritesTheLrc() {
        val lines = controller().perform(LyricsAction.LOOKUP, "a.mp3")
        assertEquals(lines, log)
        assertEquals(
            "action=lookup song=a.mp3 query title=\"Title\" artist=\"Artist\" album=\"Album\" seconds=180",
            lines[0],
        )
        assertEquals(listOf("Title", "Artist", "Album", 180_400L), queries[0])
        assertEquals(listOf<String?>("Album Artist"), albumArtists)
        assertEquals("action=lookup song=a.mp3 result=synced lines=2 took_ms=250", lines[1])
        assertEquals("action=lookup first_line 1=[00:01.00]one", lines[2])
        assertEquals("action=lookup first_line 2=[00:05.50]two", lines[3])
        assertTrue(lines[4].startsWith("action=lookup song=a.mp3 wrote="))
        assertEquals(
            "[00:01.00]one\n[00:05.50]two\n",
            lyricsTextFile(filesDir, "a.mp3").readText(),
        )
    }

    @Test
    fun lookupOfPlainTextWritesIt() {
        result = LookupResult.Answer(Found.Plain("la\n\nlu\nli"))
        val lines = controller().perform(LyricsAction.LOOKUP, "a/b.mp3")
        assertTrue(lines[1], lines[1].contains("result=plain lines=4"))
        assertEquals("la\n\nlu\nli", lyricsTextFile(filesDir, "a/b.mp3").readText())
        assertEquals("a_b.mp3.txt", lyricsTextFile(filesDir, "a/b.mp3").name)
    }

    @Test
    fun lookupWithoutTextDeletesAnOldFileAndNamesTheKind() {
        val file =
            lyricsTextFile(filesDir, "a.mp3").also {
                it.parentFile!!.mkdirs()
                it.writeText("old")
            }
        val kinds =
            mapOf(
                LookupResult.Answer(Found.Instrumental) to "instrumental",
                LookupResult.Answer(Found.NotFound) to "not_found",
                LookupResult.NoQuery to "no_query",
                LookupResult.TryLater("HTTP\n503") to "try_later reason=\"HTTP 503\"",
            )
        for ((value, kind) in kinds) {
            result = value
            file.writeText("old")
            log.clear()
            controller().perform(LyricsAction.LOOKUP, "a.mp3")
            assertEquals(2, log.size)
            assertTrue(log[1], log[1].contains("result=$kind took_ms="))
            assertFalse(file.exists())
        }
    }

    @Test
    fun alignLogsTheCoresNotes() {
        lyricsTextFile(filesDir, "a.mp3").also {
            it.parentFile!!.mkdirs()
            it.writeText(LRC)
        }
        align = { _, _, _, progress ->
            progress.note("cores: 4 threads")
            ALIGNED
        }
        val lines = controller().perform(LyricsAction.ALIGN, "a.mp3")
        assertEquals("action=align note cores: 4 threads", lines[1])
    }

    @Test
    fun alignWithAnLrcReferenceLogsEverything() {
        lyricsTextFile(filesDir, "a.mp3").also {
            it.parentFile!!.mkdirs()
            it.writeText(LRC)
        }
        val lines = controller().perform(LyricsAction.ALIGN, "a.mp3")
        assertEquals(listOf("mp3", "one\ntwo\nthree", File(filesDir, "models").path), queries[0])
        assertEquals("action=align song=a.mp3 start references=true", lines[0])
        assertEquals("action=align step 1/2 at 1.5", lines[1])
        assertEquals("action=align step 2/2 at 1.5", lines[2])
        assertEquals(
            "action=align song=a.mp3 done total_s=1.5 peak_mb=2000 agreement=0.667 lines=3",
            lines[3],
        )
        assertEquals("action=align line 0 ref=1000 got=1500 conf=0.900", lines[4])
        assertEquals("action=align line 1 ref=5500 got=10500 conf=0.800", lines[5])
        assertEquals("action=align line 2 ref=9000 got=- conf=0.000", lines[6])
        assertEquals(
            "action=align stats median_abs_err_s=2.750 over_3s_share=0.500 untimed_share=0.333",
            lines[7],
        )
        assertFalse(running.cancel())
    }

    @Test
    fun alignOfPlainTextHasNoReferenceAndUnknownPeak() {
        status = null
        lyricsTextFile(filesDir, "a").also {
            it.parentFile!!.mkdirs()
            it.writeText("one\n[Chorus]\n\ntwo\nthree")
        }
        val lines = controller().perform(LyricsAction.ALIGN, "a")
        assertEquals(listOf("", "one\ntwo\nthree"), queries[0].take(2))
        assertEquals("action=align song=a start references=false", lines[0])
        assertTrue(lines[3], lines[3].contains("peak_mb=unknown"))
        assertEquals("action=align line 0 ref=- got=1500 conf=0.900", lines[4])
        assertEquals(7, lines.size)
    }

    @Test
    fun alignErrorsAreOneLine() {
        val c = controller()
        assertEquals(
            listOf(
                "action=align song=a.mp3 error=no text (run lookup first: ${lyricsTextFile(filesDir, "a.mp3").path})",
            ),
            c.perform(LyricsAction.ALIGN, "a.mp3"),
        )
        lyricsTextFile(filesDir, "a.mp3").also {
            it.parentFile!!.mkdirs()
            it.writeText("la")
        }
        align = { _, _, _, _ -> throw LyricsException.Model("x is\nmissing") }
        assertEquals(
            "action=align song=a.mp3 error=x is missing",
            c.perform(LyricsAction.ALIGN, "a.mp3").last(),
        )
        assertFalse(running.cancel())
        align = { _, _, _, _ -> throw UnsatisfiedLinkError("no lib") }
        assertEquals(
            "action=align song=a.mp3 error=no lib",
            c.perform(LyricsAction.ALIGN, "a.mp3").last(),
        )
    }

    @Test
    fun lookupErrorsAreOneLine() {
        tags = { throw TagsException.Unreadable("broken\ntags") }
        val line = controller().perform(LyricsAction.LOOKUP, "a.mp3").single()
        assertTrue(line, line.startsWith("action=lookup song=a.mp3 error="))
        assertFalse(line.contains("\n"))
        tags = { throw IllegalStateException() }
        assertEquals(
            "action=lookup song=a.mp3 error=IllegalStateException",
            controller().perform(LyricsAction.LOOKUP, "a.mp3").single(),
        )
    }

    @Test
    fun missingSongAndMissingExtra() {
        assertEquals(
            listOf("action=lookup error=missing extra song"),
            controller().perform(LyricsAction.LOOKUP, null),
        )
        assertEquals(
            listOf("action=align error=missing extra song"),
            controller().perform(LyricsAction.ALIGN, ""),
        )
        opens = false
        assertEquals(
            listOf("action=align song=a.mp3 error=not found in Music/TiggidyTest/"),
            controller().perform(LyricsAction.ALIGN, "a.mp3"),
        )
    }

    @Test
    fun anOpenerThatFailsIsOneLine() {
        val c =
            LyricsDebugController(
                filesDir,
                { throw IOException("denied") },
                LyricsDebugHooks(),
                running,
            ) {
                log += it
            }
        assertEquals(
            listOf("action=lookup song=a error=denied"),
            c.perform(LyricsAction.LOOKUP, "a"),
        )
    }

    @Test
    fun cancelReachesTheRunningAlignAndASecondAlignIsRefused() {
        lyricsTextFile(filesDir, "a.mp3").also {
            it.parentFile!!.mkdirs()
            it.writeText("la")
        }
        val c = controller()
        assertEquals(
            listOf("action=cancel cancelled=false reason=nothing running"),
            c.perform(LyricsAction.CANCEL, null),
        )
        var inner: List<String> = emptyList()
        var cancelLine = ""
        align = { _, _, token, _ ->
            inner = controller().perform(LyricsAction.ALIGN, "a.mp3")
            cancelLine = controller().perform(LyricsAction.CANCEL, null).single()
            assertTrue(token.isCancelled)
            throw LyricsException.Cancelled()
        }
        val lines = c.perform(LyricsAction.ALIGN, "a.mp3")
        assertEquals("action=align song=a.mp3 error=another align is running", inner.single())
        assertEquals("action=cancel cancelled=true", cancelLine)
        assertTrue(lines.last(), lines.last().startsWith("action=align song=a.mp3 error="))
        assertFalse(running.cancel())
    }

    @Test
    fun statsOfEmptyAndOddInputs() {
        val none = alignStats(emptyList(), emptyList())
        assertNull(none.medianErrorSeconds)
        assertNull(none.lateShare)
        assertEquals(0.0, none.untimedShare, 0.0)
        assertEquals(
            "action=align stats median_abs_err_s=n/a over_3s_share=n/a untimed_share=0.000",
            formatStats(none),
        )
        val odd = alignStats(listOf(0L, 0L, 0L), listOf(1000L, 5000L, 2000L))
        assertEquals(2.0, odd.medianErrorSeconds!!, 1e-9)
        assertEquals(1.0 / 3, odd.lateShare!!, 1e-9)
    }

    @Test
    fun alignInputOfPlainAndEmptyText() {
        val plain = alignInput("a\n\n[x]\n b ")
        assertEquals("a\nb", plain.text)
        assertEquals(listOf<Long?>(null, null), plain.references)
        assertFalse(plain.hasReference)
        assertEquals(emptyList<String>(), firstLines(" \n\n"))
    }

    @Test
    fun theMediaStoreOpenerFindsTheSongByNameAndFolder() {
        val provider = Robolectric.setupContentProvider(FakeMediaProvider::class.java, "media")
        provider.file = songFile
        val opener = MediaStoreSongOpener(app.contentResolver)
        opener.open("a.mp3")!!.use { assertNotNull(it) }
        assertEquals(listOf("a.mp3", "Music/TiggidyTest/"), provider.selectionArgs)
        provider.found = false
        assertNull(opener.open("b.mp3"))
    }

    private fun shown(scenario: ActivityScenario<LyricsDebugActivity>): String {
        var text = ""
        scenario.onActivity {
            val scroll = it.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0)
            text = ((scroll as ScrollView).getChildAt(0) as TextView).text.toString()
        }
        return text
    }

    @Test
    fun theActivityShowsAnUnknownActionAndRunsCancelOffTheMainThread() {
        val intent = Intent(app, LyricsDebugActivity::class.java)
        ActivityScenario.launch<LyricsDebugActivity>(intent.putExtra("action", "dance")).use {
            assertEquals(
                "action=dance error=unknown action (use lookup|align|cancel)",
                shown(it),
            )
        }
        ActivityScenario.launch<LyricsDebugActivity>(
                Intent(app, LyricsDebugActivity::class.java).putExtra("action", "cancel"),
            )
            .use { scenario ->
                val deadline = System.currentTimeMillis() + 5_000
                var text = ""
                while (text.isEmpty() && System.currentTimeMillis() < deadline) {
                    Thread.sleep(10)
                    shadowOf(Looper.getMainLooper()).idle()
                    text = shown(scenario)
                }
                assertEquals("action=cancel cancelled=false reason=nothing running", text)
            }
    }
}

private val ALIGNED =
    Aligned(
        listOf(
            AlignedLine("one", 1500u, 0.9),
            AlignedLine("two", 10_500u, 0.8),
            AlignedLine("three", null, 0.0),
        ),
        0.6666667f,
    )
