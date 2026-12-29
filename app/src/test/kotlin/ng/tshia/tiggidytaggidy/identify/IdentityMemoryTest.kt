package ng.tshia.tiggidytaggidy.identify

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Edition
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.Suggestion
import ng.tshia.tiggidytaggidy.core.SuggestionKind
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.dropLeftOut
import ng.tshia.tiggidytaggidy.library.dropMoreTags
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What `identify` remembers per song and file (SPEC-identify rule 8). */
@RunWith(RobolectricTestRunner::class)
class IdentityMemoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val name = "identity-test-${System.nanoTime()}.db"
    private lateinit var db: QueueDatabase
    private lateinit var memory: IdentityMemory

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

    private fun uri(id: Int) = Uri.parse("content://media/external/audio/media/$id")

    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val written = FileStamp(1_200, 1_700_000_100, 43)

    private val identity =
        Identity(
            "r",
            "Song",
            "Band",
            Release("x", "g", "LP", 1990u, 3u),
            Via.TEXT,
            emptyList(),
        )

    @Test
    fun eachOutcomeIsRecalledForTheFileAsItWas() {
        val outcomes =
            listOf(
                Recalled.Found(identity),
                Recalled.Unsure("only without the version"),
                Recalled.NotFound(2u, 20_000),
            )
        for (outcome in outcomes) {
            memory.remember(uri(1), stamp, outcome)
            assertEquals(outcome, memory.recall(uri(1), stamp))
        }
        assertEquals(Recalled.New, memory.recall(uri(1), stamp.copy(generationModified = 44)))
        assertEquals(Recalled.New, memory.recall(uri(2), stamp))
    }

    @Test
    fun theAppsOwnWriteMovesTheMemoryWithTheStamp() {
        memory.remember(uri(1), stamp, Recalled.Found(identity))
        memory.follow(uri(1), stamp, written)
        assertEquals(Recalled.Found(identity), memory.recall(uri(1), written))
        assertEquals(Recalled.New, memory.recall(uri(1), stamp))
    }

    @Test
    fun aWriteOverAnotherFileThanTheRememberedOneMovesNothing() {
        val other = stamp.copy(size = 999)
        memory.remember(uri(1), other, Recalled.Found(identity))
        memory.follow(uri(1), stamp, written)
        assertEquals(Recalled.New, memory.recall(uri(1), written))
        assertEquals(Recalled.Found(identity), memory.recall(uri(1), other))
    }

    @Test
    fun retryForgetsTheSong() {
        memory.remember(uri(1), stamp, Recalled.Found(identity))
        memory.remember(uri(2), stamp, Recalled.Found(identity))
        memory.forget(uri(1))
        assertEquals(Recalled.New, memory.recall(uri(1), stamp))
        assertEquals(Recalled.Found(identity), memory.recall(uri(2), stamp))
    }

    @Test
    fun rememberingNewForgetsTheSong() {
        memory.remember(uri(1), stamp, Recalled.Found(identity))
        memory.remember(uri(1), stamp, Recalled.New)
        assertEquals(Recalled.New, memory.recall(uri(1), stamp))
    }

    @Test
    fun aNewKeyGivesEverySongNotFoundANewChanceAndNoOther() {
        memory.remember(uri(1), stamp, Recalled.NotFound(3u, 20_000))
        memory.remember(uri(2), stamp, Recalled.Found(identity))
        memory.remember(uri(3), stamp, Recalled.Unsure("two ways disagree"))
        assertEquals(1, memory.newChanceForNotFound())
        assertEquals(Recalled.New, memory.recall(uri(1), stamp))
        assertEquals(Recalled.Found(identity), memory.recall(uri(2), stamp))
        assertEquals(Recalled.Unsure("two ways disagree"), memory.recall(uri(3), stamp))
    }

    @Test
    fun theUpgradeFromVersionTenKeepsTheSongsAndAddsTheTable() {
        db.writableDatabase.execSQL(
            "INSERT INTO pipeline (uri, size, date_modified, generation_modified, outcome) " +
                "VALUES ('${uri(1)}', 1000, 1700000000, 42, 'no_lyrics')",
        )
        db.writableDatabase.execSQL("DROP TABLE identity")
        db.writableDatabase.execSQL("DROP TABLE cover")
        db.writableDatabase.execSQL("ALTER TABLE song_index DROP COLUMN explicit")
        db.writableDatabase.execSQL("DROP TABLE tempo")
        db.writableDatabase.execSQL("DROP TABLE genre_mood")
        db.writableDatabase.execSQL("DROP TABLE suggestions")
        db.writableDatabase.execSQL("DROP TABLE declined")
        db.writableDatabase.execSQL("DROP TABLE run_journal")
        db.writableDatabase.execSQL("ALTER TABLE undo DROP COLUMN changes")
        db.writableDatabase.execSQL("ALTER TABLE songs DROP COLUMN requeues")
        dropLeftOut(db.writableDatabase)
        dropMoreTags(db.writableDatabase)
        db.writableDatabase.execSQL("DROP TABLE quality_check")
        db.writableDatabase.execSQL("DROP TABLE covers_found")
        db.writableDatabase.execSQL("ALTER TABLE pipeline DROP COLUMN later_failures")
        db.writableDatabase.execSQL("ALTER TABLE pipeline DROP COLUMN later_day")
        db.writableDatabase.version = 10
        db.close()
        db = QueueDatabase(context, name)
        memory = IdentityMemory(db)
        db.readableDatabase.rawQuery("SELECT COUNT(*) FROM pipeline", null).use {
            it.moveToFirst()
            assertEquals(1, it.getInt(0))
        }
        memory.remember(uri(1), stamp, Recalled.Found(identity))
        assertEquals(Recalled.Found(identity), memory.recall(uri(1), stamp))
    }

    @Test
    fun theUpgradeToVersionFourteenForgetsOnlyWhatIsNowSearchedInAnotherWay() {
        val unsure = Recalled.Unsure("the sound and the tags name different recordings")
        memory.remember(uri(1), stamp, Recalled.Found(identity))
        memory.remember(uri(2), stamp, Recalled.Found(identity.copy(release = null)))
        memory.remember(uri(3), stamp, Recalled.NotFound(3u, 20_000))
        memory.remember(uri(4), stamp, unsure)
        val covers = CoverMemory(db)
        covers.remember(uri(1), stamp, CoverRecalled.KeptByOwner)
        covers.remember(uri(2), stamp, CoverRecalled.NoneFound(2u, 20_000))
        covers.remember(uri(3), stamp, CoverRecalled.Done("Hits (1999)"))
        // Recognised with a release the archive has no cover of: the others are looked for now.
        memory.remember(uri(5), stamp, Recalled.Found(identity))
        covers.remember(uri(5), stamp, CoverRecalled.NoneFound(1u, 20_000))
        db.writableDatabase.execSQL("DROP TABLE genre_mood")
        db.writableDatabase.execSQL("DROP TABLE suggestions")
        db.writableDatabase.execSQL("DROP TABLE declined")
        db.writableDatabase.execSQL("DROP TABLE run_journal")
        db.writableDatabase.execSQL("ALTER TABLE undo DROP COLUMN changes")
        db.writableDatabase.execSQL("ALTER TABLE songs DROP COLUMN requeues")
        dropLeftOut(db.writableDatabase)
        dropMoreTags(db.writableDatabase)
        db.writableDatabase.execSQL("DROP TABLE quality_check")
        db.writableDatabase.execSQL("DROP TABLE covers_found")
        db.writableDatabase.execSQL("ALTER TABLE pipeline DROP COLUMN later_failures")
        db.writableDatabase.execSQL("ALTER TABLE pipeline DROP COLUMN later_day")
        db.writableDatabase.version = 13
        db.close()
        db = QueueDatabase(context, name)
        memory = IdentityMemory(db)
        assertEquals(
            listOf(Recalled.Found(identity), Recalled.New, Recalled.New, unsure, Recalled.New),
            (1..5).map { memory.recall(uri(it), stamp) },
        )
        assertEquals(
            listOf(CoverRecalled.KeptByOwner, CoverRecalled.New, CoverRecalled.Done("Hits (1999)")),
            (1..3).map { CoverMemory(db).recall(uri(it), stamp) },
        )
    }

    @Test
    fun aSuggestionIsRecalledWithItsSongAndGoesAlongWithTheAppsOwnWrite() {
        for (kind in SuggestionKind.entries) {
            val suggested =
                Recalled.NotFound(1u, 20_000, Suggestion("It's \"Über\"", "Band & Söhne", kind))
            memory.remember(uri(1), stamp, suggested)
            assertEquals(suggested, memory.recall(uri(1), stamp))
            memory.follow(uri(1), stamp, written)
            assertEquals(suggested, memory.recall(uri(1), written))
            memory.forget(uri(1))
        }
    }

    @Test
    fun aSongFoundLaterForgetsItsSuggestion() {
        val suggestion = Suggestion("Song", "Band", SuggestionKind.MISSPELT)
        memory.remember(uri(1), stamp, Recalled.NotFound(1u, 20_000, suggestion))
        memory.remember(uri(1), stamp, Recalled.NotFound(2u, 20_007))
        assertEquals(Recalled.NotFound(2u, 20_007), memory.recall(uri(1), stamp))
    }

    @Test
    fun theSongsThatMayHaveANameToSuggestAreListedWithTheirFile() {
        val suggested = Recalled.NotFound(1u, 20_000, Suggestion("S", "B", SuggestionKind.SWAPPED))
        val heard = Recalled.Found(identity.copy(via = Via.FINGERPRINT))
        memory.remember(uri(1), stamp, suggested)
        memory.remember(uri(2), written, heard)
        // Nothing to suggest: found by its tags, not found without a suggestion, not sure.
        memory.remember(uri(3), stamp, Recalled.Found(identity.copy(via = Via.TEXT)))
        memory.remember(uri(4), stamp, Recalled.Found(identity.copy(via = Via.BOTH)))
        memory.remember(uri(5), stamp, Recalled.NotFound(1u, 20_000))
        memory.remember(uri(6), stamp, Recalled.Unsure("two fit"))
        assertEquals(
            mapOf(uri(1) to (stamp to suggested), uri(2) to (written to heard)),
            memory.suggesting(),
        )
    }

    @Test
    fun theEditionsAndTheAlbumASongWouldHaveAreRememberedWithTheIdentity() {
        val full =
            identity.copy(
                release = null,
                ownAlbum = Release("y", "h", "Other", 1991u, 4u),
                editions = listOf(Edition(1990u, 3u, false), Edition(null, 5u, true)),
            )
        memory.remember(uri(1), stamp, Recalled.Found(full))
        assertEquals(Recalled.Found(full), memory.recall(uri(1), stamp))
    }

    @Test
    fun everySongRecognisedIsListedWithItsFile() {
        val found = Recalled.Found(identity)
        memory.remember(uri(1), stamp, found)
        memory.remember(uri(2), written, Recalled.Found(identity.copy(via = Via.FINGERPRINT)))
        memory.remember(uri(3), stamp, Recalled.NotFound(1u, 20_000))
        memory.remember(uri(4), stamp, Recalled.Unsure("two fit"))
        assertEquals(
            mapOf(
                uri(1) to (stamp to identity),
                uri(2) to (written to identity.copy(via = Via.FINGERPRINT)),
            ),
            memory.found(),
        )
    }
}
