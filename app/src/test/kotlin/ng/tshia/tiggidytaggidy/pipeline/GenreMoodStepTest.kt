package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.GenreException
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.Mood
import ng.tshia.tiggidytaggidy.core.MoodModels
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.identify.GenreLookup
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * MusicBrainz's genre and the heard mood in the job (SPEC-genre-mood 1 to 3, 5 to 8, 11 to 15),
 * with fake lookups and a fake ear.
 */
@RunWith(RobolectricTestRunner::class)
class GenreMoodStepTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val memory = GenreMoodMemory(db)
    private val pipelineMemory = PipelineMemory(db)
    private val song = Song(TestRows.uri(1), "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val before = FileStamp(1_000, 1, 1)
    private val after = FileStamp(1_200, 2, 2)
    private val models = MoodModels("effnet.onnx", "head.onnx")
    private val identity =
        Identity(
            "rec-1",
            "Song",
            "Band",
            Release("rel-1", "grp-1", "LP", 1990u, 3u),
            Via.TEXT,
            emptyList(),
        )

    private var bar = setOf(BarItem.SUBGENRE, BarItem.MOOD)
    private var plugged = true
    private var ready: MoodModels? = models
    private var genre: String? = "Electronic"
    private var mood: String? = null
    private var broken: TagsException? = null
    private var recalled: Recalled = Recalled.Found(identity)
    private var lookup: GenreLookup = GenreLookup.Answer(listOf("Hardstyle", "Frenchcore"))
    private var ear: () -> List<Mood> = { listOf(Mood.ENERGETIC, Mood.DARK) }
    private val calls = mutableListOf<String>()
    private val index = mutableListOf<IndexedSong>()
    private var othersDue = listOf<Uri>()

    private val others =
        object : SongExtras {
            var pending: PendingExtras? = null
            var wanted = false
            val written = mutableListOf<ExtrasFound.Write?>()

            override fun wanted() = wanted

            override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?) = pending

            override fun written(
                song: Song,
                before: FileStamp,
                after: FileStamp?,
                found: ExtrasFound.Write?,
            ) {
                written += found
            }
        }

    private val due =
        GenreMoodDue(
            memory,
            { _, _ -> recalled },
            { index },
            { uri, stamp -> pipelineMemory.recall(uri, stamp) == Memory.Failed },
            { bar },
            { plugged },
            { ready },
        )

    private val atWork = SongAtWork()

    private val step =
        GenreMoodStep(
            others,
            { othersDue },
            due,
            memory,
            { _, _ -> recalled },
            { recording, group ->
                calls += "look $recording $group"
                lookup
            },
            readDetails = {
                broken?.let { throw it }
                details()
            },
            hear = { _, _ ->
                calls += "hear"
                ear()
            },
            atWork = atWork,
        )

    @After fun tearDown() = db.close()

    private fun details() = TestRows.complete(1).copy(genre = genre, mood = mood).toDetails()

    private fun find() = step.read(song, before, 7)?.find()

    private fun remembered(stamp: FileStamp = before) = memory.recall(song.uri, stamp)

    @Test
    fun aTopCategoryIsReplacedByTheGenresMusicBrainzKnows() {
        val found = find() as ExtrasFound.Write
        assertEquals(listOf("Hardstyle", "Frenchcore"), found.genres)
        assertEquals(listOf("hear", "look rec-1 grp-1"), calls)
        assertEquals(
            Field.found(listOf("Hardstyle", "Frenchcore"), GenreSource.MUSICBRAINZ),
            remembered().genre,
        )
    }

    @Test
    fun aPreciseGenreIsLeftAsItIsAndNothingIsAsked() {
        genre = "Hardstyle"
        bar = setOf(BarItem.SUBGENRE)
        assertNull(find())
        assertTrue(calls.isEmpty())
        assertEquals(Field(), remembered().genre)
    }

    @Test
    fun aSongWithoutAReleaseIsAskedForItsRecordingAlone() {
        recalled = Recalled.Found(identity.copy(release = null))
        bar = setOf(BarItem.SUBGENRE)
        find()
        assertEquals(listOf("look rec-1 null"), calls)
    }

    @Test
    fun aSongThatIsNotRecognisedKeepsItsGenreNotYetAndCostsNoRequest() {
        bar = setOf(BarItem.SUBGENRE)
        for (answer in
            listOf(Recalled.New, Recalled.NotFound(1u, 20_000), Recalled.Unsure("two songs"))) {
            memory.forget(song.uri)
            recalled = answer
            assertEquals(ExtrasFound.Nothing, find())
            assertEquals(FieldState.NotYet, remembered().genre.state)
        }
        assertTrue(calls.isEmpty())
    }

    @Test
    fun aSongRecognisedInALaterRunIsAskedAboutThen() {
        bar = setOf(BarItem.SUBGENRE)
        recalled = Recalled.NotFound(1u, 20_000)
        assertEquals(ExtrasFound.Nothing, find())
        assertTrue(calls.isEmpty())
        recalled = Recalled.Found(identity)
        val found = find() as ExtrasFound.Write
        assertEquals(listOf("Hardstyle", "Frenchcore"), found.genres)
        assertEquals(listOf("look rec-1 grp-1"), calls)
    }

    @Test
    fun aSongMusicBrainzHasNoGenreForIsAskedAboutAndGetsNone() {
        bar = setOf(BarItem.SUBGENRE)
        lookup = GenreLookup.Answer(emptyList())
        assertEquals(ExtrasFound.Nothing, find())
        assertEquals(Field.asked(), remembered().genre)
        // Not asked again: the listening is still to come.
        assertNull(find())
        assertEquals(1, calls.size)
    }

    @Test
    fun aLookupWithoutAnAnswerNowCostsTheSongItsGenreOnlyAndTheMoodIsWritten() {
        lookup = GenreLookup.TryLater("HTTP 503")
        val first = find() as ExtrasFound.Write
        assertEquals(listOf("Energetic", "Dark"), first.moods)
        assertNull(first.genres)
        assertEquals("HTTP 503", first.later)
        assertEquals(FieldState.NotYet, remembered().genre.state)
        assertEquals(Field.found(listOf("Energetic", "Dark")), remembered().mood)
        // The next run writes the mood from the memory, and asks for the genre only.
        lookup = GenreLookup.Answer(listOf("Hardstyle"))
        val found = find() as ExtrasFound.Write
        assertEquals(listOf("Energetic", "Dark"), found.moods)
        assertEquals(listOf("Hardstyle"), found.genres)
        assertEquals(listOf("hear", "look rec-1 grp-1", "look rec-1 grp-1"), calls)
    }

    @Test
    fun theLookupHappensAfterTheOthersHaveRecognisedTheSong() {
        recalled = Recalled.New
        others.pending = PendingExtras {
            recalled = Recalled.Found(identity)
            ExtrasFound.Nothing
        }
        val found = find() as ExtrasFound.Write
        assertEquals(listOf("Hardstyle", "Frenchcore"), found.genres)
        assertEquals(FieldState.Found, remembered().genre.state)
    }

    @Test
    fun whenTheOthersHaveNoAnswerTheGenreOfARecognisedSongIsStillLookedUpAndTheMoodHeard() {
        others.pending = PendingExtras { ExtrasFound.TryLater("AcoustID: HTTP 503") }
        val found = find() as ExtrasFound.Write
        assertEquals(listOf("Hardstyle", "Frenchcore"), found.genres)
        assertEquals(listOf("Energetic", "Dark"), found.moods)
        assertEquals("AcoustID: HTTP 503", found.later)
    }

    @Test
    fun whenTheOthersHaveNoAnswerAndTheSongIsNotRecognisedNothingIsLookedUpAndTheReasonStays() {
        bar = setOf(BarItem.SUBGENRE)
        recalled = Recalled.New
        others.pending = PendingExtras { ExtrasFound.TryLater("AcoustID: HTTP 503") }
        assertEquals(ExtrasFound.TryLater("AcoustID: HTTP 503"), find())
        assertTrue(calls.filter { it.startsWith("look") }.isEmpty())
        assertEquals(FieldState.NotYet, remembered().genre.state)
    }

    @Test
    fun aLookupWithoutAnAnswerNowIsTheReasonOfTheSongWhenNothingElseIsFound() {
        bar = setOf(BarItem.SUBGENRE)
        lookup = GenreLookup.TryLater("MusicBrainz: HTTP 503")
        assertEquals(ExtrasFound.TryLater("MusicBrainz: HTTP 503"), find())
        assertEquals(FieldState.NotYet, remembered().genre.state)
    }

    @Test
    fun whatTheOthersFoundGoesWithTheGenreAndTheMood() {
        val basic = ng.tshia.tiggidytaggidy.core.BasicTags(null, null, "LP", null, null)
        val cover = byteArrayOf(1)
        val album = listOf(TestRows.uri(2))
        others.pending = PendingExtras { ExtrasFound.Write(basic, cover, "Hits", album, 98u, "LP") }
        val found = find() as ExtrasFound.Write
        assertEquals(basic, found.basic)
        assertSame(cover, found.cover)
        assertEquals("Hits", found.replaced)
        assertEquals("LP", found.standIn)
        assertEquals(album, found.album)
        assertEquals(98u, found.bpm)
        assertEquals(listOf("Energetic", "Dark"), found.moods)
        assertEquals(listOf("Hardstyle", "Frenchcore"), found.genres)
    }

    @Test
    fun theMoodIsHeardWhileSongIsOpenAndWrittenInEnglishInTheCoresOrder() {
        bar = setOf(BarItem.MOOD)
        val found = find() as ExtrasFound.Write
        assertEquals(listOf("Energetic", "Dark"), found.moods)
        assertNull(found.genres)
        assertEquals(Field.found(listOf("Energetic", "Dark")), remembered().mood)
        assertEquals(listOf("hear"), calls)
    }

    @Test
    fun aMoodInTheFileStaysAndIsNotHeard() {
        bar = setOf(BarItem.MOOD)
        mood = "Calm"
        assertNull(find())
        assertTrue(calls.isEmpty())
        assertEquals(Field(), remembered().mood)
    }

    @Test
    fun theMoodIsHeardOnlyWhilePluggedInAndReadAgainForEverySong() {
        plugged = false
        val unplugged = find() as ExtrasFound.Write
        assertNull(unplugged.moods)
        // The lookup needs no charger.
        assertEquals(listOf("Hardstyle", "Frenchcore"), unplugged.genres)
        assertEquals(listOf("look rec-1 grp-1"), calls)
        assertEquals(Field(), remembered().mood)
        plugged = true
        memory.forget(song.uri)
        assertEquals(listOf("Energetic", "Dark"), (find() as ExtrasFound.Write).moods)
    }

    @Test
    fun withoutTheModelsTheMoodWaitsAndTheGenreIsStillLookedUp() {
        ready = null
        val found = find() as ExtrasFound.Write
        assertNull(found.moods)
        assertEquals(listOf("Hardstyle", "Frenchcore"), found.genres)
        assertEquals(listOf("look rec-1 grp-1"), calls)
        assertEquals(Field(), remembered().mood)
        // Ready later: heard then.
        ready = models
        memory.forget(song.uri)
        assertEquals(listOf("Energetic", "Dark"), (find() as ExtrasFound.Write).moods)
    }

    @Test
    fun aModelThatFailsEndsTheListeningOfTheRunAndNotTheLookups() {
        ear = { throw GenreException.Model("does not load") }
        val first = find() as ExtrasFound.Write
        assertNull(first.moods)
        assertEquals(listOf("Hardstyle", "Frenchcore"), first.genres)
        assertEquals(Field(), remembered().mood)
        // No more listening for the rest of this run, whatever the song.
        memory.forget(song.uri)
        ear = { listOf(Mood.SAD) }
        assertNull((find() as ExtrasFound.Write).moods)
        assertEquals(1, calls.count { it == "hear" })
        assertEquals(2, calls.count { it.startsWith("look") })
        // The next run tries again.
        step.newRun()
        memory.forget(song.uri)
        assertEquals(listOf("Sad"), (find() as ExtrasFound.Write).moods)
    }

    @Test
    fun aSongThatCannotBeHeardIsRememberedForItsReasonAndNotTriedAgain() {
        bar = setOf(BarItem.MOOD)
        for ((answer, expected) in
            listOf<Pair<() -> List<Mood>, Field>>(
                { throw GenreException.Unsupported("opus") } to Field.cannotBeHeard(),
                { throw GenreException.Damaged("no frame") } to Field.nothingHeard(),
                { throw GenreException.TooShort() } to Field.nothingHeard(),
            )) {
            memory.forget(song.uri)
            calls.clear()
            ear = answer
            assertNull(find())
            assertNull(find())
            assertEquals(expected, remembered().mood)
            assertEquals(listOf("hear"), calls)
        }
    }

    @Test
    fun aValueFoundByAnEarlierRunIsWrittenWithoutAskingOrHearingAgain() {
        memory.remember(
            song.uri,
            before,
            genre = Field.found(listOf("Gabber"), GenreSource.MUSICBRAINZ),
        )
        memory.remember(song.uri, before, mood = Field.found(listOf("Dark")))
        val found = find() as ExtrasFound.Write
        assertEquals(listOf("Gabber"), found.genres)
        assertEquals(listOf("Dark"), found.moods)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun aFieldTheFileHasIsNotWrittenFromTheMemory() {
        memory.remember(
            song.uri,
            before,
            genre = Field.found(listOf("Gabber"), GenreSource.MUSICBRAINZ),
        )
        memory.remember(song.uri, before, mood = Field.found(listOf("Dark")))
        genre = "Hardstyle"
        mood = "Calm"
        assertNull(find())
    }

    @Test
    fun aSettledFieldIsNotWorkedOnAgain() {
        memory.remember(song.uri, before, genre = Field.asked())
        memory.remember(song.uri, before, mood = Field.nothingHeard())
        assertNull(find())
        assertTrue(calls.isEmpty())
    }

    @Test
    fun withBothOffTheBarOrNothingEmptyTheOthersPendingIsReturnedAsItIs() {
        others.pending = PendingExtras { ExtrasFound.Nothing }
        bar = setOf(BarItem.COVER)
        assertSame(others.pending, step.read(song, before, 7))
        assertFalse(step.wanted())
        others.wanted = true
        assertTrue(step.wanted())
        bar = setOf(BarItem.SUBGENRE)
        genre = "Hardstyle"
        assertSame(others.pending, step.read(song, before, 7))
        assertTrue(calls.isEmpty())
    }

    @Test
    fun theStepIsWantedForTheGenreAndForTheMoodOnlyWhileItCanBeHeard() {
        bar = setOf(BarItem.SUBGENRE)
        assertTrue(step.wanted())
        bar = setOf(BarItem.MOOD)
        assertTrue(step.wanted())
        plugged = false
        assertFalse(step.wanted())
        plugged = true
        ready = null
        assertFalse(step.wanted())
    }

    @Test
    fun aTagThatCannotBeWalkedCostsTheSongItsGenreAndMoodOnly() {
        broken = TagsException.Unreadable("a broken frame")
        others.pending = PendingExtras { ExtrasFound.Nothing }
        assertSame(others.pending, step.read(song, before, 7))
        assertTrue(calls.isEmpty())
        broken = TagsException.Io("read error")
        assertThrows(TagsException.Io::class.java) { step.read(song, before, 7) }
    }

    @Test
    fun theNamesOfTheRunsWriteArePassedOnToTheOthers() {
        val names = NewNames("Song", null)
        var seen: NewNames? = null
        val inner =
            object : SongExtras by others {
                override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?) =
                    null.also { seen = names }
            }
        val own =
            GenreMoodStep(
                inner,
                { emptyList() },
                due,
                memory,
                { _, _ -> recalled },
                { _, _ -> lookup },
                readDetails = { details() },
            )
        own.read(song, before, -1, names)
        assertEquals(names, seen)
    }

    @Test
    fun aSongLeftAloneIsPassedOnToTheStepItWrapsAndNothingElseIsDone() {
        var seen: Triple<Song, FileStamp, Int>? = null
        val inner =
            object : SongExtras by others {
                override fun checkOnly(song: Song, stamp: FileStamp, fd: Int) {
                    seen = Triple(song, stamp, fd)
                }
            }
        val own =
            GenreMoodStep(
                inner,
                { emptyList() },
                due,
                memory,
                { _, _ -> recalled },
                { _, _ -> lookup },
                readDetails = { details() },
            )
        own.checkOnly(song, before, 7)
        assertEquals(Triple(song, before, 7), seen)
        assertEquals(emptyList<String>(), calls)
    }

    // ---- a service that does not answer ----

    private fun stepBehind(breaker: ServiceBreaker, lookups: (String) -> GenreLookup) =
        GenreMoodStep(
            others,
            { othersDue },
            due,
            memory,
            { _, _ -> recalled },
            breaker.guardingGenres { recording, group ->
                calls += "look $recording $group"
                lookups(recording)
            },
            readDetails = { details() },
            hear = { _, _ -> ear() },
            breaker = breaker,
        )

    @Test
    fun withMusicBrainzDownTheSecondSongIsNotAskedAndOnlyTheGenreWaits() {
        val breaker = ServiceBreaker { 0L }
        val own = stepBehind(breaker) { GenreLookup.TryLater("HTTP 503") }
        val first = own.read(song, before, 7)?.find()
        val second = own.read(song, before, 7)?.find()
        assertEquals(1, calls.count { it.startsWith("look") })
        // The mood is heard and written whatever the lookup says; the genre stays due.
        val write = first as ExtrasFound.Write
        assertEquals(listOf("Energetic", "Dark"), write.moods)
        assertEquals("MusicBrainz genres: HTTP 503", write.later)
        val again = second as ExtrasFound.Write
        assertTrue(again.later!!.startsWith("MusicBrainz genres: not asked again"))
        assertNull(breaker.reasonClosed(Service.MUSICBRAINZ))
    }

    @Test
    fun aNewRunLetsAClosedDoorProbeAndAContinuationLeavesItClosed() {
        val breaker = ServiceBreaker { 0L }
        val own = stepBehind(breaker) { GenreLookup.TryLater("HTTP 503") }
        own.read(song, before, 7)?.find()
        assertTrue(breaker.reasonClosed(Service.MUSICBRAINZ_GENRE) != null)
        // A continuation does not call newRun (LibraryRun, SPEC-library): nothing changes.
        own.read(song, before, 7)?.find()
        assertEquals(1, calls.count { it.startsWith("look") })
        own.newRun()
        assertNull(breaker.reasonClosed(Service.MUSICBRAINZ_GENRE))
        own.read(song, before, 7)?.find()
        assertEquals(2, calls.count { it.startsWith("look") })
    }

    // ---- after the write ----

    @Test
    fun afterTheWriteTheMemoryGoesAlongAndWhatWasWrittenIsMarked() {
        val found = find() as ExtrasFound.Write
        step.written(song, before, after, found)
        assertEquals(1, others.written.size)
        assertEquals(FieldState.Written, remembered(after).genre.state)
        assertEquals(FieldState.Written, remembered(after).mood.state)
        assertEquals(listOf("Energetic", "Dark"), remembered(after).mood.values)
        assertEquals(GenreSource.MUSICBRAINZ, remembered(after).genre.source)
        assertEquals(Field(), remembered(before).genre)
    }

    @Test
    fun aFieldTheWriteDidNotCarryStaysAsItWas() {
        bar = setOf(BarItem.SUBGENRE)
        memory.remember(song.uri, before, mood = Field.found(listOf("Dark")))
        val found = find() as ExtrasFound.Write
        assertNull(found.moods)
        step.written(song, before, after, found)
        assertEquals(FieldState.Written, remembered(after).genre.state)
        assertEquals(FieldState.Found, remembered(after).mood.state)
    }

    @Test
    fun aWriteThatWentBackLeavesWhatWasFoundForTheNextRunWithoutAskingAgain() {
        assertTrue(find() is ExtrasFound.Write)
        step.written(song, before, after, null)
        assertEquals(FieldState.Found, remembered(after).genre.state)
        assertEquals(FieldState.Found, remembered(after).mood.state)
        calls.clear()
        val again = step.read(song, after, 7)?.find() as ExtrasFound.Write
        assertEquals(listOf("Hardstyle", "Frenchcore"), again.genres)
        assertEquals(listOf("Energetic", "Dark"), again.moods)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun aWriteWithoutAStampOnlyTellsTheOthers() {
        step.written(song, before, null, null)
        assertEquals(1, others.written.size)
    }

    // ---- which songs are due ----

    private fun row(
        id: Int,
        origin: Origin = Origin.NEW,
        genre: String? = null,
        mood: String? = null,
    ) = TestRows.complete(id).copy(origin = origin, genre = genre, mood = mood).also { index += it }

    @Test
    fun aSongWithoutGenreOrMoodIsDueForWhatItsMemoryStillLacks() {
        val fresh = row(1)
        val heardOne =
            row(2).also { memory.remember(it.uri, it.stamp, mood = Field.nothingHeard()) }
        val precise = row(3, genre = "Hardstyle", mood = "Dark")
        val asked =
            row(4).also {
                memory.remember(it.uri, it.stamp, genre = Field.asked())
                memory.remember(it.uri, it.stamp, mood = Field.cannotBeHeard())
            }
        othersDue = listOf(TestRows.uri(9))
        assertEquals(listOf(TestRows.uri(9), fresh.uri, heardOne.uri), step.due())
        assertEquals(setOf(fresh.uri, heardOne.uri), due.songs().toSet())
        assertFalse(precise.uri in due.songs() || asked.uri in due.songs())
    }

    @Test
    fun aSongWhoseIdentityIsNotKnownIsNotDueForItsGenre() {
        row(1)
        recalled = Recalled.New
        // The mood still makes it due, with a charger.
        assertEquals(listOf(TestRows.uri(1)), due.songs())
        plugged = false
        assertEquals(emptyList<Uri>(), step.due())
        plugged = true
        bar = setOf(BarItem.SUBGENRE)
        assertEquals(emptyList<Uri>(), due.songs())
        recalled = Recalled.Found(identity)
        assertEquals(listOf(TestRows.uri(1)), due.songs())
    }

    @Test
    fun theGenreDoesNotNeedAChargerButTheMoodDoes() {
        row(1)
        plugged = false
        assertEquals(listOf(TestRows.uri(1)), step.due())
        bar = setOf(BarItem.MOOD)
        assertEquals(emptyList<Uri>(), step.due())
        // What is found and not written yet is written without a charger.
        memory.remember(TestRows.uri(1), TestRows.stamp, mood = Field.found(listOf("Dark")))
        assertEquals(listOf(TestRows.uri(1)), step.due())
    }

    @Test
    fun theMoodStillToBeHeardCountsAsWorkLeftWithoutTheCharger() {
        row(1)
        plugged = false
        bar = setOf(BarItem.MOOD)
        // `workLeft` reads the songs after an unplugged run: a charging run is queued for them.
        assertEquals(listOf(TestRows.uri(1)), due.songs())
        plugged = true
        assertEquals(listOf(TestRows.uri(1)), step.due())
        // A mood nothing can be heard of is no work left.
        memory.remember(TestRows.uri(1), TestRows.stamp, mood = Field.cannotBeHeard())
        plugged = false
        assertEquals(emptyList<Uri>(), due.songs())
    }

    @Test
    fun withoutTheModelsTheMoodIsNotDue() {
        row(1)
        bar = setOf(BarItem.MOOD)
        ready = null
        assertEquals(emptyList<Uri>(), due.songs())
        ready = models
        assertEquals(listOf(TestRows.uri(1)), due.songs())
    }

    @Test
    fun aFoundGenreIsDueEvenWhenTheIdentityIsGone() {
        val one = row(1)
        bar = setOf(BarItem.SUBGENRE)
        recalled = Recalled.New
        memory.remember(
            one.uri,
            one.stamp,
            genre = Field.found(listOf("Gabber"), GenreSource.HEARD),
        )
        assertEquals(listOf(one.uri), due.songs())
    }

    @Test
    fun existingSongsAreDueOnlyWhenWantedAndOnlyWhatIsOnTheBar() {
        val new = row(1)
        val old = row(2, Origin.BACKLOG)
        assertEquals(listOf(new.uri, old.uri), due.songs())
        assertEquals(listOf(new.uri), due.songs(includeBacklog = false))
        bar = emptySet()
        assertEquals(emptyList<Uri>(), due.songs())
    }

    @Test
    fun aSongTheJobLeavesAloneIsNotDue() {
        val failed = row(1)
        val takenBack = row(2)
        pipelineMemory.remember(failed.uri, failed.stamp, Memory.Failed)
        pipelineMemory.rememberTakenBack(takenBack.uri, takenBack.stamp)
        assertEquals(emptyList<Uri>(), step.due())
    }

    // ---- the job ----

    private inner class Files : Library {
        var stamp = before
        var result = WriteResult.WRITTEN

        /** Whether a write that did not go through put the copy back, which moves the stamp. */
        var putBack = false
        val batches = mutableListOf<SongResult>()

        override fun openForReading(song: Song): OpenedSong {
            val file = File(folder.root, "song.mp3").apply { writeBytes(byteArrayOf(1)) }
            val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            return OpenedSong(song, descriptor, stamp)
        }

        override suspend fun write(batch: List<SongResult>): WriteOutcome {
            batches += batch
            if (result != WriteResult.WRITTEN && !putBack) {
                return WriteOutcome(mapOf(song.uri to result))
            }
            stamp = after
            if (result != WriteResult.WRITTEN) {
                return WriteOutcome(mapOf(song.uri to result), after = mapOf(song.uri to after))
            }
            // What the file says now.
            genre = "Hardstyle; Frenchcore"
            mood = "Energetic; Dark"
            return WriteOutcome(mapOf(song.uri to result), after = mapOf(song.uri to after))
        }
    }

    private fun process(files: Files) = runBlocking {
        Pipeline(
                gated(files),
                { _, _, _, _, _ -> LookupResult.NoQuery },
                pipelineMemory,
                readTags = {
                    SongTags("Song", "Band", null, null, 200_000u, LyricsState(null, null, false))
                },
                lyricsWanted = { false },
                extras = step,
            )
            .process(song)
    }

    @Test
    fun theJobsWriteCarriesTheGenreAndTheMoodIntoTheEditAndTheCheck() {
        val files = Files()
        val _ = process(files)
        val write = files.batches.single()
        assertEquals(listOf("Hardstyle", "Frenchcore"), write.genres)
        assertEquals(listOf("Energetic", "Dark"), write.moods)
    }

    @Test
    fun theAppsOwnWriteOfGenreAndMoodStartsNoWork() {
        // Rule 15: nothing is due, asked or heard after the job's own write.
        val files = Files()
        val _ = process(files)
        assertEquals(1, calls.count { it.startsWith("look") })
        assertEquals(1, calls.count { it == "hear" })
        assertEquals(FieldState.Written, remembered(after).genre.state)
        assertEquals(FieldState.Written, remembered(after).mood.state)
        // The index read the file again after the write; the next run finds nothing to do.
        index +=
            TestRows.complete(1).copy(uri = song.uri, stamp = after, genre = genre, mood = mood)
        assertEquals(emptyList<Uri>(), step.due())
        val _ = process(files)
        assertEquals(1, calls.count { it.startsWith("look") })
        assertEquals(1, calls.count { it == "hear" })
        assertEquals(1, files.batches.size)
        // Not even with the index not yet read again: what was found is marked as written.
        index.clear()
        index += TestRows.complete(1).copy(stamp = after, genre = null, mood = null)
        assertEquals(emptyList<Uri>(), step.due())
    }

    @Test
    fun aValueThatCouldNotBeWrittenIsWrittenByTheNextRunWithoutAskingOrHearing() {
        val files = Files().apply { result = WriteResult.NO_ROOM }
        val _ = process(files)
        files.result = WriteResult.WRITTEN
        val _ = process(files)
        assertEquals(
            listOf<List<String>?>(
                listOf("Hardstyle", "Frenchcore"),
                listOf("Hardstyle", "Frenchcore"),
            ),
            files.batches.map { it.genres },
        )
        assertEquals(1, calls.count { it.startsWith("look") })
        assertEquals(1, calls.count { it == "hear" })
    }

    @Test
    fun aCopyThatWentBackLeavesTheMemoryFoundAndTheNextRunWritesItWithoutAskingAgain() {
        val files =
            Files().apply {
                result = WriteResult.CHANGED
                putBack = true
            }
        val _ = process(files)
        assertEquals(FieldState.Found, remembered(after).genre.state)
        assertEquals(FieldState.Found, remembered(after).mood.state)
        genre = "Electronic"
        mood = null
        files.result = WriteResult.WRITTEN
        val _ = process(files)
        assertEquals(listOf("Energetic", "Dark"), files.batches.last().moods)
        assertEquals(1, calls.count { it.startsWith("look") })
        assertEquals(1, calls.count { it == "hear" })
        assertEquals(FieldState.Written, remembered(after).mood.state)
    }

    @Test
    fun theViewIsToldOfTheMoodThatIsHeardAndTheGenreThatIsStillToCome() {
        var listening: Map<WorkStep, StepState>? = null
        ear = {
            listening = atWork.current.value?.steps
            listOf(Mood.DARK)
        }
        var pending: PendingExtras? = null
        val read = atWork.during(song) { pending = step.read(song, before, 7) }
        assertEquals(mapOf(WorkStep.MOOD to StepState.RUNNING), listening)
        assertEquals(
            mapOf(WorkStep.MOOD to StepState.FOUND, WorkStep.GENRE to StepState.PLANNED),
            read,
        )
        val asked = atWork.during(song) { pending?.find() }
        assertEquals(mapOf(WorkStep.GENRE to StepState.FOUND), asked)
    }

    @Test
    fun theViewSaysWhyThereIsNoGenre() {
        bar = setOf(BarItem.SUBGENRE)
        fun genreAfter(answer: GenreLookup): StepState? {
            memory.forget(song.uri)
            lookup = answer
            return atWork.during(song) { find() }[WorkStep.GENRE]
        }
        assertEquals(StepState.NOTHING, genreAfter(GenreLookup.Answer(emptyList())))
        assertEquals(StepState.LATER, genreAfter(GenreLookup.TryLater("MusicBrainz: HTTP 503")))
        assertEquals(
            StepState.NO_NETWORK,
            genreAfter(
                GenreLookup.TryLater("MusicBrainz: ${ServiceBreaker.WAITS_FOR_NETWORK}"),
            ),
        )
        // Not recognised: nobody is asked, so the planned step goes again.
        recalled = Recalled.New
        assertEquals(null, genreAfter(GenreLookup.Answer(emptyList())))
    }
}
