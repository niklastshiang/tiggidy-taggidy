package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.database.sqlite.transaction
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Choice
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.Edition
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.cover.AlbumSongs
import ng.tshia.tiggidytaggidy.cover.BeforeCovers
import ng.tshia.tiggidytaggidy.cover.CoverArchive
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.cover.Coverer
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.GenreLookup
import ng.tshia.tiggidytaggidy.identify.Identifier
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.identify.SearchResult
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The one-item "ask again" of the way back (SPEC-standings 11, pipeline-52): what a remembered miss
 * of ONE item would hold back from the next run's suggestion is forgotten, for the view's stamp
 * only. The first group reads the table over the real memories; the second runs the REAL step of
 * each item (tags and cover, genre and mood, tempo, lyrics) over the real stores after a take-back,
 * with only the services (MusicBrainz, the archive, LRCLIB, the hearing) scripted. Where a memory
 * blocks the suggestion, the test fails without the forget.
 */
@RunWith(RobolectricTestRunner::class)
class AskAgainTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val pipeline = PipelineMemory(db)
    private val identities = IdentityMemory(db)
    private val covers = CoverMemory(db)
    private val genres = GenreMoodMemory(db)
    private val tempos = TempoMemory(db)
    private val declined = Declined(db)
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val askAgain = AskAgain(pipeline, identities, covers, genres)

    private val uri: Uri = TestRows.uri(1)
    private val song = Song(uri, "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val otherStamp = FileStamp(1_200, 1_700_000_100, 43)
    private val identity =
        Identity("r", "Song", "Band", Release("x", "g", "LP", 1990u, 3u), Via.TEXT, emptyList())
    private val today = 20_000L

    @After fun tearDown() = db.close()

    /** The way back as the app makes it: the no and what blocks its item, in one transaction. */
    private fun takeBack(item: SuggestionItem, forget: Boolean = true): Boolean =
        db.writableDatabase.transaction {
            Declined.takeBackIn(this, uri, item, SAID)
            forget && askAgain.forItem(uri, stamp, item)
        }

    private fun noFor(item: SuggestionItem) = declined.decline(uri, item, null, SAID)

    // ---- the table of rule 11 over the real memories ----

    @Test
    fun aNamesNoFreesAMissAndAnUnsureAnswerButNotAFoundIdentity() {
        for (miss in listOf(Recalled.NotFound(1u, today), Recalled.Unsure("two matches"))) {
            identities.remember(uri, stamp, miss)
            assertTrue("$miss", askAgain.forItem(uri, stamp, SuggestionItem.NAME))
            assertEquals(Recalled.New, identities.recall(uri, stamp))
        }
        identities.remember(uri, stamp, Recalled.Found(identity))
        assertFalse(askAgain.forItem(uri, stamp, SuggestionItem.NAME))
        assertEquals(Recalled.Found(identity), identities.recall(uri, stamp))
    }

    @Test
    fun anAlbumYearOrTrackNoAlsoFreesAnIdentityFromBeforeTheEditionsWereKept() {
        val old = identity.copy(ownAlbum = null, editions = emptyList())
        val current =
            identity.copy(ownAlbum = identity.release, editions = listOf(Edition(1990u, 3u, false)))
        for (item in listOf(SuggestionItem.ALBUM, SuggestionItem.YEAR, SuggestionItem.TRACK)) {
            identities.remember(uri, stamp, Recalled.Found(old))
            assertTrue("$item", askAgain.forItem(uri, stamp, item))
            assertEquals(Recalled.New, identities.recall(uri, stamp))
            identities.remember(uri, stamp, Recalled.Found(current))
            assertFalse(
                "$item: a found identity with editions stays",
                askAgain.forItem(uri, stamp, item),
            )
            assertEquals(Recalled.Found(current), identities.recall(uri, stamp))
        }
        // The name's no is not about editions: an old identity is none of its business.
        identities.remember(uri, stamp, Recalled.Found(old))
        assertFalse(askAgain.forItem(uri, stamp, SuggestionItem.NAME))
    }

    @Test
    fun aCoversNoFreesOnlyNoCoverFound() {
        covers.remember(uri, stamp, CoverRecalled.NoneFound(2u, today))
        assertTrue(askAgain.forItem(uri, stamp, SuggestionItem.COVER))
        assertEquals(CoverRecalled.New, covers.recall(uri, stamp))
        for (kept in
            listOf(
                CoverRecalled.Done(null),
                CoverRecalled.StandIn("Hits"),
                CoverRecalled.FromAnotherRelease("Hits"),
                CoverRecalled.KeptByOwner,
            )) {
            covers.remember(uri, stamp, kept)
            assertFalse("$kept", askAgain.forItem(uri, stamp, SuggestionItem.COVER))
            assertEquals(kept, covers.recall(uri, stamp))
        }
    }

    @Test
    fun aLyricsNoFreesNotFoundButNeitherAFailureNorATakenBackSong() {
        pipeline.remember(uri, stamp, Memory.NoLyrics(3u, today))
        assertTrue(askAgain.forItem(uri, stamp, SuggestionItem.LYRICS))
        assertEquals(Memory.New, pipeline.recall(uri, stamp))
        // Failed and taken back are Start over's to forget, not the way back's.
        pipeline.remember(uri, stamp, Memory.Failed)
        assertFalse(askAgain.forItem(uri, stamp, SuggestionItem.LYRICS))
        assertEquals(Memory.Failed, pipeline.recall(uri, stamp))
        pipeline.forget(uri)
        pipeline.rememberTakenBack(uri, stamp)
        assertFalse(askAgain.forItem(uri, stamp, SuggestionItem.LYRICS))
        assertTrue(pipeline.isTakenBack(uri, stamp))
    }

    @Test
    fun aGenresNoFreesAGenreMusicBrainzHadNoneForAndKeepsTheMood() {
        genres.remember(uri, stamp, genre = Field.asked(), mood = Field.found(listOf("calm")))
        assertTrue(askAgain.forItem(uri, stamp, SuggestionItem.GENRE))
        assertEquals(FieldState.NotYet, genres.recall(uri, stamp).genre.state)
        assertEquals(Field.found(listOf("calm")), genres.recall(uri, stamp).mood)
        genres.remember(uri, stamp, genre = Field.found(listOf("Dream Pop")))
        assertFalse(
            "a genre that was found stays",
            askAgain.forItem(uri, stamp, SuggestionItem.GENRE),
        )
        assertEquals(Field.found(listOf("Dream Pop")), genres.recall(uri, stamp).genre)
    }

    @Test
    fun aMoodsAndATempoNoForgetNothingBecauseTheirFoundValueIsWhatTheStepOffersAgain() {
        genres.remember(uri, stamp, mood = Field.found(listOf("calm")))
        tempos.remember(uri, stamp, Heard.Measured(97.6))
        assertFalse(askAgain.forItem(uri, stamp, SuggestionItem.MOOD))
        assertFalse(askAgain.forItem(uri, stamp, SuggestionItem.BPM))
        assertEquals(Field.found(listOf("calm")), genres.recall(uri, stamp).mood)
        assertEquals(Heard.Measured(97.6), tempos.recall(uri, stamp).heard)
    }

    @Test
    fun onlyTheViewsStampAndOnlyThatItemsMemoryIsTouched() {
        // Every memory is a miss, for the other stamp and for the other items.
        identities.remember(uri, otherStamp, Recalled.NotFound(1u, today))
        covers.remember(uri, otherStamp, CoverRecalled.NoneFound(1u, today))
        pipeline.remember(uri, otherStamp, Memory.NoLyrics(1u, today))
        genres.remember(uri, otherStamp, genre = Field.asked())
        for (item in SuggestionItem.entries) {
            assertFalse(
                "$item at a stamp the view did not show",
                askAgain.forItem(uri, stamp, item),
            )
        }
        assertTrue(identities.recall(uri, otherStamp) is Recalled.NotFound)
        assertTrue(covers.recall(uri, otherStamp) is CoverRecalled.NoneFound)
        assertTrue(pipeline.recall(uri, otherStamp) is Memory.NoLyrics)
        assertEquals(FieldState.Asked, genres.recall(uri, otherStamp).genre.state)

        identities.remember(uri, stamp, Recalled.NotFound(1u, today))
        covers.remember(uri, stamp, CoverRecalled.NoneFound(1u, today))
        assertTrue(askAgain.forItem(uri, stamp, SuggestionItem.COVER))
        assertTrue("another item's miss stays", identities.recall(uri, stamp) is Recalled.NotFound)
        // A song nothing is remembered for: every answer of the stores is "nothing to forget".
        assertFalse(askAgain.forItem(TestRows.uri(9), stamp, SuggestionItem.ALBUM))
    }

    // ---- the real step of each item, after the way back ----

    private val front =
        ByteArrayOutputStream()
            .also { ImageIO.write(BufferedImage(700, 700, BufferedImage.TYPE_INT_RGB), "png", it) }
            .toByteArray()

    private fun details(
        title: String? = "Song",
        album: String? = "LP",
        year: UShort? = 1990u,
        track: UInt? = 3u,
        cover: CoverInfo? = CoverInfo(1200u, 1200u, "image/jpeg"),
        genre: String? = "Shoegaze",
        mood: String? = "Calm",
    ) =
        SongDetails(
            tags = SongTags(title, "Band", album, null, 200_000u, LyricsState(null, null, false)),
            albumArtist = null,
            year = year,
            trackNumber = track,
            genre = genre,
            mood = mood,
            bpm = null,
            cover = cover,
            explicit = false,
            file = FileFacts(Codec.MP3, 320u, 44_100u, null, 2u),
        )

    private val settled by lazy { SettledItems(suggestions, declined) { null } }
    private val searches = mutableListOf<SearchResult>()
    private var asked = 0
    private var fileDetails = details()
    private var bar = setOf<BarItem>()
    private val fronts = mutableMapOf<String, FrontResult>()

    private val tagsAndCover by lazy {
        val archive =
            object : CoverArchive {
                override fun front(groupId: String, releaseId: String) =
                    fronts[groupId] ?: FrontResult.NoneThere

                override fun small(groupId: String) = FrontResult.NoneThere
            }
        TagsAndCover(
            identifier =
                Identifier(
                    search = { _, _ ->
                        asked++
                        searches.removeAt(0)
                    },
                    memory = identities,
                    today = { today },
                    lookUp = { null },
                ),
            identities = identities,
            coverer =
                Coverer(
                    archive,
                    covers,
                    BeforeCovers(File(folder.root, "before")),
                    readCover = { null },
                    minSide = { 600u },
                    maxSide = { null },
                    today = { today },
                ),
            covers = covers,
            coversFound = CoversFound(db, File(folder.root, "found")),
            quality = QualityMemory(db),
            genres = genres,
            albumSongs = AlbumSongs({ emptyList() }) { _, _ -> null },
            indexed = { null },
            allIndexed = { emptyList() },
            requeue = {},
            bar = { bar },
            minSide = { 600u },
            readDetails = { fileDetails },
            readCover = { null },
            emptyFields = { BarItem.entries.toList() },
            fillable = { BarItem.entries.toList() },
            there = settled::isThere,
        )
    }

    private fun find() = tagsAndCover.read(song, stamp, -1)?.find()

    /** One fill of the tags: the file misses [item], MusicBrainz was asked in vain before. */
    private fun anIdentityMissBlocksTheFill(
        item: SuggestionItem,
        barItem: BarItem,
        missing: SongDetails,
        filled: (ExtrasFound.Write) -> Boolean,
    ) {
        bar = setOf(barItem)
        fileDetails = missing
        identities.remember(uri, stamp, Recalled.NotFound(1u, today))
        noFor(item)
        assertNull("the no settles the item: nothing is done", find())

        takeBack(item, forget = false)
        assertEquals(
            "the memory of the miss holds the next run back, not asking again today",
            ExtrasFound.Nothing,
            find(),
        )

        takeBack(item)
        searches += SearchResult.Answer(Choice.Match(identity))
        val found = find()
        assertTrue(
            "after the way back the step fills it again: $found",
            found is ExtrasFound.Write && filled(found),
        )
    }

    @Test
    fun aNamesWayBackMakesTheNextRunFillTheTitleAgain() =
        anIdentityMissBlocksTheFill(
            SuggestionItem.NAME,
            BarItem.TITLE,
            details(title = null),
        ) {
            it.basic?.title == "Song"
        }

    @Test
    fun anAlbumsWayBackMakesTheNextRunFillTheAlbumAgain() =
        anIdentityMissBlocksTheFill(
            SuggestionItem.ALBUM,
            BarItem.ALBUM,
            details(album = null),
        ) {
            it.basic?.album == "LP"
        }

    @Test
    fun aYearsWayBackMakesTheNextRunFillTheYearAgain() =
        anIdentityMissBlocksTheFill(
            SuggestionItem.YEAR,
            BarItem.YEAR,
            details(year = null),
        ) {
            it.basic?.year == 1990.toUShort()
        }

    @Test
    fun aTrackNumbersWayBackMakesTheNextRunFillTheTrackAgain() =
        anIdentityMissBlocksTheFill(
            SuggestionItem.TRACK,
            BarItem.TRACK_NUMBER,
            details(track = null),
        ) {
            it.basic?.trackNumber == 3u
        }

    @Test
    fun aCoversWayBackMakesTheNextRunLookForTheCoverAgain() {
        bar = setOf(BarItem.COVER)
        fileDetails = details(cover = null)
        identities.remember(uri, stamp, Recalled.Found(identity))
        fronts["g"] = FrontResult.Found(front)
        covers.remember(uri, stamp, CoverRecalled.NoneFound(1u, today))
        noFor(SuggestionItem.COVER)
        assertNull("the no settles the item", find())

        takeBack(SuggestionItem.COVER, forget = false)
        assertNull("no cover found today holds the run back", find())

        takeBack(SuggestionItem.COVER)
        val found = find()
        assertTrue("$found", found is ExtrasFound.Write && found.cover != null)
    }

    @Test
    fun aLyricsWayBackMakesTheNextRunAskLrclibAgain() {
        val lrclib = RecordingLookup()
        val step =
            Pipeline(
                gated(OneFile(folder.root)),
                lrclib,
                pipeline,
                { SongTags("Song", "Band", "LP", null, 183_400u, LyricsState(null, null, false)) },
                { today },
                there = settled::isThere,
            )
        pipeline.remember(uri, OneFile.STAMP, Memory.NoLyrics(1u, today))
        db.writableDatabase.let { declined.decline(uri, SuggestionItem.LYRICS, null, SAID) }
        runBlocking { step.process(song) }
        assertEquals("the no settles the lyrics", 0, lrclib.asked)

        db.writableDatabase.transaction {
            Declined.takeBackIn(this, uri, SuggestionItem.LYRICS, SAID)
        }
        runBlocking { step.process(song) }
        assertEquals("not found today holds the run back", 0, lrclib.asked)

        assertTrue(
            db.writableDatabase.transaction {
                askAgain.forItem(uri, OneFile.STAMP, SuggestionItem.LYRICS)
            },
        )
        assertEquals(SinkResult.SKIPPED, runBlocking { step.process(song) })
        assertEquals("after the way back LRCLIB is asked", 1, lrclib.asked)
    }

    private fun genreStep(): GenreMoodStep {
        val none =
            object : SongExtras {
                override fun wanted() = false

                override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?) = null

                override fun written(
                    song: Song,
                    before: FileStamp,
                    after: FileStamp?,
                    found: ExtrasFound.Write?,
                ) = Unit
            }
        val recognised = { _: Uri, _: FileStamp -> Recalled.Found(identity) }
        val due =
            GenreMoodDue(
                genres,
                recognised,
                { emptyList() },
                { _, _ -> false },
                { bar },
                { true },
                { null },
                there = settled::isThere,
            )
        return GenreMoodStep(
            none,
            { emptyList() },
            due,
            genres,
            recognised,
            { _, _ -> GenreLookup.Answer(listOf("Dream Pop")) },
            readDetails = { fileDetails },
        )
    }

    @Test
    fun aGenresWayBackMakesTheNextRunAskMusicBrainzForTheGenreAgain() {
        bar = setOf(BarItem.SUBGENRE)
        fileDetails = details(genre = "Electronic")
        genres.remember(uri, stamp, genre = Field.asked())
        noFor(SuggestionItem.GENRE)
        val step = genreStep()
        assertNull("the no settles the item", step.read(song, stamp, -1, null))

        takeBack(SuggestionItem.GENRE, forget = false)
        assertNull("a genre asked for in vain is not asked again", step.read(song, stamp, -1, null))

        takeBack(SuggestionItem.GENRE)
        val found = step.read(song, stamp, -1, null)?.find()
        assertTrue("$found", found is ExtrasFound.Write && found.genres == listOf("Dream Pop"))
    }

    @Test
    fun aMoodsWayBackNeedsNoForgetBecauseTheHeardMoodIsOfferedAgain() {
        bar = setOf(BarItem.MOOD)
        fileDetails = details(mood = null)
        genres.remember(uri, stamp, mood = Field.found(listOf("calm")))
        noFor(SuggestionItem.MOOD)
        val step = genreStep()
        assertNull(step.read(song, stamp, -1, null))

        assertFalse(takeBack(SuggestionItem.MOOD))
        val found = step.read(song, stamp, -1, null)?.find()
        assertTrue("$found", found is ExtrasFound.Write && found.moods == listOf("calm"))
    }

    @Test
    fun aTempoWayBackNeedsNoForgetBecauseTheMeasuredTempoIsOfferedAgain() {
        tempos.remember(uri, stamp, Heard.Measured(97.6))
        noFor(SuggestionItem.BPM)
        val none =
            object : SongExtras {
                override fun wanted() = false

                override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?) = null

                override fun written(
                    song: Song,
                    before: FileStamp,
                    after: FileStamp?,
                    found: ExtrasFound.Write?,
                ) = Unit
            }
        val due =
            TempoDue(
                tempos,
                { emptyList() },
                { _, _ -> false },
                { setOf(BarItem.BPM) },
                settled::isThere,
            )
        val step = TempoStep(none, { emptyList() }, due, tempos, { true }, isOpen = { true })
        assertNull("the no settles the item", step.read(song, stamp, -1, null))

        assertFalse(takeBack(SuggestionItem.BPM))
        val found = step.read(song, stamp, -1, null)?.find()
        assertTrue("$found", found is ExtrasFound.Write && found.bpm == 98u)
    }

    @Test
    fun aDifferingItemComesBackByJudgingTheMemoryNotByTheStepWhichTheSongViewDoesOnEveryBuild() {
        val row: IndexedSong = TestRows.complete(1).copy(stamp = stamp, album = "Album")
        val index = SongIndex(db)
        index.put(row)
        identities.remember(
            uri,
            stamp,
            Recalled.Found(
                identity.copy(
                    release = null,
                    ownAlbum = Release("o", "og", "Other Album", 2000u, 3u),
                ),
            ),
        )
        val differs =
            TagDiffers(identities, suggestions, declined, genres, index::get) { index.all() }
        assertTrue(differs.sync(uri))
        val row1 = suggestions.of(uri, stamp).single { it.item == SuggestionItem.ALBUM }
        assertEquals(SuggestionKind.DIFFERS, row1.kind)
        // The owner declined it: the row goes, the no stays through every judging.
        declined.decline(
            uri,
            SuggestionItem.ALBUM,
            row1.after,
            SuggestionPlans.said(row, SuggestionItem.ALBUM) ?: "",
        )
        suggestions.remove(uri, stamp, SuggestionItem.ALBUM)
        differs.sync(uri)
        assertTrue(suggestions.of(uri, stamp).none { it.item == SuggestionItem.ALBUM })

        db.writableDatabase.transaction {
            Declined.takeBackIn(
                this,
                uri,
                SuggestionItem.ALBUM,
                SuggestionPlans.said(row, SuggestionItem.ALBUM) ?: "",
            )
        }
        bar = setOf(BarItem.ALBUM)
        fileDetails = details(album = "Album")
        assertNull("the job's step has nothing to do for a file that has an album", find())
        assertTrue("judging brings it back", differs.sync(uri))
        assertNotNull(suggestions.of(uri, stamp).singleOrNull { it.item == SuggestionItem.ALBUM })
    }

    private class RecordingLookup : Lookup {
        var asked = 0

        override fun lookup(
            title: String?,
            artist: String?,
            album: String?,
            durationMs: Long,
            albumArtist: String?,
        ): LookupResult {
            asked++
            return LookupResult.Answer(Found.NotFound)
        }
    }

    /** One song whose file is a byte in a temp folder, as `PipelineTest` has it. */
    private class OneFile(private val folder: File) : Library {
        override fun openForReading(song: Song): OpenedSong {
            val file = File(folder, "song.mp3").apply { writeBytes(byteArrayOf(1)) }
            val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            return OpenedSong(song, descriptor, STAMP)
        }

        override suspend fun write(batch: List<SongResult>): WriteOutcome =
            WriteOutcome(mapOf(batch.single().song.uri to WriteResult.WRITTEN))

        companion object {
            val STAMP = FileStamp(10, 20, 30)
        }
    }

    private companion object {
        const val SAID = "said"
    }
}
