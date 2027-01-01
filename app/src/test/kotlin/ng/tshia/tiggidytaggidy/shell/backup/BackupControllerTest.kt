package ng.tshia.tiggidytaggidy.shell.backup

import android.provider.DocumentsContract
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import ng.tshia.tiggidytaggidy.backup.BackupCodec
import ng.tshia.tiggidytaggidy.backup.BackupContent
import ng.tshia.tiggidytaggidy.backup.BackupFiles
import ng.tshia.tiggidytaggidy.backup.BackupFilesTest
import ng.tshia.tiggidytaggidy.backup.BackupSettings
import ng.tshia.tiggidytaggidy.backup.HEAD
import ng.tshia.tiggidytaggidy.backup.OpenedBackup
import ng.tshia.tiggidytaggidy.backup.Phone
import ng.tshia.tiggidytaggidy.backup.backupSong
import ng.tshia.tiggidytaggidy.library.LeftOut
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.WriteMode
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The taps on the page "Backup" and what follows from them (SPEC-backup 4 to 6 and 12 to 17). */
@RunWith(RobolectricTestRunner::class)
class BackupControllerTest {
    @get:Rule val folder = TemporaryFolder()

    private val app = RuntimeEnvironment.getApplication()
    private val phone = Phone(app)
    private val job = Job()
    private val log = mutableListOf<String>()
    private var saved: Long? = null
    private var back = listOf<Song>()
    private var indexFails = false
    private var foldersFail = false
    private var whileReading: () -> Unit = {}
    private var dropWaits: CompletableDeferred<Unit>? = null
    private val target by lazy { File(folder.root, "backup.json") }
    private val uri = DocumentsContract.buildDocumentUri("place.test", "backup")
    private val place =
        Robolectric.buildContentProvider(BackupFilesTest.Place::class.java)
            .create("place.test")
            .get()

    private val controller by lazy {
        place.file = target
        BackupController(
            CoroutineScope(Dispatchers.Unconfined + job),
            Dispatchers.Unconfined,
            BackupSources(
                phone.restore,
                BackupFiles(app.contentResolver),
                version = "12.0",
                now = { NOW },
                saved = { saved },
                keepSaved = { saved = it },
                keyThere = { phone.keys.userKey != null },
                folders = {
                    whileReading()
                    if (foldersFail) throw IOException("the media store does not answer")
                    phone.media.rows.map { it.relativePath }.distinct()
                },
                drop = {
                    dropWaits?.await()
                    log += "drop ${it.lastPathSegment}"
                },
                readAgain = { back },
                index = {
                    if (indexFails) throw IOException("the index is busy")
                    log += "index ${it.uri.lastPathSegment}"
                },
                startRun = { log += "run" },
                changed = { log += "changed" },
            ),
        )
    }

    @After
    fun stop() {
        job.cancel()
        phone.database.close()
    }

    private val state: BackupState
        get() = controller.state.value

    private fun file(content: BackupContent, password: String? = null) =
        target.writeBytes(BackupCodec.write(content, HEAD, password?.toCharArray()))

    private fun content(
        folders: List<String> = emptyList(),
        settings: Map<String, String> = emptyMap(),
        key: String? = null,
    ) =
        BackupContent(
            settings,
            folders,
            listOf(backupSong("a.mp3").copy(leftOut = true), backupSong("gone.mp3", size = 7)),
            connected = key != null,
            key = key,
        )

    @Test
    fun aBackupIsSavedAndTheDayIsKept() {
        phone.media.put("a.mp3")
        LeftOut(phone.database).leaveOutFolder("Music/Books/")
        controller.prepare(null)
        controller.save(uri)
        val read = BackupCodec.read(target.readBytes()) as OpenedBackup.Read
        assertEquals("12.0", read.head.version)
        assertEquals(NOW, read.head.created)
        assertEquals(listOf("Music/Books/"), read.content.folders)
        assertEquals(NOW, state.saved)
        assertEquals(BackupNote.SAVED, state.note)
        assertFalse(state.busy)
    }

    @Test
    fun withAPasswordTheKeyGoesAlongAndWithoutOneItDoesNot() {
        phone.keys.connected("not-a-real-key")
        controller.reload()
        assertTrue(state.keyThere)
        controller.prepare("correct horse")
        controller.save(uri)
        val locked = BackupCodec.read(target.readBytes()) as OpenedBackup.Locked
        val read = BackupCodec.unlock(locked, "correct horse".toCharArray()) as OpenedBackup.Read
        assertEquals("not-a-real-key", read.content.key)
        controller.prepare(null)
        controller.save(uri)
        val open = BackupCodec.read(target.readBytes()) as OpenedBackup.Read
        assertNull(open.content.key)
        assertTrue(open.content.connected)
    }

