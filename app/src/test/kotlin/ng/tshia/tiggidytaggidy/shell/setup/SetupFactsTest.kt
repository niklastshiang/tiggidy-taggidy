package ng.tshia.tiggidytaggidy.shell.setup

import android.content.Context
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.models.ModelStore
import ng.tshia.tiggidytaggidy.models.modelStore
import ng.tshia.tiggidytaggidy.pipeline.RequestReach
import ng.tshia.tiggidytaggidy.shell.index.IndexScan
import ng.tshia.tiggidytaggidy.shell.index.ScanResult
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.index.SongIndexer
import ng.tshia.tiggidytaggidy.shell.index.Thumbnails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SetupFactsTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun theFactsAreReadFromPermissionsBatteryAndTheModelStore() {
        val state = PermissionState(mapOf(Requirement.READ_MEDIA_AUDIO to true), true)
        val facts = readSetupFacts(context, { state }, { true })
        assertEquals(state, facts.permissions)
        assertTrue(facts.batteryExempt)
        assertFalse(facts.modelsReady)
        assertFalse(facts.modelsConsented)
        assertEquals(382_334_975L, facts.modelBytes)
        modelStore(context).consent()
        assertTrue(readSetupFacts(context, { state }, { false }).modelsConsented)
    }

    @Test
    fun theBytesOnDiskAndAFailureOfTheDownloadAreRead() {
        val dir = java.io.File(context.filesDir, "facts-models").also { it.mkdirs() }
        val prefs = context.getSharedPreferences("facts-models", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val manifest = Manifest.PINNED
        val state = PermissionState(emptyMap(), false)
        fun read() =
            readSetupFacts(
                context,
                { state },
                { false },
                ModelStore(dir, prefs, manifest),
                manifest,
            )
        assertEquals(0L, read().modelBytesOnDisk)
        assertNull(read().modelFailure)

        val first = manifest.files[0]
        val second = manifest.files[1]
        java.io.File(dir, first.name + ".part").writeBytes(ByteArray(1234))
        assertEquals(1234L, read().modelBytesOnDisk)
        // The download was asked for with nothing there: what has arrived keeps counting.
        ModelStore(dir, prefs, manifest).noteAsked()
        java.io.File(dir, second.name).writeBytes(ByteArray(0))
        assertEquals(1234L + second.size, read().modelBytesOnDisk)
        assertEquals(manifest.totalSize, read().modelBytes)
        assertEquals(0, read().modelsPart)

        prefs.edit().putString("failure." + first.name, "HTTP 503").commit()
        assertEquals("HTTP 503", read().modelFailure)
    }

    @Test
    fun theDefaultReadersAskTheSystem() {
        val facts = readSetupFacts(context)
        assertFalse(facts.permissions.granted.getValue(Requirement.READ_MEDIA_AUDIO))
        assertFalse(facts.batteryExempt)
    }

    @Test
    fun theIndexScanIsTheFirstScanAndReportsAMissingPermission() {
        val db = QueueDatabase(context, null)
        val indexer =
            SongIndexer(
                object : Library {
                    override fun openForReading(song: Song): OpenedSong = error("unused")

                    override suspend fun write(batch: List<SongResult>): WriteOutcome =
                        error("unused")
                },
                SongIndex(db),
                object : Thumbnails {
                    override fun create(cover: ByteArray, name: String) = false

                    override fun delete(name: String) = Unit
                },
                { null },
                { null },
                { null },
            )
        val scan = IndexScan({ null }, { emptyList() }, indexer).asFirstScan()
        assertNull(scan.progress.value)
        assertEquals(ScanResult.PERMISSION_MISSING, runBlocking { scan.run() })
    }

    @Test
    fun theDownloadsMayUseTheNetworkThereIsByTheOwnersSwitch() {
        fun mayRun(reach: RequestReach, metered: Boolean) =
            stepStatuses(
                    readSetupFacts(context, modelsMetered = { metered }, reach = { reach }),
                )
                .map { it.fix }
                .filterIsInstance<Fix.DownloadModels>()
                .map { it.mayRun }
        assertEquals(listOf(true, true), mayRun(RequestReach.UNMETERED, metered = false))
        assertEquals(listOf(false, false), mayRun(RequestReach.METERED, metered = false))
        assertEquals(listOf(true, true), mayRun(RequestReach.METERED, metered = true))
        assertEquals(listOf(false, false), mayRun(RequestReach.NONE, metered = true))
    }
}
