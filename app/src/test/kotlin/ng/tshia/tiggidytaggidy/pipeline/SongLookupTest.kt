package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import ng.tshia.tiggidytaggidy.core.Edition
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.identify.GenreLookup
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SinkResult
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * "Look for suggestions" (SPEC-suggestions 17, app-shell-78) over the real memories, rows and index
 * with a scripted step in the place of `Pipeline`: what it asks again, what it keeps, what it
 * tells, the claim, and what its own changes start (nothing).
 */
@RunWith(RobolectricTestRunner::class)
class SongLookupTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val suggestions by lazy { Suggestions(db, File(folder.root, "suggestions")) }
    private val pipeline = PipelineMemory(db)
    private val identities = IdentityMemory(db)
    private val covers = CoverMemory(db)
    private val genres = GenreMoodMemory(db)
    private val index = SongIndex(db)
    private val queue = SongQueue(db)
    private val differs by lazy {
        TagDiffers(identities, suggestions, Declined(db), genres, index::get) { index.all() }
    }

    private val row: IndexedSong by lazy {
        TestRows.complete(1).also {
            index.put(it)
            queue.enqueue("v", listOf(entryOf(it)), 1)
        }
    }

    private fun entryOf(row: IndexedSong) =
        Song(row.uri, "Music/", row.displayName, "audio/flac", 1, 1)

    private val song
        get() = entryOf(row)

    private var breaker = ServiceBreaker()
    private var lyricsLater = LyricsLater()
    private var askedForGenre = mutableListOf<Pair<String, String?>>()
    private var genreAnswer: GenreLookup = GenreLookup.Answer(listOf("Dream Pop"))
    private var wantsGenre = true
    private var steps = 0
    private var judged = 0

    /** What the step does to the stores of the song, when it runs. */
    private var step: suspend (Song) -> SinkResult = { SinkResult.DONE }

    private val lock = Mutex()
    private var claimTaken = true

    private val lookup by lazy {
        SongLookup(
            parts = {
                LookupParts(
                    { song ->
                        steps++
                        step(song)
                    },
                    breaker,
                    lyricsLater,
                ) { recording, group ->
                    askedForGenre += recording to group
                    genreAnswer.also {
                        if (it is GenreLookup.TryLater) {
                            breaker.guard(
                                Service.MUSICBRAINZ_GENRE,
                                { _: GenreLookup -> it.reason },
                                { GenreLookup.TryLater(it) },
                            ) {
                                it
                            }
                        }
                    }
                }
            },
            pipeline = pipeline,
            identities = identities,
            covers = covers,
            genres = genres,
            suggestions = suggestions,
            indexed = index::get,
            genreWanted = { wantsGenre },
            judge = {
                judged++
                differs.sync(it)
            },
            exclusively = { work ->
                if (!claimTaken || !lock.tryLock()) {
                    null
                } else {
                    try {
                        work()
                    } finally {
                        lock.unlock()
                    }
                }
            },
        )
    }

    @After fun tearDown() = db.close()

    private fun lookUp(): LookedUp = runBlocking { lookup.lookUp(song) }

    private fun put(
        item: SuggestionItem,
        after: String,
        kind: SuggestionKind = SuggestionKind.FILLS,
        stamp: FileStamp = row.stamp,
    ) {
        suggestions.put(Suggestion(row.uri, stamp, item, kind, null, after, "musicbrainz", true))
    }

    /**
     * Found at MusicBrainz in the form of release 7: the song's own album and editions are held.
     */
    private fun recognised(withEditions: Boolean = true) =
        Recalled.Found(
            Identity(
                "rec-1",
                "Title",
                "Artist",
                Release("x", "grp-1", "Album", 1999u, 7u),
                Via.TEXT,
                emptyList(),
                editions = if (withEditions) listOf(Edition(1999u, 7u, false)) else emptyList(),
            ),
        )

    private fun moveToNewStamp(): FileStamp {
        val after = row.stamp.copy(size = row.stamp.size + 10)
        Suggestions.moveRows(db, row.uri, row.stamp, after)
        index.put(row.copy(stamp = after))
        return after
    }

    @Test
    fun rowsThatAreNewAreCountedAndWhatWaitedBeforeIsNot() {
        row
        put(SuggestionItem.LYRICS, "waiting")
        step = {
            put(SuggestionItem.LYRICS, "waiting")
            put(SuggestionItem.ALBUM, "Other", SuggestionKind.DIFFERS)
            put(SuggestionItem.TRACK, "3", SuggestionKind.DIFFERS)
            SinkResult.DONE
        }
        assertEquals(LookedUp.Found(2, written = false, unanswered = null), lookUp())
        assertEquals(1, steps)
    }

    @Test
    fun nothingNewIsNothingToSuggestEvenWhenRowsWait() {
        row
        put(SuggestionItem.LYRICS, "waiting")
        assertEquals(LookedUp.NothingToSuggest, lookUp())
    }

    @Test
    fun aWriteInTheAutomaticModeIsToldAndTheRowsThatWentAlongWithTheStampAreNotNew() {
        row
        put(SuggestionItem.YEAR, "2001", SuggestionKind.DIFFERS)
        step = {
            moveToNewStamp()
            SinkResult.DONE
        }
        assertEquals(LookedUp.Found(0, written = true, unanswered = null), lookUp())
        // The row went along with the file and is no news.
        assertEquals(1, suggestions.all(row.uri).size)
    }

    @Test
    fun whatAServiceDidNotGiveIsAskedAgainAndWhatTheOwnerSaidStays() {
        row
        pipeline.remember(row.uri, row.stamp, Memory.NoLyrics(2u, 100))
        identities.remember(row.uri, row.stamp, Recalled.Unsure("two answers"))
        covers.remember(row.uri, row.stamp, CoverRecalled.NoneFound(1u, 100))
        genres.remember(
            row.uri,
            row.stamp,
            genre = Field.asked(),
            mood = Field.found(listOf("Calm")),
        )
        put(SuggestionItem.LYRICS, "waiting")
        Declined(db).decline(row.uri, SuggestionItem.GENRE, "[\"Pop\"]", "Rock")
        var seen: List<Any?> = emptyList()
        step = {
            seen =
                listOf(
                    pipeline.recall(row.uri, row.stamp),
                    identities.recall(row.uri, row.stamp),
                    covers.recall(row.uri, row.stamp),
                    genres.recall(row.uri, row.stamp).genre.state,
                )
            SinkResult.DONE
        }
        lookUp()
        assertEquals(
            listOf<Any?>(Memory.New, Recalled.New, CoverRecalled.New, FieldState.NotYet),
            seen,
        )
        // A mood that was heard stays, a waiting row stays, a no stays.
        assertEquals(listOf("Calm"), genres.recall(row.uri, row.stamp).mood.values)
        assertEquals(1, suggestions.all(row.uri).size)
        assertEquals(1, Declined(db).of(row.uri).size)
    }

    @Test
    fun anAnswerThatHoldsIsLeftAloneAndOneFromBeforeReleaseSevenIsAskedAgain() {
        row
        identities.remember(row.uri, row.stamp, recognised())
        covers.remember(row.uri, row.stamp, CoverRecalled.Done(null))
        pipeline.remember(row.uri, row.stamp, Memory.Waiting("plain text"))
        genres.remember(row.uri, row.stamp, genre = Field.found(listOf("Pop"), GenreSource.HEARD))
        lookUp()
        assertTrue(identities.recall(row.uri, row.stamp) is Recalled.Found)
        assertEquals(CoverRecalled.Done(null), covers.recall(row.uri, row.stamp))
        assertEquals(Memory.Waiting("plain text"), pipeline.recall(row.uri, row.stamp))
        assertEquals(FieldState.Found, genres.recall(row.uri, row.stamp).genre.state)
        identities.remember(row.uri, row.stamp, recognised(withEditions = false))
        lookUp()
        assertEquals(Recalled.New, identities.recall(row.uri, row.stamp))
    }

    @Test
    fun aSongTheJobLeavesAloneIsNotLookedUp() {
        row
        pipeline.remember(row.uri, row.stamp, Memory.Failed)
        assertEquals(LookedUp.LeftAlone, lookUp())
        pipeline.remember(row.uri, row.stamp, Memory.New)
        pipeline.rememberTakenBack(row.uri, row.stamp)
        assertEquals(LookedUp.LeftAlone, lookUp())
        // An undo that began and whose stamp is not known yet (the process died) counts too.
        pipeline.remember(row.uri, row.stamp, Memory.New)
        pipeline.rememberTakingBack(row.uri)
        assertEquals(LookedUp.LeftAlone, lookUp())
        assertEquals(0, steps)
    }

    @Test
    fun withoutTheClaimNothingIsAskedOrForgotten() {
        row
        pipeline.remember(row.uri, row.stamp, Memory.NoLyrics(2u, 100))
        claimTaken = false
        assertEquals(LookedUp.Busy, lookUp())
        assertEquals(0, steps)
        assertEquals(Memory.NoLyrics(2u, 100), pipeline.recall(row.uri, row.stamp))
    }

    @Test
    fun aServiceThatDidNotAnswerIsToldAndNothingIsReportedFoundForIt() {
        row
        step = {
            breakerNote(Service.MUSICBRAINZ, "HTTP 503")
            SinkResult.SKIPPED
        }
        assertEquals(LookedUp.CouldNotAsk("MusicBrainz", noNetwork = false), lookUp())
        step = {
            breakerNote(Service.LRCLIB, "network: Unable to resolve host")
            SinkResult.NOT_READY
        }
        breaker = ServiceBreaker()
        assertEquals(LookedUp.CouldNotAsk("LRCLIB", noNetwork = true), lookUp())
    }

    @Test
    fun whatWasFoundComesFirstAndTheServiceThatDidNotAnswerIsNamedBesideIt() {
        row
        step = {
            put(SuggestionItem.ALBUM, "Other", SuggestionKind.DIFFERS)
            breakerNote(Service.COVER_ARCHIVE, "HTTP 503")
            SinkResult.SKIPPED
        }
        assertEquals(LookedUp.Found(1, written = false, unanswered = "Cover Art Archive"), lookUp())
    }

    @Test
    fun lyricsThatWaitForLrclibCountAsAServiceThatDidNotAnswer() {
        row
        step = {
            lyricsLater.add(row.uri)
            SinkResult.SKIPPED
        }
        assertEquals(LookedUp.CouldNotAsk("LRCLIB", noNetwork = false), lookUp())
    }

    @Test
    fun theOtherEndsAreToldWithoutChangingAnythingElse() {
        step = { SinkResult.IO_ERROR }
        row
        assertEquals(LookedUp.Failed, lookUp())
        step = { error("the core panicked") }
        assertEquals(LookedUp.Failed, lookUp())
        step = { SinkResult.NOT_READY }
        assertEquals(LookedUp.NotAllowed, lookUp())
        // No write grant: the same words as for a write that is not allowed.
        step = { SinkResult.WAITS }
        assertEquals(LookedUp.NotAllowed, lookUp())
        step = {
            index.delete(row.uri)
            SinkResult.DONE
        }
        assertEquals(LookedUp.Gone, lookUp())
        // And a song the index does not know is gone before anything is asked.
        steps = 0
        assertEquals(LookedUp.Gone, lookUp())
        assertEquals(0, steps)
    }

    @Test
    fun aGenreBesideTheFilesPreciseGenreIsAskedOnceAndRememberedAsMusicBrainzsWithNothingWritten() {
        row
        identities.remember(row.uri, row.stamp, recognised())
        val result = lookUp()
        assertEquals(listOf("rec-1" to "grp-1"), askedForGenre)
        val kept = genres.recall(row.uri, row.stamp).genre
        assertEquals(FieldState.Found, kept.state)
        assertEquals(GenreSource.MUSICBRAINZ, kept.source)
        assertEquals(listOf("Dream Pop"), kept.values)
        // The judging ran, so the difference shows: never ticked, source MusicBrainz.
        val differs = suggestions.all(row.uri).single { it.item == SuggestionItem.GENRE }
        assertEquals(SuggestionKind.DIFFERS, differs.kind)
        assertFalse(differs.ticked)
        assertEquals("Shoegaze", differs.before)
        assertEquals(LookedUp.Found(1, written = false, unanswered = null), result)
        // Asked again, it does not ask twice.
        lookUp()
        assertEquals(1, askedForGenre.size)
    }

    @Test
    fun noGenreIsAskedWhereTheStepOrTheBarOrWhatIsKnownSaysNo() {
        row
        identities.remember(row.uri, row.stamp, recognised())
        wantsGenre = false
        lookUp()
        wantsGenre = true
        genres.remember(row.uri, row.stamp, genre = Field.found(listOf("Pop"), GenreSource.HEARD))
        lookUp()
        // A file that misses a precise genre is the step's: no request of this lookup's own.
        index.put(row.copy(genre = null))
        genres.forget(row.uri)
        lookUp()
        index.put(row)
        // Not recognised: nothing to ask with.
        identities.remember(row.uri, row.stamp, Recalled.NotFound(1u, 100))
        lookUp()
        assertEquals(emptyList<Pair<String, String?>>(), askedForGenre)
    }

    @Test
    fun aGenreMusicBrainzHasNoneForIsRememberedAsAskedAndAServiceThatFailsLeavesNothing() {
        row
        identities.remember(row.uri, row.stamp, recognised())
        genreAnswer = GenreLookup.TryLater("MusicBrainz genres: HTTP 503")
        val failed = lookUp()
        assertEquals(FieldState.NotYet, genres.recall(row.uri, row.stamp).genre.state)
        assertEquals(LookedUp.CouldNotAsk("MusicBrainz genres", noNetwork = false), failed)
        genreAnswer = GenreLookup.Answer(emptyList())
        lookUp()
        assertEquals(FieldState.Asked, genres.recall(row.uri, row.stamp).genre.state)
        assertTrue(suggestions.all(row.uri).none { it.item == SuggestionItem.GENRE })
    }

    @Test
    fun leavingWhileItRunsEndsTheLookupFreesTheClaimAndTheNextOneWorks() {
        row
        val started = CompletableDeferred<Unit>()
        val never = CompletableDeferred<Unit>()
        step = {
            started.complete(Unit)
            never.await()
            SinkResult.DONE
        }
        runBlocking {
            val job = launch { lookup.lookUp(song) }
            started.await()
            // A second one meanwhile finds the claim taken.
            assertEquals(LookedUp.Busy, lookup.lookUp(song))
            job.cancelAndJoin()
        }
        step = { SinkResult.DONE }
        assertEquals(LookedUp.NothingToSuggest, lookUp())
    }

    @Test
    fun itsOwnWritesAndRowsStartNothingAndAreJudgedOnce() {
        row
        val queued = queue.queuedUris()
        step = {
            put(SuggestionItem.ALBUM, "Other", SuggestionKind.DIFFERS)
            moveToNewStamp()
            SinkResult.DONE
        }
        lookUp()
        // One step, one judging of the song; the queue is as it was (no row went in, none out).
        assertEquals(1, steps)
        assertEquals(1, judged)
        assertEquals(queued, queue.queuedUris())
        // Looking again is the owner's tap again, and only that.
        step = { SinkResult.DONE }
        lookUp()
        assertEquals(2, judged)
    }

    private fun breakerNote(service: Service, reason: String) {
        breaker.guard(
            service,
            { _: String -> reason },
            { it },
        ) {
            "x"
        }
    }
}
