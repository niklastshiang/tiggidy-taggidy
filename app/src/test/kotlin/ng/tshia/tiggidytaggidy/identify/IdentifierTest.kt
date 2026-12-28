package ng.tshia.tiggidytaggidy.identify

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Choice
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.SongClues
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.SongTags
import ng.tshia.tiggidytaggidy.core.Suggestion
import ng.tshia.tiggidytaggidy.core.SuggestionKind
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
            search = { clues, heard ->
                asked += clues
                passedOn += heard
                answers.removeAt(0)
            },
            memory = memory,
            today = { today },
        )
    }

    private val passedOn = mutableListOf<String?>()
    private val lookedUp = mutableListOf<Pair<String, Long>>()
    private val acoustIdAnswers = mutableListOf<AcoustIdResult>()

    /** An `Identifier` with the owner's AcoustID key: it can look a fingerprint up. */
    private val listening by lazy {
        Identifier(
            search = { clues, heard ->
                asked += clues
                passedOn += heard
                answers.removeAt(0)
            },
            memory = memory,
            today = { today },
            lookUp = {
                { fingerprint, seconds ->
                    lookedUp += fingerprint to seconds
                    acoustIdAnswers.removeAt(0)
                }
            },
        )
    }

    private var acoustIdDown: String? = null

    /** The owner's key is there, and a door in front of AcoustID that [acoustIdDown] closes. */
    private val behindADoor by lazy {
        Identifier(
            search = { clues, heard ->
                asked += clues
                passedOn += heard
                answers.removeAt(0)
            },
            memory = memory,
            today = { today },
            lookUp = {
                { fingerprint, seconds ->
                    lookedUp += fingerprint to seconds
                    acoustIdAnswers.removeAt(0)
                }
            },
            acoustIdDown = { acoustIdDown },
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
            tags = SongTags(title, artist, "LP", null, durationMs, LyricsState(null, null, false)),
            albumArtist = null,
            year = null,
            trackNumber = null,
            genre = null,
            mood = null,
            bpm = null,
            cover = null,
            explicit = false,
            file = FileFacts(Codec.MP3, 128u, 44_100u, null, 2u),
        )

    @Test
    fun whileAcoustIdIsDownNoFingerprintIsWantedAndTheSongWaitsInsteadOfBeingSearchedByText() {
        acoustIdDown = "AcoustID: HTTP 503"
        assertEquals(false, behindADoor.wantsFingerprint(song.uri, stamp))
        // The text search would still be wanted: only the fingerprint is not.
        assertEquals(true, behindADoor.wantsSearch(song.uri, stamp))
        assertEquals(
            Identified.TryLater("AcoustID: HTTP 503"),
            behindADoor.identify(song, stamp, details(), fingerprint = null),
        )
        assertEquals(emptyList<SongClues>(), asked)
        assertEquals(emptyList<Pair<String, Long>>(), lookedUp)
        // Nothing is remembered for it: when the door opens, the song is asked as a new one.
        acoustIdDown = null
        assertEquals(true, behindADoor.wantsFingerprint(song.uri, stamp))
    }

    @Test
    fun aSongRememberedIsAnsweredEvenWhileAcoustIdIsDown() {
        answers += SearchResult.Answer(Choice.Match(identity))
        acoustIdAnswers += AcoustIdResult.UserKeyRequired
        behindADoor.identify(song, stamp, details(), fingerprint = "fp")
        acoustIdDown = "AcoustID: HTTP 503"
        assertEquals(Identified.Known(identity), behindADoor.identify(song, stamp, details()))
    }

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
    fun aFingerprintIsLookedUpFirstAndWhatWasHeardGoesWithTheSearch() {
        acoustIdAnswers += AcoustIdResult.Answer("heard")
        answers += SearchResult.Answer(Choice.Match(identity.copy(via = Via.BOTH)))
        val result = listening.identify(song, stamp, details(), fingerprint = "AQAA")
        assertEquals(Identified.Known(identity.copy(via = Via.BOTH)), result)
        assertEquals(listOf("AQAA" to 200L), lookedUp)
        assertEquals(listOf<String?>("heard"), passedOn)
    }

    @Test
    fun withoutAFingerprintNothingIsLookedUp() {
        answers += SearchResult.Answer(Choice.NotFound)
        listening.identify(song, stamp, details())
        assertEquals(emptyList<Pair<String, Long>>(), lookedUp)
        assertEquals(listOf<String?>(null), passedOn)
    }

    @Test
    fun aSongWithoutALengthIsNotLookedUp() {
        answers += SearchResult.Answer(Choice.NotFound)
        listening.identify(song, stamp, details(durationMs = 0u), fingerprint = "AQAA")
        assertEquals(emptyList<Pair<String, Long>>(), lookedUp)
    }

    @Test
    fun noAnswerFromAcoustIdEndsTheRunForNowWithoutASearch() {
        acoustIdAnswers += AcoustIdResult.TryLater("HTTP 503")
        val result = listening.identify(song, stamp, details(), fingerprint = "AQAA")
        assertEquals(Identified.TryLater("HTTP 503"), result)
        assertEquals(0, asked.size)
        assertEquals(Recalled.New, memory.recall(song.uri, stamp))
    }

    @Test
    fun aRefusedUserKeyLeavesTheTextSearch() {
        acoustIdAnswers += AcoustIdResult.UserKeyRequired
        answers += SearchResult.Answer(Choice.Match(identity))
        val result = listening.identify(song, stamp, details(), fingerprint = "AQAA")
        assertEquals(Identified.Known(identity), result)
        assertEquals(listOf<String?>(null), passedOn)
    }

    @Test
    fun aFingerprintAcoustIdRefusesLeavesTheTextSearch() {
        acoustIdAnswers += AcoustIdResult.Refused("AcoustID error 3 (HTTP 400)")
        answers += SearchResult.Answer(Choice.Match(identity))
        val result = listening.identify(song, stamp, details(), fingerprint = "AQAA")
        assertEquals(Identified.Known(identity), result)
        assertEquals(listOf<String?>(null), passedOn)
    }

    @Test
    fun aKeyConnectedAfterTheIdentifierWasMadeIsUsed() {
        // The job keeps its Identifier for the process; the owner connects a key meanwhile.
        var connected: ((String, Long) -> AcoustIdResult)? = null
        val identifier =
            Identifier(
                { _, heard ->
                    passedOn += heard
                    answers.removeAt(0)
                },
                memory,
                { today },
                lookUp = { connected },
            )
        assertEquals(false, identifier.wantsFingerprint(song.uri, stamp))
        connected = { _, _ -> AcoustIdResult.Answer("heard") }
        assertEquals(true, identifier.wantsFingerprint(song.uri, stamp))
        answers += SearchResult.Answer(Choice.Match(identity))
        identifier.identify(song, stamp, details(), fingerprint = "AQAA")
        assertEquals(listOf<String?>("heard"), passedOn)
    }

    @Test
    fun aUserKeyNoLongerAcceptedLeavesTheTextSearch() {
        acoustIdAnswers += AcoustIdResult.UserKeyRefused
        answers += SearchResult.Answer(Choice.Match(identity))
        val result = listening.identify(song, stamp, details(), fingerprint = "AQAA")
        assertEquals(Identified.Known(identity), result)
        assertEquals(listOf<String?>(null), passedOn)
    }

    @Test
    fun onlyASongAboutToBeSearchedWantsAFingerprint() {
        assertEquals(true, listening.wantsFingerprint(song.uri, stamp))
        memory.remember(song.uri, stamp, Recalled.NotFound(1u, today))
        assertEquals(false, listening.wantsFingerprint(song.uri, stamp))
        today += 7
        assertEquals(true, listening.wantsFingerprint(song.uri, stamp))
        memory.remember(song.uri, stamp, Recalled.Found(identity))
        assertEquals(false, listening.wantsFingerprint(song.uri, stamp))
    }

    @Test
    fun withoutTheOwnersKeyNoSongWantsAFingerprint() {
        assertEquals(false, identifier.wantsFingerprint(song.uri, stamp))
    }

    @Test
    fun withoutCluesNothingIsRemembered() {
        answers += SearchResult.NoQuery
        val result = identifier.identify(song, stamp, details(title = null, artist = null))
        assertEquals(Identified.NoClues, result)
        assertEquals(Recalled.New, memory.recall(song.uri, stamp))
    }

    // ---- the names that are only suggested (SPEC-names 6, 7) ----

    private val suggestions = mutableListOf<SuggestResult>()
    private val suggestedFor = mutableListOf<SongClues>()
    private val suggestion = Suggestion("Song", "Band", SuggestionKind.SWAPPED)

    private val suggesting by lazy {
        Identifier(
            search = { clues, _ ->
                asked += clues
                answers.removeAt(0)
            },
            memory = memory,
            today = { today },
            suggest = { clues ->
                suggestedFor += clues
                suggestions.removeAt(0)
            },
        )
    }

    private val swapped = details(title = "Band", artist = "Song")

    private val answeredFor = mutableListOf<Song>()

    private val telling by lazy {
        Identifier(
            search = { clues, _ ->
                asked += clues
                answers.removeAt(0)
            },
            memory = memory,
            today = { today },
            suggest = { suggestions.removeAt(0) },
            answered = { answeredFor += it },
        )
    }

    @Test
    fun theAnswerOfASearchIsToldAfterItWasRemembered() {
        answers += SearchResult.Answer(Choice.NotFound)
        suggestions += SuggestResult.Answer(suggestion)
        telling.identify(song, stamp, swapped)
        assertEquals(listOf(song), answeredFor)
        memory.forget(song.uri)
        answers += SearchResult.Answer(Choice.Match(identity))
        telling.identify(song, stamp, details())
        assertEquals(listOf(song, song), answeredFor)
    }

    @Test
    fun noAnswerAndNothingLookedUpAreNotTold() {
        answers += SearchResult.Answer(Choice.NotFound)
        suggestions += SuggestResult.TryLater("HTTP 503")
        telling.identify(song, stamp, swapped)
        answers += SearchResult.NoQuery
        telling.identify(song, stamp, details(title = null, artist = null))
        // What was remembered already answers without a request: nothing new to tell.
        answers += SearchResult.Answer(Choice.Match(identity))
        telling.identify(song, stamp, details())
        assertEquals(1, answeredFor.size)
        telling.identify(song, stamp, details())
        assertEquals(1, answeredFor.size)
    }

    @Test
    fun aSongNotFoundIsSearchedOnceMoreAndTheSuggestionRemembered() {
        answers += SearchResult.Answer(Choice.NotFound)
        suggestions += SuggestResult.Answer(suggestion)
        assertEquals(Identified.NotFound, suggesting.identify(song, stamp, swapped))
        assertEquals(asked, suggestedFor)
        assertEquals(Recalled.NotFound(1u, 20_000, suggestion), memory.recall(song.uri, stamp))
        // Not asked again while the song is not searched again.
        assertEquals(Identified.NotFound, suggesting.identify(song, stamp, swapped))
        assertEquals(1, suggestedFor.size)
    }

    @Test
    fun aSongNotFoundWithNothingLikeItIsRememberedWithoutASuggestion() {
        answers += SearchResult.Answer(Choice.NotFound)
        suggestions += SuggestResult.Answer(null)
        assertEquals(Identified.NotFound, suggesting.identify(song, stamp, swapped))
        assertEquals(Recalled.NotFound(1u, 20_000), memory.recall(song.uri, stamp))
    }

    @Test
    fun aSongFoundOrUnsureIsNotSearchedOnceMore() {
        answers += SearchResult.Answer(Choice.Match(identity))
        suggesting.identify(song, stamp, details())
        memory.forget(song.uri)
        answers += SearchResult.Answer(Choice.Unsure("two fit"))
        suggesting.identify(song, stamp, details())
        assertEquals(emptyList<SongClues>(), suggestedFor)
    }

    @Test
    fun aSearchForASuggestionWithoutAnAnswerLeavesTheSongForLater() {
        answers += SearchResult.Answer(Choice.NotFound)
        suggestions += SuggestResult.TryLater("HTTP 503")
        assertEquals(Identified.TryLater("HTTP 503"), suggesting.identify(song, stamp, swapped))
        assertEquals(Recalled.New, memory.recall(song.uri, stamp))
    }

    @Test
    fun whenTheSongIsSearchedAgainItsSuggestionIsSearchedAgainToo() {
        answers += SearchResult.Answer(Choice.NotFound)
        answers += SearchResult.Answer(Choice.NotFound)
        suggestions += SuggestResult.Answer(suggestion)
        suggestions += SuggestResult.Answer(null)
        suggesting.identify(song, stamp, swapped)
        today += 7
        suggesting.identify(song, stamp, swapped)
        assertEquals(2, suggestedFor.size)
        assertEquals(Recalled.NotFound(2u, 20_007), memory.recall(song.uri, stamp))
    }

    @Test
    fun whatIsRememberedOfASongSaysWhatToSuggestForIt() {
        val clues = SongClues("Band", "Song", null, 200_000u, "a.mp3")
        assertEquals(suggestion, Recalled.NotFound(1u, 20_000, suggestion).suggestion(clues))
        assertEquals(null, Recalled.NotFound(1u, 20_000).suggestion(clues))
        assertEquals(null, Recalled.New.suggestion(clues))
        assertEquals(null, Recalled.Unsure("two fit").suggestion(clues))
        // Recognised by its sound alone, under another name than its tags.
        val heard = Recalled.Found(identity.copy(via = Via.FINGERPRINT))
        assertEquals(
            Suggestion("Song", "Band", SuggestionKind.HEARD),
            heard.suggestion(SongClues("Track 7", "Various", null, 200_000u, "a.mp3")),
        )
        assertEquals(null, heard.suggestion(SongClues("song", "BAND", null, 200_000u, "a.mp3")))
        assertEquals(null, Recalled.Found(identity).suggestion(clues))
    }

    private fun release(
        group: String = "g",
        track: UInt? = 3u,
        albumArtist: String? = null,
        disc: UInt? = null,
    ) = Release("x", group, "LP", 1990u, track, albumArtist = albumArtist, discNumber = disc)

    private val old = identity.copy(release = release())

    private fun answered(release: Release) =
        SearchResult.Answer(
            Choice.Match(identity.copy(release = release, via = Via.BOTH, knowsDiscs = true)),
        )

    private fun askedForDiscs() = identifier.identify(song, stamp, details(), discs = true)

    @Test
    fun aSongRecognisedBeforeTheDiscsIsSearchedOnceMoreForThemAndStaysWhatItWas() {
        memory.remember(song.uri, stamp, Recalled.Found(old))
        assertEquals(false, identifier.wantsSearch(song.uri, stamp))
        assertEquals(true, identifier.wantsSearch(song.uri, stamp, discs = true))
        answers += answered(release(albumArtist = "Various Artists", disc = 2u))
        val known =
            old.copy(
                release = release(albumArtist = "Various Artists", disc = 2u),
                knowsDiscs = true,
            )
        // Only the two are taken over: how it was recognised, and all else, stays.
        assertEquals(Identified.Known(known), askedForDiscs())
        assertEquals(Recalled.Found(known), memory.recall(song.uri, stamp))
        assertEquals(false, identifier.wantsSearch(song.uri, stamp, discs = true))
        assertEquals(Identified.Known(known), askedForDiscs())
        assertEquals(1, asked.size)
    }

    @Test
    fun withoutTheTwoOnTheBarARecognisedSongIsNotSearchedAgain() {
        memory.remember(song.uri, stamp, Recalled.Found(old))
        assertEquals(Identified.Known(old), identifier.identify(song, stamp, details()))
        assertEquals(0, asked.size)
    }

    @Test
    fun underAnotherTrackNumberOnlyTheAlbumArtistIsTakenOver() {
        memory.remember(song.uri, stamp, Recalled.Found(old))
        answers += answered(release(track = 9u, albumArtist = "Band", disc = 2u))
        val known = old.copy(release = release(albumArtist = "Band"), knowsDiscs = true)
        assertEquals(Identified.Known(known), askedForDiscs())
    }

    @Test
    fun anAnswerThatIsNoHelpLeavesTheSongAsItWasAndIsNotAskedForAgain() {
        val noHelp =
            listOf(
                answered(release(group = "other", albumArtist = "Various Artists", disc = 1u)),
                SearchResult.Answer(Choice.NotFound),
                SearchResult.Answer(Choice.Unsure("two")),
                SearchResult.NoQuery,
            )
        for (answer in noHelp) {
            memory.remember(song.uri, stamp, Recalled.Found(old))
            answers += answer
            assertEquals(Identified.Known(old.copy(knowsDiscs = true)), askedForDiscs())
            assertEquals(false, identifier.wantsSearch(song.uri, stamp, discs = true))
        }
    }

    @Test
    fun withoutAnAnswerForTheDiscsTheSongIsStillKnownAndStaysDue() {
        memory.remember(song.uri, stamp, Recalled.Found(old))
        answers += SearchResult.TryLater("HTTP 503")
        assertEquals(Identified.Known(old, later = "HTTP 503"), askedForDiscs())
        assertEquals(Recalled.Found(old), memory.recall(song.uri, stamp))
        assertEquals(true, identifier.wantsSearch(song.uri, stamp, discs = true))
    }

    @Test
    fun aSongRecognisedWithoutAReleaseHasNoDiscToAskFor() {
        memory.remember(song.uri, stamp, Recalled.Found(identity))
        assertEquals(false, identifier.wantsSearch(song.uri, stamp, discs = true))
        assertEquals(Identified.Known(identity), askedForDiscs())
    }

    @Test
    fun whatCannotBeWrittenIsDroppedForTheFileAsItIs() {
        val known = old.copy(release = release(albumArtist = "Band", disc = 1u), knowsDiscs = true)
        memory.remember(song.uri, stamp, Recalled.Found(known))
        identifier.leave(song.uri, stamp, albumArtist = false, disc = true)
        assertEquals(
            Recalled.Found(known.copy(release = release(albumArtist = "Band"))),
            memory.recall(song.uri, stamp),
        )
        identifier.leave(song.uri, stamp, albumArtist = true, disc = false)
        assertEquals(
            Recalled.Found(known.copy(release = release())),
            memory.recall(song.uri, stamp),
        )
        identifier.leave(song.uri, written, albumArtist = true, disc = true)
        assertEquals(Recalled.New, memory.recall(song.uri, written))
    }
}
