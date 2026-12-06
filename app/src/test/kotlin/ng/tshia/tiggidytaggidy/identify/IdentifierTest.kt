package ng.tshia.tiggidytaggidy.identify

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Choice
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.SongClues
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** `Identifier` with a fake search (SPEC-identify rules 1, 5, 8 and 9). */
@RunWith(RobolectricTestRunner::class)
class IdentifierTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "identifier-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: IdentityMemory
    private val asked = mutableListOf<SongClues>()
    private val answers = mutableListOf<SearchResult>()
    private var today = 20_000L

    @Before
    fun open() {
        db = QueueDatabase(context, name)
        memory = IdentityMemory(db)
    }

    @After
    fun cleanUp() {
        db.close()
        context.deleteDatabase(name)
    }

    private val identifier by lazy {
        Identifier(
            search = { clues ->
                asked += clues
                answers.removeAt(0)
            },
            memory = memory,
            today = { today },
        )
    }

    private val song =
        Song(
            Uri.parse("content://media/external/audio/media/1"),
            "Download/",
            "03 Band - Song.mp3",
            "audio/mpeg",
            200_000L,
            1L,
        )

    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val written = FileStamp(1_200, 1_700_000_100, 43)

    private val identity = Identity("r", "Song", "Band", null, Via.TEXT, emptyList())

    private fun details(
        title: String? = "Song",
        artist: String? = "Band",
        durationMs: ULong = 200_000u,
    ) =
        SongDetails(
            tags = SongTags(title, artist, "LP", durationMs, LyricsState(null, null, false)),
            albumArtist = null,
            year = null,
            trackNumber = null,
            genre = null,
            mood = null,
            bpm = null,
            cover = null,
            file = FileFacts(Codec.MP3, 128u, 44_100u, null, 2u),
        )

    @Test
    fun aNewSongIsSearchedByItsTagsAndRemembered() {
        answers += SearchResult.Answer(Choice.Match(identity))
        assertEquals(Identified.Known(identity), identifier.identify(song, stamp, details()))
        assertEquals(
            SongClues("Song", "Band", "LP", 200_000u, "03 Band - Song.mp3"),
            asked.single(),
        )
        assertEquals(Recalled.Found(identity), memory.recall(song.uri, stamp))
    }

    @Test
    fun aSongWithoutALengthIsSearchedWithoutOne() {
        answers += SearchResult.Answer(Choice.NotFound)
        identifier.identify(song, stamp, details(durationMs = 0u))
        assertEquals(null, asked.single().durationMs)
    }

    @Test
    fun aKnownSongIsNotSearchedAgain() {
        answers += SearchResult.Answer(Choice.Match(identity))
        identifier.identify(song, stamp, details())
        assertEquals(Identified.Known(identity), identifier.identify(song, stamp, details()))
        assertEquals(1, asked.size)
    }

    @Test
    fun afterTheAppsOwnWriteTheSongIsNotSearchedAgain() {
        answers += SearchResult.Answer(Choice.Match(identity))
        identifier.identify(song, stamp, details())
        memory.follow(song.uri, stamp, written)
        assertEquals(Identified.Known(identity), identifier.identify(song, written, details()))
        assertEquals(1, asked.size)
    }

    @Test
    fun aChangeFromOutsideStartsOver() {
        answers += SearchResult.Answer(Choice.Match(identity))
        answers += SearchResult.Answer(Choice.NotFound)
        identifier.identify(song, stamp, details())
        val changed = stamp.copy(generationModified = 50)
        assertEquals(Identified.NotFound, identifier.identify(song, changed, details()))
        assertEquals(2, asked.size)
    }

    @Test
    fun aSongNotFoundIsSearchedAgainAfterSevenDays() {
        answers += SearchResult.Answer(Choice.NotFound)
        answers += SearchResult.Answer(Choice.NotFound)
        assertEquals(Identified.NotFound, identifier.identify(song, stamp, details()))
        assertEquals(Recalled.NotFound(1u, 20_000), memory.recall(song.uri, stamp))
        today += 6
        assertEquals(Identified.NotFound, identifier.identify(song, stamp, details()))
        assertEquals(1, asked.size)
        today += 1
        identifier.identify(song, stamp, details())
        assertEquals(2, asked.size)
        assertEquals(Recalled.NotFound(2u, 20_007), memory.recall(song.uri, stamp))
    }

    @Test
    fun anUnsureSongIsRememberedAndNotSearchedAgain() {
        answers += SearchResult.Answer(Choice.Unsure("only without the version"))
        val expected = Identified.Unsure("only without the version")
        assertEquals(expected, identifier.identify(song, stamp, details()))
        assertEquals(expected, identifier.identify(song, stamp, details()))
        assertEquals(1, asked.size)
    }

    @Test
    fun withoutAnAnswerNothingIsRemembered() {
        answers += SearchResult.TryLater("HTTP 503")
        assertEquals(Identified.TryLater("HTTP 503"), identifier.identify(song, stamp, details()))
        assertEquals(Recalled.New, memory.recall(song.uri, stamp))
    }

    @Test
    fun withoutCluesNothingIsRemembered() {
        answers += SearchResult.NoQuery
        val result = identifier.identify(song, stamp, details(title = null, artist = null))
        assertEquals(Identified.NoClues, result)
        assertEquals(Recalled.New, memory.recall(song.uri, stamp))
    }
}
