package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.library.WriteResult
import ng.tshia.tiggidytaggidy.shell.TestRows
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
 * The manual mode's gate against the other holders of a song's stamp, and the store of a plan as
 * one transaction (SPEC-suggestions, "Review of phase 2, races", 1 and 3). Every interleaving is
 * forced by a fake that answers differently the second time it is asked; nothing sleeps.
 */
@RunWith(RobolectricTestRunner::class)
class SuggestionStoreRaceTest {
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val dir by lazy { File(folder.root, "suggestions") }
    private val suggestions by lazy { Suggestions(db, dir) }
    private val declined = Declined(db)
    private val song = Song(TestRows.uri(1), "Music/", "a.mp3", "audio/mpeg", 1, 1)
    private val uri: Uri = TestRows.uri(1)
    private val s1 = FileStamp(10, 20, 30)
    private val s2 = FileStamp(11, 21, 31)

    @After fun tearDown() = db.close()

    /** The stamps the file shows to each look, in order; the last one stays. */
    private var looks = mutableListOf(s1)
    private var gone = false

    /** What the next look at the file throws, when it is not "gone". */
    private var failing: Exception? = null

    private val library =
        object : Library {
            override fun openForReading(song: Song): OpenedSong {
                failing?.let { throw it }
                check(!gone) { "gone" }
                val stamp = if (looks.size > 1) looks.removeAt(0) else looks.first()
                return OpenedSong(
                    song,
                    ParcelFileDescriptor.open(
                        folder.newFile(),
                        ParcelFileDescriptor.MODE_READ_ONLY,
                    ),
                    stamp,
                )
            }

            override suspend fun write(batch: List<SongResult>): WriteOutcome =
                error("the manual mode writes nothing")
        }

    private val live = ActiveWrites()

    private fun gate(store: Suggestions = suggestions) =
        GatedLibrary(
            library,
            { WriteMode.MANUAL },
            SuggestionPlans(store, declined) { null },
            live::whileIdle,
            { u, stamp -> SafetyRows(db).following(u).any { it.stamp == stamp } },
        )

    private fun plan(at: FileStamp = s1, cover: ByteArray? = null) =
        SongResult(
            song,
            at,
            { error("no edit runs here") },
            basic = BasicTags(null, null, "Album", 1999u, null),
            cover = cover,
        )

    private fun put(item: SuggestionItem, at: FileStamp, after: String) =
        suggestions.put(Suggestion(uri, at, item, SuggestionKind.FILLS, null, after, null, true))

    private fun at(stamp: FileStamp) = suggestions.of(uri, stamp).map { it.item to it.after }

    @Test
    fun aSongThatIsBeingWrittenIsNeitherStoredForNorDroppedFor() {
        // Rows of the stamp the writer is moving away from; the file shows the new stamp already.
        put(SuggestionItem.GENRE, s1, "g")
        looks = mutableListOf(s2)
        assertTrue(live.claimWrite(uri))
        val held = runBlocking { gate().write(listOf(plan(s1))) }
        assertEquals(WriteResult.NO_ROOM, held.outcome.results.getValue(uri))
        assertEquals(emptySet<Uri>(), held.stored)
        // Not dropped on the word of a stamp that is behind a write still moving its rows.
        assertEquals(listOf(SuggestionItem.GENRE to "g"), at(s1))

        // Once the writer is through (its rows moved), the stale caller is told CHANGED.
        live.releaseWrite(uri)
        val free = runBlocking { gate().write(listOf(plan(s1))) }
        assertEquals(WriteResult.CHANGED, free.outcome.results.getValue(uri))
        assertEquals(emptyList<Pair<SuggestionItem, String>>(), at(s1))
    }

    @Test
    fun aFileThatChangesBetweenTheGatesCheckAndTheStoreStoresNothingAndLeavesNewerRowsAlone() {
        // The newer row of the same item, found for the stamp the file has by now.
        put(SuggestionItem.ALBUM, s2, "Newer")
        // The first look (the gate's) shows s1, the one inside the store's transaction shows s2.
        looks = mutableListOf(s1, s2)
        val outcome = runBlocking { gate().write(listOf(plan(s1))) }
        assertEquals(WriteResult.CHANGED, outcome.outcome.results.getValue(uri))
        assertEquals(emptySet<Uri>(), outcome.stored)
        assertEquals(listOf(SuggestionItem.ALBUM to "Newer"), at(s2))
        assertEquals(emptyList<Pair<SuggestionItem, String>>(), at(s1))
    }

    /** The small row an owner's write that ended with a late index leaves. */
    private fun followWaitsAt(stamp: FileStamp) {
        val rows = SafetyRows(db)
        rows.pend(rows.begin(uri, "c.copy", stamp, "before", "after"), uri, "after")
    }

    @Test
    fun rowsThatAFollowIsAboutToMoveAreNotDroppedForACallerWhoseStampIsBehind() {
        put(SuggestionItem.GENRE, s1, "g")
        followWaitsAt(s1)
        // The index shows the new stamp by now; the gate holds the old one.
        looks = mutableListOf(s2)
        val outcome = runBlocking { gate().write(listOf(plan(s1))) }
        assertEquals(WriteResult.CHANGED, outcome.outcome.results.getValue(uri))
        assertEquals(listOf(SuggestionItem.GENRE to "g"), at(s1))
        // Another caller, for a song with no follow waiting, still drops its stale rows.
        SafetyRows(db).deleteFollowing(uri)
        looks = mutableListOf(s2)
        runBlocking { gate().write(listOf(plan(s1))) }
        assertEquals(emptyList<Pair<SuggestionItem, String>>(), at(s1))
    }

