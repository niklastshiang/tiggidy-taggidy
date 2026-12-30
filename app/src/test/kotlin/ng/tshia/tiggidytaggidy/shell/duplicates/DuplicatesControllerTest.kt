package ng.tshia.tiggidytaggidy.shell.duplicates

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import ng.tshia.tiggidytaggidy.core.Sound
import ng.tshia.tiggidytaggidy.duplicates.KeptDuplicates
import ng.tshia.tiggidytaggidy.duplicates.TrashedFiles
import ng.tshia.tiggidytaggidy.duplicates.Whereabouts
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The groups, the owner's taps and every way a file's way to the trash ends (SPEC-duplicates). */
@RunWith(RobolectricTestRunner::class)
class DuplicatesControllerTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val kept = KeptDuplicates(db)
    private val trashed = TrashedFiles(db)
    private val system = FakeTrash(context)
    private val runs = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val claims = mutableSetOf<Uri>()
    private val busy = mutableSetOf<Uri>()
    private val log = mutableListOf<String>()
    private val flac = paperBoats(1)
    private val mp3 = paperBoats(2, red = true)
    private var files = listOf(flac, mp3)
    private var stamps = mapOf<Uri, FileStamp?>()
    private var unreadable = false
    private var job = Job()
    private var controller = start()

    /** Any fingerprint: the two files have the same one. */
    private val print = ByteArray(400) { (it * 37).toByte() }

    private fun start(): DuplicatesController {
        job = Job()
        return DuplicatesController(
            CoroutineScope(Dispatchers.Unconfined + job),
            Dispatchers.Unconfined,
            DuplicatesSources(
                files = { if (unreadable) error("no database") else files },
                sounds = { songs -> songs.mapValues { Sound.Print(print) } },
                kept = kept,
                trashed = trashed,
                system = system,
                stamp = { if (it in stamps) stamps[it] else TestRows.stamp },
                claim = { it !in busy && claims.add(it) },
                release = { claims -= it },
                gone = { uri ->
                    log += "gone ${uri.lastPathSegment}"
                    files = files.filter { it.uri != uri }
                },
                back = { uris -> log += "back ${uris.map { it.lastPathSegment }}" },
                changed = { log += "changed" },
                now = { 5 },
            ),
            runs,
        )
    }

    @After
    fun stop() {
        job.cancel()
        db.close()
    }

    private val state
        get() = checkNotNull(controller.state.value)

    private fun askForTheMp3() {
        controller.reload()
        controller.ask(state.sets.single(), flac.uri)
        controller.confirm()
    }

    @Test
    fun theGroupIsShownWithTheBetterFileRecommended() {
        assertNull(controller.state.value)
        controller.reload()
        assertEquals(
            DuplicateSet(
                listOf(flac, mp3),
                otherAlbums = false,
                soundCompared = true,
                recommended = flac.uri,
            ),
            state.sets.single(),
        )
        assertEquals(state.sets.single(), state.setOf(mp3.uri))
        assertNull(state.setOf(TestRows.uri(9)))
    }

    @Test
    fun theEndOfARunIsLookedAtWhileAScreenIsThere() {
        files = listOf(flac)
        controller.reload()
        assertEquals(0, state.sets.size)
        val following = CoroutineScope(Dispatchers.Unconfined).launch { controller.follow() }
        files = listOf(flac, mp3)
        runs.tryEmit(Unit)
        assertEquals(1, state.sets.size)
        following.cancel()
    }

    @Test
    fun aReadThatFailsTakesNothingAway() {
        controller.reload()
        unreadable = true
        controller.reload()
        assertEquals(1, state.sets.size)
    }

    @Test
    fun whatTheOwnerKeepsBothOfIsNotAskedAboutUntilHeWantsTo() {
        controller.reload()
        controller.keepAll(state.sets.single())
        assertEquals(0, state.sets.size)
        val pair = state.kept.single()
        assertEquals(listOf(flac.song, mp3.song), listOf(pair.a, pair.b))
        controller.askAgain(pair.pair)
        assertEquals(1, state.sets.size)
        assertEquals(0, state.kept.size)
        // A pair with a song that is gone says nothing.
        controller.keepAll(state.sets.single())
        files = listOf(flac)
        controller.reload()
        assertEquals(0, state.kept.size)
    }

    @Test
    fun nothingHappensBeforeTheOwnersYes() {
        controller.reload()
        controller.ask(state.sets.single(), flac.uri)
        assertEquals(TrashQuestion(flac, listOf(mp3)), state.question)
        controller.dismiss()
        assertNull(state.question)
        controller.confirm()
        assertNull(controller.request.value)
        assertEquals(0, trashed.all().size)
        assertEquals(emptyList<String>(), log)
    }

    @Test
    fun aFileThatWentLeavesTheAppAndIsKeptForTheLog() {
        askForTheMp3()
        assertNotNull(controller.request.value)
        assertEquals("no write begins meanwhile", setOf(mp3.uri), claims)
        assertEquals(listOf(false), trashed.all().map { it.done })
        // A run that ends while the system asks concludes nothing from the file being there.
        controller.reload()
        assertEquals(1, trashed.all().size)
        controller.launched()
        assertNull(controller.request.value)
        system.carryOut()
        controller.answered(asked = true)
        assertEquals(listOf("gone 2", "changed"), log)
        val row = trashed.all().single()
        assertEquals(true, row.done)
        assertEquals("Download/file2.mp3", row.file.path)
        assertEquals(5L, row.at)
        assertEquals(0, state.sets.size)
        assertEquals(emptySet<Uri>(), claims)
        assertNull(state.note)
    }

    @Test
    fun theOwnersNoInTheSystemsQuestionChangesNothing() {
        askForTheMp3()
        controller.answered(asked = false)
        assertEquals(0, trashed.all().size)
        assertEquals(emptyList<String>(), log)
        assertEquals(1, state.sets.size)
        assertEquals(emptySet<Uri>(), claims)
        assertNull(state.note)
    }

    @Test
    fun aYesThatDidNothingIsToldAndTheNoteGoesWithTheScreen() {
        askForTheMp3()
        controller.answered(asked = true)
        assertEquals(DuplicatesNote.FAILED, state.note)
        assertEquals(0, trashed.all().size)
        controller.quiet()
        assertNull(state.note)
    }

    @Test
    fun aRequestTheSystemDoesNotTakeIsToldAndHoldsNothing() {
        system.refuses = true
        askForTheMp3()
        assertNull(controller.request.value)
        assertEquals(DuplicatesNote.FAILED, state.note)
        assertEquals(emptySet<Uri>(), claims)
        controller.reload()
        assertEquals(0, trashed.all().size)
    }

    @Test
    fun aFileThatIsNotAsComparedIsNotTouchedNorIsTheOther() {
        val changes =
            mapOf<String, () -> Unit>(
                "the other changed" to
                    {
                        stamps = mapOf(mp3.uri to TestRows.stamp.copy(size = 1))
                    },
                "the one that stays changed" to
                    {
                        stamps = mapOf(flac.uri to TestRows.stamp.copy(size = 1))
                    },
                "the one that stays has no stamp" to { stamps = mapOf(flac.uri to null) },
                "the one that stays is gone" to { system.where[flac.uri] = Whereabouts.GONE },
                "the one that stays is in the trash" to
                    {
                        system.where[flac.uri] = Whereabouts.IN_TRASH
                    },
                "nobody can tell" to { system.where[flac.uri] = Whereabouts.UNKNOWN },
                "a write is going on" to { busy += mp3.uri },
            )
        for ((what, change) in changes) {
            stamps = emptyMap()
            system.where.clear()
            busy.clear()
            controller.reload()
            controller.ask(state.sets.single(), flac.uri)
            change()
            controller.confirm()
            assertNull(what, controller.request.value)
            assertEquals(what, DuplicatesNote.CHANGED, state.note)
            assertEquals(what, 0, trashed.all().size)
            assertEquals(what, emptySet<Uri>(), claims)
        }
    }

    @Test
    fun anAnswerThatNeverCameIsFoundAtTheNextStart() {
        for (went in listOf(true, false)) {
            files = listOf(flac, mp3)
            system.where.clear()
            for (row in trashed.all()) trashed.drop(row.id)
            log.clear()
            controller = start()
            askForTheMp3()
            if (went) system.carryOut()
            // The process dies here; the claim goes with it.
            job.cancel()
            assertEquals(emptySet<Uri>(), claims)
            controller = start()
            controller.reload()
            assertEquals(if (went) listOf("gone 2", "changed") else emptyList<String>(), log)
            assertEquals(if (went) listOf(true) else emptyList(), trashed.all().map { it.done })
        }
    }

    @Test
    fun whatTheSystemCannotTellStaysOpenAndAFileDeletedForGoodIsNotTakenOutHere() {
        askForTheMp3()
        system.where[mp3.uri] = Whereabouts.UNKNOWN
        controller.answered(asked = true)
        assertEquals(listOf(false), trashed.all().map { it.done })
        assertEquals(emptyList<String>(), log)
        system.where[mp3.uri] = Whereabouts.GONE
        controller.reload()
        assertEquals(listOf(true), trashed.all().map { it.done })
        assertEquals("the queue has its own rule for gone songs", emptyList<String>(), log)
    }

    @Test
    fun aFileComesBackFromTheLog() {
        askForTheMp3()
        system.carryOut()
        controller.answered(asked = true)
        log.clear()
        controller.bringBack(mp3.uri)
        assertNotNull(controller.request.value)
        controller.answered(asked = false)
        assertEquals("his no leaves it there", 1, trashed.all().size)
        assertEquals(emptyList<String>(), log)
        controller.bringBack(mp3.uri)
        system.carryOut()
        controller.answered(asked = true)
        assertEquals(listOf("back [2]", "changed"), log)
        assertEquals(0, trashed.all().size)
    }

    @Test
    fun aFileAnotherAppBroughtBackIsReadInToo() {
        askForTheMp3()
        system.carryOut()
        controller.answered(asked = true)
        log.clear()
        system.where[mp3.uri] = Whereabouts.THERE
        controller.reload()
        assertEquals(listOf("back [2]", "changed"), log)
        assertEquals(0, trashed.all().size)
    }
}