    @Test
    fun anAnswerOfThePickerWithoutItsTapWritesNothing() {
        // The process died behind the picker: nobody knows any more whether there was a password.
        controller.save(uri)
        assertFalse(target.exists())
        assertEquals(listOf(uri), place.deleted)
        assertNull(saved)
        assertEquals(BackupNote.NOT_SAVED, state.note)
    }

    @Test
    fun aClosedPickerChangesNothingAndForgetsTheTap() {
        controller.prepare("correct horse")
        controller.save(null)
        assertNull(state.note)
        controller.open(null)
        assertNull(state.open)
        controller.save(uri)
        assertEquals(BackupNote.NOT_SAVED, state.note)
    }

    @Test
    fun withoutTheSongsNothingIsSaved() {
        phone.media.fails = true
        controller.prepare(null)
        controller.save(uri)
        assertFalse(target.exists())
        assertEquals(listOf(uri), place.deleted)
        assertEquals(BackupNote.NOT_SAVED_NO_SONGS, state.note)
    }

    @Test
    fun aPlaceThatRefusesTheFileIsNamedAsTheReason() {
        phone.media.put("a.mp3")
        controller.prepare(null)
        place.refuses = SecurityException("not here")
        controller.save(uri)
        assertEquals(BackupNote.NOT_SAVED, state.note)
    }

    @Test
    fun aPhoneWithoutAPickerSaysSo() {
        controller.prepare(null)
        controller.withoutPicker()
        assertEquals(BackupNote.FAILED, state.note)
        controller.save(uri)
        assertEquals(BackupNote.NOT_SAVED, state.note)
    }

    private fun refusal(): Refusal {
        controller.open(uri)
        return (state.open as OpenFile.Refused).why
    }

    @Test
    fun aFileThatCannotBeRestoredSaysWhy() {
        assertEquals(Refusal.Unreadable, refusal())
        target.writeText("{}")
        assertEquals(Refusal.NotABackup, refusal())
        file(content())
        val whole = target.readText()
        target.writeText(whole.dropLast(20))
        assertEquals(Refusal.Damaged, refusal())
        target.writeText(whole.replace("\"format\": 1", "\"format\": 2"))
        assertEquals(Refusal.Newer("12.0"), refusal())
        target.writeText(whole)
        phone.media.permitted = false
        assertEquals(Refusal.NoSongs, refusal())
        controller.close()
        assertNull(state.open)
        controller.openWithoutSongs()
        assertEquals(OpenFile.Refused(Refusal.NoSongs), state.open)
    }

    @Test
    fun aWrongPasswordMayBeTriedAgain() {
        file(content(key = "not-a-real-key"), "correct horse")
        controller.open(uri)
        assertEquals(OpenFile.Locked(HEAD), state.open)
        controller.unlock("correct house")
        assertEquals(OpenFile.Locked(HEAD, wrong = true), state.open)
        controller.unlock("correct horse")
        assertTrue((state.open as OpenFile.Shown).preview.withKey)
        controller.restore()
        assertEquals("not-a-real-key", phone.keys.userKey)
        assertTrue(state.keyThere)
    }

    @Test
    fun aPasswordWithoutAFileDoesNothing() {
        controller.unlock("correct horse")
        controller.restore()
        controller.choose("Music/Books/", "Music/Audiobooks/")
        assertEquals(BackupState(), state)
    }

    @Test
    fun nothingChangesBeforeRestoreAndCancelLeavesItSo() {
        phone.media.put("a.mp3")
        file(content(listOf("Music/Books/")))
        controller.open(uri)
        val shown = state.open as OpenFile.Shown
        assertEquals(2, shown.songs)
        assertEquals(1, shown.preview.found)
        assertEquals(mapOf("Music/Books/" to false), shown.preview.folders)
        assertEquals(listOf("Music/"), state.folders)
        controller.close()
        controller.restore()
        assertEquals(emptyList<String>(), LeftOut(phone.database).folders())
        assertNull(state.left)
        assertEquals(0, state.changes)
    }

    @Test
    fun restoringTellsTheScreensAndTheIndexAndAsksForARun() {
        val song = phone.media.put("a.mp3")
        phone.index.refresh()
        back = listOf(checkNotNull(phone.media.song(song)))
        file(content())
        controller.open(uri)
        controller.restore()
        assertNull(state.open)
        assertEquals(listOf("gone.mp3"), state.left?.waiting)
        assertEquals(1, state.changes)
        val id = song.lastPathSegment
        assertEquals(listOf("changed", "drop $id", "index $id", "run", "changed"), log)
    }

