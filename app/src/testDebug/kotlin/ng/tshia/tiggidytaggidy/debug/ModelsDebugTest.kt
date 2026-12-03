package ng.tshia.tiggidytaggidy.debug

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.ModelBench
import ng.tshia.tiggidytaggidy.core.ModelException
import ng.tshia.tiggidytaggidy.core.ModelKind
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.models.ModelDownloadScheduler
import ng.tshia.tiggidytaggidy.models.ModelStore
import ng.tshia.tiggidytaggidy.models.Progress
import ng.tshia.tiggidytaggidy.models.modelStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog

private val BENCH = ModelBench(openMs = 120uL, runMs = 3400uL, outputShapes = listOf("1x2x3", "4"))

@RunWith(RobolectricTestRunner::class)
class ModelsDebugTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val prefs = app.getSharedPreferences("models-debug-test", Context.MODE_PRIVATE)
    private val dir = File(app.filesDir, "models-debug-test")
    private lateinit var store: ModelStore
    private lateinit var manager: WorkManager
    private val runs = mutableListOf<Pair<String, ModelKind>>()

    @Before
    fun setUp() {
        dir.deleteRecursively()
        prefs.edit().clear().commit()
        store = ModelStore(dir, prefs, Manifest.PINNED)
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        manager = WorkManager.getInstance(app)
        ModelsDebugHooks.runner = ModelRunner { path, kind ->
            runs += path to kind
            BENCH
        }
        ShadowLog.reset()
    }

    @After
    fun cleanUp() {
        dir.deleteRecursively()
        app.filesDir.resolve("models").deleteRecursively()
        prefs.edit().clear().commit()
    }

    private fun controller() = ModelsDebugController(store, manager, ModelsDebugHooks.runner)

    private fun logged() = ShadowLog.getLogsForTag(MODELS_TAG).map { it.msg }

    private fun putReady(name: String) {
        dir.mkdirs()
        File(dir, name).writeText("x")
    }

    private fun job() = manager.getWorkInfosForUniqueWork(ModelDownloadScheduler.WORK).get()

    // Pure formatting and parsing.

    @Test
    fun actionsAreParsedByName() {
        assertEquals(ModelsAction.CONSENT, parseModelsAction("consent"))
        assertEquals(ModelsAction.DOWNLOAD, parseModelsAction("download"))
        assertEquals(ModelsAction.DOWNLOAD_NOW, parseModelsAction("download_now"))
        assertEquals(ModelsAction.DELETE, parseModelsAction("delete"))
        assertEquals(ModelsAction.RUN, parseModelsAction("run"))
        assertEquals(ModelsAction.STATE, parseModelsAction("state"))
        assertNull(parseModelsAction("Consent"))
        assertNull(parseModelsAction(null))
    }

    @Test
    fun aFileStateIsReadableAndALogTokenHasNoSpaces() {
        assertEquals("Missing", formatFileState(FileState.Missing))
        assertEquals("Partial 1234 B", formatFileState(FileState.Partial(1234)))
        assertEquals("Ready", formatFileState(FileState.Ready))
        assertEquals("Failed: HTTP 503", formatFileState(FileState.Failed("HTTP 503")))
        assertEquals("missing", logToken(FileState.Missing))
        assertEquals("partial:1234", logToken(FileState.Partial(1234)))
        assertEquals("ready", logToken(FileState.Ready))
        assertEquals("failed:HTTP_503", logToken(FileState.Failed("HTTP 503")))
        assertEquals("failed:a_b", logToken(FileState.Failed("a\nb")))
    }

    @Test
    fun theStateTextHasOneLinePerFile() {
        assertEquals(
            "mms.onnx: Ready\nmms_vocab.json: Missing",
            formatStateText(
                linkedMapOf("mms.onnx" to FileState.Ready, "mms_vocab.json" to FileState.Missing),
            ),
        )
    }

    @Test
    fun theJobLineSaysStateAndProgress() {
        assertEquals("Job: none", formatJob(null, null))
        assertEquals("Job: ENQUEUED", formatJob(WorkInfo.State.ENQUEUED, null))
        assertEquals(
            "Job: RUNNING 1.5 of 441.5 MB (0%)",
            formatJob(WorkInfo.State.RUNNING, Progress(1_500_000, 441_500_000)),
        )
        assertEquals(
            "Job: RUNNING 0.0 of 0.0 MB (0%)",
            formatJob(WorkInfo.State.RUNNING, Progress(0, 0)),
        )
        assertEquals(
            "Job: SUCCEEDED 441.5 of 441.5 MB (100%)",
            formatJob(WorkInfo.State.SUCCEEDED, Progress(441_500_000, 441_500_000)),
        )
    }

    @Test
    fun aRunLineHasTheTimingsOrTheError() {
        assertEquals(
            "action=run model=mms open=120 run=3400 shapes=1x2x3,4",
            formatRunLine("mms", BENCH, null),
        )
        assertEquals("action=run model=mms error=a b", formatRunLine("mms", null, "a\nb"))
    }

    // The controller.

    @Test
    fun consentIsRecordedAndLogged() {
        assertEquals(
            listOf("action=consent consent=true"),
            controller().perform(ModelsAction.CONSENT),
        )
        assertTrue(store.hasConsent)
        assertEquals(listOf("action=consent consent=true"), logged())
    }

    @Test
    fun downloadWithoutConsentEnqueuesNothing() {
        assertEquals(
            listOf("action=download enqueued=false reason=no-consent"),
            controller().perform(ModelsAction.DOWNLOAD),
        )
        assertEquals(
            listOf("action=download_now enqueued=false reason=no-consent"),
            controller().perform(ModelsAction.DOWNLOAD_NOW),
        )
        assertTrue(job().isEmpty())
    }

    @Test
    fun downloadEnqueuesTheUnmeteredJob() {
        store.consent()
        assertEquals(
            listOf("action=download enqueued=true network=unmetered"),
            controller().perform(ModelsAction.DOWNLOAD),
        )
        assertEquals(NetworkType.UNMETERED, job().single().constraints.requiredNetworkType)
    }

    @Test
    fun downloadNowReplacesItWithAJobForAnyNetwork() {
        store.consent()
        controller().perform(ModelsAction.DOWNLOAD)
        val first = job().single().id
        assertEquals(
            listOf("action=download_now enqueued=true network=any"),
            controller().perform(ModelsAction.DOWNLOAD_NOW),
        )
        val now = job().single { it.state != WorkInfo.State.CANCELLED }
        assertFalse(now.id == first)
        assertEquals(NetworkType.CONNECTED, now.constraints.requiredNetworkType)
    }

    @Test
    fun deleteCancelsTheJobFreesTheFilesAndTakesTheConsentBack() {
        store.consent()
        controller().perform(ModelsAction.DOWNLOAD)
        putReady("mms.onnx")
        val lines = controller().perform(ModelsAction.DELETE)
        assertEquals(
            listOf("action=delete mms.onnx=missing mms_vocab.json=missing htdemucs.onnx=missing"),
            lines,
        )
        assertEquals(WorkInfo.State.CANCELLED, job().single().state)
        assertFalse(store.hasConsent)
    }

    @Test
    fun stateListsConsentFilesAndTheJob() {
        putReady("mms.onnx")
        assertEquals(
            listOf(
                "action=state consent=false job=none mms.onnx=ready mms_vocab.json=missing " +
                    "htdemucs.onnx=missing",
            ),
            controller().perform(ModelsAction.STATE),
        )
        store.consent()
        controller().perform(ModelsAction.DOWNLOAD)
        val line = controller().perform(ModelsAction.STATE).single()
        assertTrue(line, line.startsWith("action=state consent=true job=ENQUEUED mms.onnx=ready"))
    }

    @Test
    fun runOpensTheReadyFilesAndLogsOneLineEach() {
        putReady("mms.onnx")
        putReady("htdemucs.onnx")
        val lines = controller().perform(ModelsAction.RUN)
        assertEquals(
            listOf(
                File(dir, "mms.onnx").path to ModelKind.MMS,
                File(dir, "htdemucs.onnx").path to ModelKind.DEMUCS,
            ),
            runs,
        )
        assertEquals(
            listOf(
                "action=run model=mms open=120 run=3400 shapes=1x2x3,4",
                "action=run model=demucs open=120 run=3400 shapes=1x2x3,4",
            ),
            lines,
        )
        assertEquals(lines, logged())
    }

    @Test
    fun runSaysWhichFileIsNotReadyAndWhatFailed() {
        putReady("htdemucs.onnx")
        val failing = ModelRunner { _, _ -> throw ModelException.Load("bad file") }
        val lines = ModelsDebugController(store, manager, failing).perform(ModelsAction.RUN)
        assertEquals(
            listOf(
                "action=run model=mms error=not ready",
                "action=run model=demucs error=bad file",
            ),
            lines,
        )
        val link = ModelRunner { _, _ -> throw UnsatisfiedLinkError("no core") }
        assertEquals(
            "action=run model=demucs error=no core",
            ModelsDebugController(store, manager, link).perform(ModelsAction.RUN)[1],
        )
        val plain = ModelRunner { _, _ -> throw IllegalStateException() }
        assertEquals(
            "action=run model=demucs error=IllegalStateException",
            ModelsDebugController(store, manager, plain).perform(ModelsAction.RUN)[1],
        )
    }

    // The activity.

    private fun waitFor(scenario: ActivityScenario<ModelsDebugActivity>, what: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (what()) return
            Thread.sleep(10)
        }
        assertTrue("timed out; log: ${logged()}", what())
    }

    private fun launch(action: String?) =
        ActivityScenario.launch<ModelsDebugActivity>(
            Intent(app, ModelsDebugActivity::class.java).apply {
                action?.let { putExtra("action", it) }
            },
        )

    private fun ActivityScenario<ModelsDebugActivity>.text(id: Int): String {
        var text = ""
        onActivity { text = it.findViewById<TextView>(id).text.toString() }
        return text
    }

    @Test
    fun anIntentExtraPerformsTheActionAndLogsIt() {
        launch("consent").use { scenario ->
            waitFor(scenario) { logged().isNotEmpty() }
            assertEquals(listOf("action=consent consent=true"), logged())
            assertTrue(modelStore(app).hasConsent)
        }
    }

    @Test
    fun anUnknownActionIsLoggedAsAnError() {
        launch("fly").use { scenario ->
            waitFor(scenario) { logged().isNotEmpty() }
            assertEquals(
                listOf(
                    "action=fly error=unknown action " +
                        "(use consent|download|download_now|delete|run|state)",
                ),
                logged(),
            )
        }
    }

    @Test
    fun withoutAnActionNothingIsLoggedAndTheStateIsShown() {
        launch(null).use { scenario ->
            waitFor(scenario) { scenario.text(R.id.models_state).contains("mms.onnx: Missing") }
            assertTrue(scenario.text(R.id.models_state).contains("htdemucs.onnx: Missing"))
            assertEquals("Job: none", scenario.text(R.id.models_job))
            assertTrue(logged().isEmpty())
        }
    }

    @Test
    fun theButtonsPerformTheirActions() {
        launch(null).use { scenario ->
            fun click(id: Int) = scenario.onActivity { it.findViewById<Button>(id).performClick() }
            click(R.id.models_consent)
            waitFor(scenario) { logged().size == 1 }
            click(R.id.models_download)
            waitFor(scenario) { logged().size == 2 }
            click(R.id.models_download_now)
            waitFor(scenario) { logged().size == 3 }
            click(R.id.models_run)
            waitFor(scenario) { logged().size == 5 }
            click(R.id.models_delete)
            waitFor(scenario) { logged().size == 6 }
            assertEquals(
                listOf(
                    "action=consent",
                    "action=download",
                    "action=download_now",
                    "action=run",
                    "action=run",
                    "action=delete",
                ),
                logged().map { it.substringBefore(" ") },
            )
        }
    }
}
