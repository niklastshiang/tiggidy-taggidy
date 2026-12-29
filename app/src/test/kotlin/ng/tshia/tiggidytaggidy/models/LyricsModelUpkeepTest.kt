package ng.tshia.tiggidytaggidy.models

import android.content.Context
import android.content.SharedPreferences
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What an update leaves to do for the lyrics' models (SPEC-lyrics-speed 11 to 13). */
@RunWith(RobolectricTestRunner::class)
class LyricsModelUpkeepTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("upkeep-test", Context.MODE_PRIVATE)
    private lateinit var dir: File
    private lateinit var manager: WorkManager
    private var wanted: () -> Boolean = { true }

    @Before
    fun setUp() {
        prefs.edit().clear().commit()
        dir = Files.createTempDirectory("upkeep").toFile()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        manager = WorkManager.getInstance(context)
    }

    @After
    fun cleanUp() {
        manager.cancelAllWork().result.get()
        dir.deleteRecursively()
        prefs.edit().clear().commit()
    }

    private fun store(prefs: SharedPreferences = this.prefs) =
        ModelStore(dir, prefs, retired = ModelGroup.LYRICS.retired)

    private fun put(vararg names: String) = names.forEach { File(dir, it).writeText("x") }

    /** The phone after the update from release 9: consent, the aligner and the old separator. */
    private fun updated() {
        store().consent()
        put("mms.onnx", "mms_vocab.json", "htdemucs.onnx")
    }

    private fun run(store: ModelStore = store()) =
        LyricsModelUpkeep(store, { wanted() }) { ModelDownloadScheduler(manager, store).enqueue() }
            .run()

    private fun jobs() = manager.getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK).get()

    @Test
    fun anUpdateWithConsentEnqueuesTheMissingFile() {
        updated()
        run()
        assertFalse(File(dir, "htdemucs.onnx").exists())
        val job = jobs().single()
        assertEquals(WorkInfo.State.ENQUEUED, job.state)
        assertEquals(NetworkType.UNMETERED, job.constraints.requiredNetworkType)
        assertEquals(listOf("htd_16k.onnx"), store().toFetch().map { it.name })
        // The next start or run keeps the waiting job.
        run()
        assertEquals(job.id, jobs().single().id)
    }

    @Test
    fun onlyTheMissingFileIsDownloaded() {
        updated()
        run()
        val asked = mutableListOf<String>()
        store()
            .download({ url, _ ->
                asked += url
                Download(ByteArrayInputStream(ByteArray(0)), 404)
            })
        assertEquals(
            listOf(
                "https://github.com/niklastshiang/models/releases/download/lyrics-2/htd_16k.onnx",
            ),
            asked,
        )
    }

    @Test
    fun noConsentEnqueuesNothingAndTheOldFileGoes() {
        put("mms.onnx", "mms_vocab.json", "htdemucs.onnx")
        run()
        assertEquals(0, jobs().size)
        assertFalse(File(dir, "htdemucs.onnx").exists())
    }

    @Test
    fun syncedLyricsOffEnqueuesNothingAndTheOldFileGoes() {
        updated()
        wanted = { false }
        run()
        assertEquals(0, jobs().size)
        assertFalse(File(dir, "htdemucs.onnx").exists())
        // Switched on again: the next start or run asks.
        wanted = { true }
        run()
        assertEquals(1, jobs().size)
    }

    @Test
    fun aPermanentFailureEnqueuesNothing() {
        for (reason in listOf(HASH_MISMATCH, TOO_LARGE)) {
            updated()
            prefs.edit().putString("failure.htd_16k.onnx", reason).commit()
            run()
            assertEquals(reason, 0, jobs().size)
        }
    }

    @Test
    fun aPassingFailureEnqueuesTheDownload() {
        updated()
        prefs.edit().putString("failure.htd_16k.onnx", "HTTP 404").commit()
        run()
        assertEquals(1, jobs().size)
    }

    @Test
    fun aPartialFileEnqueuesTheDownload() {
        updated()
        put("htd_16k.onnx.part")
        run()
        assertEquals(1, jobs().size)
        assertTrue(File(dir, "htd_16k.onnx.part").exists())
    }

    @Test
    fun theAppsOwnDownloadDoesNotEnqueueAgain() {
        updated()
        put("htd_16k.onnx")
        run()
        assertEquals(0, jobs().size)
    }

    @Test
    fun deletingTheModelsEnqueuesNothing() {
        updated()
        store().delete()
        run()
        assertEquals(0, jobs().size)
        assertEquals(0, dir.list()!!.size)
    }

    @Test
    fun deletingTheOldFileEnqueuesNothing() {
        updated()
        put("htd_16k.onnx", "htdemucs.onnx.part")
        run()
        assertEquals(
            listOf("htd_16k.onnx", "mms.onnx", "mms_vocab.json"),
            dir.list()!!.sorted(),
        )
        assertEquals(0, jobs().size)
    }

    @Test
    fun aReadThatThrowsEnqueuesNothingAndIsTriedLater() {
        updated()
        wanted = { error("the settings cannot be read") }
        run()
        assertEquals(0, jobs().size)
        wanted = { true }
        run()
        assertEquals(1, jobs().size)
    }

    @Test
    fun aFailureOfTheOldFilesRemovalDoesNotKeepTheDownloadBack() {
        updated()
        val failing =
            object : SharedPreferences by prefs {
                override fun contains(key: String?): Boolean = error("cannot be read")
            }
        run(store(failing))
        assertEquals(1, jobs().size)
    }

    @Test
    fun theAppsOwnUpkeepReadsItsStoreItsSettingsAndItsWorkManager() {
        val models = File(context.filesDir, "models").also { it.mkdirs() }
        val appPrefs = context.getSharedPreferences("models", Context.MODE_PRIVATE)
        try {
            modelStore(context).consent()
            File(models, "htdemucs.onnx").writeText("x")
            lyricsModelUpkeep(context).run()
            assertEquals(0, models.list()!!.size)
            assertEquals(1, jobs().size)
        } finally {
            models.deleteRecursively()
            appPrefs.edit().clear().commit()
        }
    }
}