    @Test
    fun aPlanStoredAtTheNewStampAndTheLaterMoveOfTheOldRowsNeverReplaceTheNewerRow() {
        put(SuggestionItem.GENRE, s1, "g")
        put(SuggestionItem.ALBUM, s1, "Old")
        followWaitsAt(s1)
        // The caller who holds the new stamp stores its plan: its ALBUM replaces the old row.
        looks = mutableListOf(s2)
        val stored = runBlocking { gate().write(listOf(plan(s2))) }
        assertEquals(setOf(uri), stored.stored)
        // Then the settling moves what is still at the old stamp: only the GENRE row.
        Suggestions.moveRows(db, uri, s1, s2)
        assertEquals(
            listOf(SuggestionItem.ALBUM to "Album", SuggestionItem.GENRE to "g").toSet(),
            at(s2).filter { it.first != SuggestionItem.YEAR }.toSet(),
        )
        assertEquals(emptyList<Pair<SuggestionItem, String>>(), at(s1))
    }

    @Test
    fun aFileThatIsGoneAtTheStoreIsToldGoneAndStoresNothing() {
        val plans = SuggestionPlans(suggestions, declined) { null }
        val stored = plans.store(plan(s1)) { null }
        assertEquals(Stored.GONE, stored)
        assertEquals(emptyList<Pair<SuggestionItem, String>>(), at(s1))
    }

    @Test
    fun aPlanThatIsStoredForTheStampTheFileHasIsKept() {
        val plans = SuggestionPlans(suggestions, declined) { null }
        assertEquals(Stored.YES, plans.store(plan(s1)) { s1 })
        assertEquals(
            setOf(SuggestionItem.ALBUM, SuggestionItem.YEAR),
            at(s1).map { it.first }.toSet(),
        )
    }

    @Test
    fun aPlanThatFailsHalfWayKeepsNothingOfItAndNoPictureFile() {
        // The folder cannot be made (a file is in its place): the cover is the last item.
        val blocker = File(folder.root, "blocked").also { it.writeText("x") }
        val broken = Suggestions(db, blocker)
        val outcome = runBlocking {
            gate(broken).write(listOf(plan(s1, cover = ByteArray(8) { 1 })))
        }
        assertEquals(WriteResult.NO_ROOM, outcome.outcome.results.getValue(uri))
        assertEquals(
            emptyList<Pair<SuggestionItem, String>>(),
            broken.of(uri, s1).map { it.item to it.after },
        )
    }

    @Test
    fun aPlanThatFailsOnALaterItemLeavesNoRowOfAnEarlierOneAndNoPictureFile() {
        // The second item's insert is refused by the database: the first one's was done already.
        db.writableDatabase.execSQL(
            "CREATE TRIGGER refuse_year BEFORE INSERT ON suggestions WHEN NEW.item = 'YEAR' " +
                "BEGIN SELECT RAISE(ABORT, 'refused'); END",
        )
        val outcome = runBlocking {
            gate().write(listOf(plan(s1, cover = ByteArray(8) { 1 })))
        }
        assertEquals(WriteResult.NO_ROOM, outcome.outcome.results.getValue(uri))
        assertEquals(emptyList<Pair<SuggestionItem, String>>(), at(s1))
        assertEquals(emptyList<String>(), dir.list().orEmpty().toList())
    }

    @Test
    fun theCoversPictureIsWrittenBeforeTheStampIsLookedAtAndGoesWhenThePlanIsNotCurrent() {
        val plans = SuggestionPlans(suggestions, declined) { null }
        var filesWhenLooking = -1
        val stored =
            plans.store(plan(s1, cover = ByteArray(8) { 1 })) {
                filesWhenLooking = dir.list().orEmpty().size
                s2
            }
        assertEquals(Stored.CHANGED, stored)
        // Written outside the lock and the transaction, so the stamp is read as late as it can be.
        assertEquals(1, filesWhenLooking)
        assertEquals(emptyList<String>(), dir.list().orEmpty().toList())
    }

    @Test
    fun aFileThatCannotBeReadForNowIsLeftForALaterRunNotTakenForGone() {
        put(SuggestionItem.GENRE, s1, "g")
        failing = java.io.IOException("busy")
        val outcome = runBlocking { gate().write(listOf(plan(s1))) }
        assertEquals(WriteResult.NO_ROOM, outcome.outcome.results.getValue(uri))
        assertEquals(emptySet<Uri>(), outcome.stored)
        assertEquals(listOf(SuggestionItem.GENRE to "g"), at(s1))
    }

    @Test
    fun aPlanThatIsStoredReplacesTheOlderRowOfTheSameItemAndNotTheOtherWayRound() {
        put(SuggestionItem.ALBUM, s1, "Older")
        val plans = SuggestionPlans(suggestions, declined) { null }
        assertEquals(Stored.YES, plans.store(plan(s2)) { s2 })
        assertEquals(
            listOf(SuggestionItem.ALBUM to "Album"),
            at(s2).filter { it.first == SuggestionItem.ALBUM },
        )
        // And a plan of the old stamp, with the file at the new one, changes nothing.
        assertEquals(Stored.CHANGED, plans.store(plan(s1)) { s2 })
        assertEquals(
            listOf(SuggestionItem.ALBUM to "Album"),
            at(s2).filter { it.first == SuggestionItem.ALBUM },
        )
    }
}