    @Test
    fun anIndexThatFailsDoesNotMakeTheRestoreFail() {
        val song = phone.media.put("a.mp3")
        back = listOf(checkNotNull(phone.media.song(song)))
        indexFails = true
        file(content())
        controller.open(uri)
        controller.restore()
        assertNull(state.note)
        assertNotNull(state.left)
        assertEquals("changed", log.last())
    }

    @Test
    fun aRestoreThatCannotReadTheSongsLeavesTheFileOpen() {
        file(content())
        controller.open(uri)
        phone.media.permitted = false
        controller.restore()
        assertEquals(BackupNote.NOT_RESTORED, state.note)
        assertTrue(state.open is OpenFile.Shown)
        phone.media.permitted = true
        phone.media.fails = true
        controller.restore()
        assertEquals(BackupNote.NOT_RESTORED, state.note)
        assertEquals(0, state.changes)
    }

    private val justDoIt = mapOf(BackupSettings.MODE to "automatic")

    @Test
    fun aFolderChosenInThePreviewIsLeftOutInItsPlaceAndTheModeComes() {
        val song = phone.media.put("one.mp3", "Music/Audiobooks/")
        phone.index.refresh()
        file(content(listOf("Music/Books/"), justDoIt))
        controller.open(uri)
        controller.choose("Music/Books/", "Music/Audiobooks/")
        controller.restore()
        assertEquals(listOf("Music/Audiobooks/"), LeftOut(phone.database).folders())
        assertEquals(emptyList<String>(), state.left?.openFolders)
        assertEquals(WriteMode.AUTOMATIC, phone.store.writeMode)
        assertTrue("drop ${song.lastPathSegment}" in log)
    }

    @Test
    fun anOpenFolderIsChosenOrGoneAfterwards() {
        phone.media.put("a.mp3")
        file(content(listOf("Music/Books/", "Music/Memos/"), justDoIt))
        controller.open(uri)
        controller.restore()
        assertEquals(WriteMode.MANUAL, phone.store.writeMode)
        controller.settle("Music/Books/", "Music/Audiobooks/")
        assertEquals(listOf("Music/Memos/"), state.left?.openFolders)
        controller.settle("Music/Memos/", null)
        assertEquals(emptyList<String>(), state.left?.openFolders)
        assertEquals(WriteMode.AUTOMATIC, phone.store.writeMode)
    }

    @Test
    fun aFolderThatHasSongsWhenThePageComesBackIsNotOpen() {
        file(content(listOf("Music/Books/")))
        controller.open(uri)
        controller.restore()
        assertEquals(listOf("Music/Books/"), state.left?.openFolders)
        log.clear()
        controller.reload()
        assertEquals(emptyList<String>(), log)
        phone.media.put("one.mp3", "Music/Books/")
        controller.reload()
        assertEquals(emptyList<String>(), state.left?.openFolders)
        assertEquals(listOf("changed"), log)
    }

    @Test
    fun undoIsSaidAndCountsAsAChange() {
        phone.media.put("a.mp3")
        file(content(listOf("Music/Books/")))
        controller.open(uri)
        controller.restore()
        controller.undo()
        assertEquals(emptyList<String>(), LeftOut(phone.database).folders())
        assertNull(state.left)
        assertEquals(BackupNote.UNDONE, state.note)
        assertEquals(2, state.changes)
    }

    @Test
    fun aCancelWhileTheFileIsBeingReadDoesNotTakeItsContentsAway() {
        file(content())
        whileReading = { controller.close() }
        controller.open(uri)
        assertTrue(state.open is OpenFile.Shown)
        controller.restore()
        assertEquals(1, state.changes)
    }

    @Test
    fun theNextTapWaitsUntilTheLastOneIsThrough() {
        phone.media.put("a.mp3")
        phone.index.refresh()
        val wait = CompletableDeferred<Unit>().also { dropWaits = it }
        file(content())
        controller.open(uri)
        controller.restore()
        assertTrue(state.busy)
        controller.open(uri)
        assertNull(state.open)
        wait.complete(Unit)
        assertFalse(state.busy)
        assertTrue(state.open is OpenFile.Shown)
    }

    @Test
    fun aTapThatFailsIsSaidAndTheNextOneWorks() {
        controller.reload()
        foldersFail = true
        controller.undo()
        assertEquals(BackupNote.FAILED, state.note)
        assertFalse(state.busy)
        controller.reload()
        foldersFail = false
        controller.undo()
        assertEquals(BackupNote.UNDONE, state.note)
    }

    private companion object {
        const val NOW = 1_798_466_400_000
    }
}
