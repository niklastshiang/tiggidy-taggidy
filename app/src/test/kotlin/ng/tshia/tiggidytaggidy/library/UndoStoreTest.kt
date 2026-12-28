package ng.tshia.tiggidytaggidy.library

import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What a step keeps of two files (SPEC-undo, 1). */
@RunWith(RobolectricTestRunner::class)
class UndoStoreTest {
    private val context = RuntimeEnvironment.getApplication()
    private val dir = Files.createTempDirectory("tiggidy-undo").toFile()
    private val name = "undo-test-${System.nanoTime()}.db"
    private var db = QueueDatabase(context, name)
    private val uri = Uri.parse("content://media/external/audio/media/1")
    private var free = Long.MAX_VALUE
    private val parts = UndoParts(File(dir, "undo")) { free }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(name)
        dir.deleteRecursively()
    }

    private fun file(name: String, bytes: ByteArray) = File(dir, name).also { it.writeBytes(bytes) }

    private fun bytes(size: Int, seed: Int) = ByteArray(size) { (it * 31 + seed).toByte() }

    private fun sha(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun differenceOf(before: ByteArray, after: ByteArray): Difference =
        FileInputStream(file("before", before)).channel.use { a ->
            FileInputStream(file("after", after)).channel.use { b -> difference(a, b) }
        }

    private fun record(before: ByteArray, after: ByteArray): UndoStep {
        val store = UndoStore(parts, UndoSteps(db) { 42 })
        val song = file("song", after)
        ParcelFileDescriptor.open(song, ParcelFileDescriptor.MODE_READ_ONLY).use {
            store.record(uri, file("copy", before), it)
        }
        return UndoSteps(db).newest(uri)!!
    }

    /** The file before, put together from the file after and the step. */
    private fun rebuilt(after: ByteArray, step: UndoStep): ByteArray {
        val part = parts.file(step.part!!).readBytes()
        val suffix = (step.sizeBefore - step.prefix - part.size).toInt()
        return after.copyOfRange(0, step.prefix.toInt()) +
            part +
            after.copyOfRange(after.size - suffix, after.size)
    }

    @Test
    fun aTagThatGrewInFrontOfTheSameAudioKeepsOnlyTheOldTag() {
        val audio = bytes(300_000, 7)
        val before = "ID3-old-tag.".toByteArray() + audio
        val after = "ID3-a-new-and-longer-tag!".toByteArray() + audio
        val step = record(before, after)
        assertEquals(4L, step.prefix)
        assertEquals(before.size.toLong(), step.sizeBefore)
        assertEquals(after.size.toLong(), step.sizeAfter)
        assertEquals(sha(before), step.shaBefore)
        assertEquals(sha(after), step.shaAfter)
        assertEquals("old-tag.", parts.file(step.part!!).readText())
        assertEquals(before.toList(), rebuilt(after, step).toList())
        assertEquals(42L, step.createdAt)
        assertEquals(LrcChange.NONE, step.lrc)
    }

    @Test
    fun theCommonStartAndEndNeverOverlap() {
        // "aaaa" before, "aaaaaa" after: every byte is common from both ends.
        val d = differenceOf(ByteArray(4) { 1 }, ByteArray(6) { 1 })
        assertEquals(4L, d.prefix)
        assertEquals(0L, d.suffix)
        val shorter = differenceOf(ByteArray(6) { 1 }, ByteArray(4) { 1 })
        assertEquals(4L, shorter.prefix)
        assertEquals(0L, shorter.suffix)
    }

    @Test
    fun filesOfAnyShapeAreRebuiltByteForByte() {
        val long = bytes(200_000, 1)
        val cases =
            listOf(
                long to long,
                long to bytes(200_000, 2),
                long to long.copyOf(150_000),
                long.copyOf(150_000) to long,
                ByteArray(0) to long,
                long to ByteArray(0),
                long to
                    long.copyOf().also {
                        it[70_000] = 0
                        it[70_001] = 1
                    },
                (long + long) to (long + bytes(10, 9) + long),
            )
        for ((before, after) in cases) {
            val step = record(before, after)
            assertEquals(before.toList(), rebuilt(after, step).toList())
        }
    }

    @Test
    fun withoutRoomForThePartNothingIsLeftBehind() {
        free = SafetyCopies.RESERVE_BYTES + 2
        val audio = bytes(1_000, 3)
        val store = UndoStore(parts, UndoSteps(db))
        val song = file("song", "new-tag".toByteArray() + audio)
        ParcelFileDescriptor.open(song, ParcelFileDescriptor.MODE_READ_ONLY).use {
            assertThrows(NoRoomForUndo::class.java) {
                store.record(uri, file("copy", "old-tag".toByteArray() + audio), it)
            }
        }
        assertNull(UndoSteps(db).newest(uri))
        assertEquals(emptyList<String>(), parts.names())
    }

    @Test
    fun aStepCarriesTheRunAsTheCounterStands() {
        val steps = UndoSteps(db)
        assertEquals(0L, steps.counter(UndoSteps.RUN))
        steps.setCounter(UndoSteps.RUN, 7)
        steps.setCounter(UndoSteps.RUN, 8)
        val step = record(bytes(100, 1), bytes(100, 2))
        assertEquals(8L, step.run)
    }

    @Test
    fun theLrcOfAWriteGoesOnItsStepOrOnAStepOfItsOwn() {
        val steps = UndoSteps(db)
        val store = UndoStore(parts, steps)
        val first = record(bytes(100, 1), bytes(100, 2))
        store.recordLrc(uri, first.id, LrcChange.CHANGED, "[00:01.00]old")
        assertEquals(LrcChange.CHANGED, steps.newest(uri)!!.lrc)
        assertEquals("[00:01.00]old", steps.newest(uri)!!.lrcText)
        store.recordLrc(uri, null, LrcChange.NONE, null)
        assertEquals(first.id, steps.newest(uri)!!.id)
        store.recordLrc(uri, null, LrcChange.CREATED, null)
        val own = steps.newest(uri)!!
        assertNull(own.part)
        assertEquals(LrcChange.CREATED, own.lrc)
        assertEquals(2, steps.all().size)
        steps.delete(own.id)
        assertEquals(first.id, steps.newest(uri)!!.id)
    }

    /**
     * Parts whose storing is caught between the part and its row: [meanwhile] runs on another
     * thread (a start of the job, the owner's "Delete undo data") and is given half a second.
     */
    private inner class CaughtParts(private val meanwhile: (UndoStore) -> Unit) :
        UndoParts(File(dir, "undo"), { Long.MAX_VALUE }) {
        lateinit var store: UndoStore
        var finishedBeforeTheRow = false
        private var other: Thread? = null

        override fun store(
            from: java.nio.channels.FileChannel,
            start: Long,
            length: Long,
            name: String,
        ) {
            super.store(from, start, length, name)
            other =
                Thread {
                    meanwhile(store)
                }
                    .also {
                        it.start()
                        it.join(500)
                        finishedBeforeTheRow = !it.isAlive
                    }
        }

        fun awaitOther() = other!!.join()
    }

    private fun recordCaught(meanwhile: (UndoStore) -> Unit): CaughtParts {
        val caught = CaughtParts(meanwhile)
        val store = UndoStore(caught, UndoSteps(db))
        caught.store = store
        val song = file("song", bytes(1_000, 2))
        ParcelFileDescriptor.open(song, ParcelFileDescriptor.MODE_READ_ONLY).use {
            store.record(uri, file("copy", bytes(1_000, 1)), it)
        }
        caught.awaitOther()
        return caught
    }

    /** Every step has its part, and every part its step. */
    private fun assertWhole(parts: UndoParts) {
        val all = UndoSteps(db).all()
        for (step in all) assertEquals(true, parts.file(step.part!!).isFile)
        assertEquals(all.map { it.part }.toSet(), parts.names().toSet())
    }

    @Test
    fun aSweepWhileAPartIsStoredDoesNotDeleteIt() {
        val song = file("song-for-sweep", bytes(10, 1))
        val files = ContentFiles(mutableMapOf(uri to song))
        val caught = recordCaught { it.sweep(files) }
        assertWhole(caught)
        assertEquals(1, UndoSteps(db).all().size)
        // The sweep waited for the row; then it found the part named.
        assertEquals(false, caught.finishedBeforeTheRow)
    }

    @Test
    fun deletingTheUndoDataWhileAPartIsStoredLeavesNoStepWithoutItsPart() {
        val caught = recordCaught { it.clear() }
        assertWhole(caught)
        // The owner's delete came after the step was whole, and took it.
        assertEquals(emptyList<UndoStep>(), UndoSteps(db).all())
        assertEquals(false, caught.finishedBeforeTheRow)
    }

    @Test
    fun theUpgradeFromVersionEightKeepsTheSongsAndAddsTheUndoTables() {
        db.close()
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { v8 ->
            createVersionThreeIndex(v8)
            v8.execSQL(
                """
                CREATE TABLE songs (uri TEXT PRIMARY KEY, volume TEXT NOT NULL, relative_path TEXT,
                    display_name TEXT, mime_type TEXT, duration_ms INTEGER, generation_added INTEGER,
                    origin TEXT NOT NULL, state TEXT NOT NULL, kept_size INTEGER,
                    kept_date_modified INTEGER, kept_generation_modified INTEGER,
                    set_aside INTEGER NOT NULL DEFAULT 0)
                """
                    .trimIndent(),
            )
            v8.execSQL(
                "INSERT INTO songs VALUES ('$uri', 'external_primary', 'Music/', 'a.mp3', " +
                    "'audio/mpeg', 1000, 1, 'NEW', 'QUEUED', NULL, NULL, NULL, 1)",
            )
            // Version 8 has the safety table of version 7 (the upgrade to 10 extends it).
            v8.execSQL(
                """
                CREATE TABLE safety (id INTEGER PRIMARY KEY AUTOINCREMENT, uri TEXT NOT NULL,
                    copy TEXT NOT NULL, size INTEGER NOT NULL, date_modified INTEGER NOT NULL,
                    generation_modified INTEGER NOT NULL, state TEXT NOT NULL,
                    created_at INTEGER NOT NULL)
                """
                    .trimIndent(),
            )
            v8.execSQL("INSERT INTO safety VALUES (1, '$uri', 'a.copy', 1000, 1, 1, 'writing', 5)")
            createVersionTenPipeline(v8)
            createOldGenerations(v8)
            v8.version = 8
        }
        db = QueueDatabase(context, name)
        db.readableDatabase.rawQuery("SELECT set_aside FROM songs", null).use {
            it.moveToFirst()
            assertEquals(1, it.getInt(0))
        }
        assertEquals(listOf("a.copy"), SafetyRows(db).writing().map { it.copy })
        assertEquals(emptyList<UndoStep>(), UndoSteps(db).all())
        assertEquals(0L, UndoSteps(db).counter(UndoSteps.RUN))
    }
}
