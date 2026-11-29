package ng.tshia.tiggidytaggidy.debug

import android.app.Application
import android.content.Intent
import android.os.Looper
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import ng.tshia.tiggidytaggidy.core.ModelBench
import ng.tshia.tiggidytaggidy.core.ModelException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog

private val STATUS = "Name:\ttiggidy\nVmHWM:\t2097152 kB\nVmRSS:\t1048576 kB\n"
private val BENCH =
    ModelBench(openMs = 120uL, runMs = 3400uL, outputShapes = listOf("1x2x4x343980"))

@RunWith(RobolectricTestRunner::class)
class ModelBenchTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val calls = mutableListOf<Triple<String, BenchCase, Boolean>>()

    @Before
    fun fakeTheCore() {
        File(app.filesDir, "models").mkdirs()
        BenchHooks.status = { STATUS }
        BenchHooks.bench = { path, case, lean ->
            calls += Triple(path, case, lean)
            BENCH
        }
        ShadowLog.reset()
    }

    @After
    fun cleanUp() {
        File(app.filesDir, "models").deleteRecursively()
    }

    private fun putModel(case: BenchCase) = File(app.filesDir, "models/${case.file}").writeText("x")

    private fun lines() = ShadowLog.getLogsForTag(MODELS_TAG).map { it.msg }

    @Test
    fun casesAreParsedByName() {
        assertEquals(BenchCase.MMS, parseBenchCase("mms"))
        assertEquals(BenchCase.DEMUCS, parseBenchCase("demucs"))
        assertNull(parseBenchCase("Mms"))
        assertNull(parseBenchCase(null))
    }

    @Test
    fun theModelFilesAreInTheModelsFolder() {
        assertEquals("/x/models/mms.onnx", benchModelFile(File("/x"), BenchCase.MMS).path)
        assertEquals("/x/models/htdemucs.onnx", benchModelFile(File("/x"), BenchCase.DEMUCS).path)
    }

    @Test
    fun aResultLineHasEveryField() {
        assertEquals(
            "case=demucs lean=true mode=job open=120 run=3400 shapes=1x2x4x343980 peak=2048 rss=1024",
            formatBenchLine("demucs", true, BenchMode.JOB, BENCH, null, STATUS),
        )
    }

    @Test
    fun severalShapesAreCommaSeparatedAndUnknownMemoryIsSaid() {
        val two = ModelBench(1uL, 2uL, listOf("1x2", "3"))
        assertEquals(
            "case=mms lean=false mode=foreground open=1 run=2 shapes=1x2,3 peak=unknown rss=unknown",
            formatBenchLine("mms", false, BenchMode.FOREGROUND, two, null, null),
        )
    }

    @Test
    fun anErrorLineIsOneLine() {
        assertEquals(
            "case=mms lean=false mode=job error=a b",
            formatBenchLine("mms", false, BenchMode.JOB, null, "a\nb", null),
        )
    }

    @Test
    fun vmRssIsParsedLikeVmHwm() {
        assertEquals(1024L, parseStatusMb(STATUS, "VmRSS"))
        assertEquals(2048L, parsePeakMemoryMb(STATUS))
        assertNull(parseStatusMb(STATUS, "VmSwap"))
    }

    @Test
    fun aRunPassesPathCaseAndLeanToTheBench() {
        putModel(BenchCase.DEMUCS)
        val line = runBenchLine(app.filesDir, "demucs", true, BenchMode.FOREGROUND)
        assertEquals(
            listOf(Triple(File(app.filesDir, "models/htdemucs.onnx").path, BenchCase.DEMUCS, true)),
            calls,
        )
        assertTrue(line, line.startsWith("case=demucs lean=true mode=foreground open=120 run=3400"))
    }

    @Test
    fun aMissingModelFileIsAnErrorLineWithoutARun() {
        val line = runBenchLine(app.filesDir, "mms", false, BenchMode.JOB)
        assertTrue(line, line.startsWith("case=mms lean=false mode=job error=model file missing: "))
        assertTrue(calls.isEmpty())
    }

    @Test
    fun anUnknownOrMissingCaseIsAnErrorLine() {
        assertEquals(
            "case=other lean=false mode=job error=unknown case (use mms or demucs)",
            runBenchLine(app.filesDir, "other", false, BenchMode.JOB),
        )
        assertTrue(runBenchLine(app.filesDir, null, false, BenchMode.JOB).startsWith("case=none "))
    }

    @Test
    fun aFailingBenchIsAnErrorLine() {
        putModel(BenchCase.MMS)
        BenchHooks.bench = { _, _, _ -> throw ModelException.Load("bad file") }
        assertEquals(
            "case=mms lean=false mode=job error=bad file",
            runBenchLine(app.filesDir, "mms", false, BenchMode.JOB),
        )
        BenchHooks.bench = { _, _, _ -> throw IllegalStateException() }
        assertEquals(
            "case=mms lean=false mode=job error=IllegalStateException",
            runBenchLine(app.filesDir, "mms", false, BenchMode.JOB),
        )
        BenchHooks.bench = { _, _, _ -> throw UnsatisfiedLinkError("no core") }
        assertEquals(
            "case=mms lean=false mode=job error=no core",
            runBenchLine(app.filesDir, "mms", false, BenchMode.JOB),
        )
    }

    @Test
    fun theRunIsLoggedAsOneLine() {
        putModel(BenchCase.MMS)
        val line = runAndLogBench(app.filesDir, "mms", false, BenchMode.JOB)
        assertEquals(listOf(line), lines())
    }

    @Test
    fun theWorkerRunsTheCaseInJobMode() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        putModel(BenchCase.DEMUCS)
        val request = ModelBenchWorker.request("demucs", true)
        val manager = WorkManager.getInstance(app)
        manager.enqueue(request).result.get()
        assertEquals(WorkInfo.State.SUCCEEDED, manager.getWorkInfoById(request.id).get()?.state)
        val log = lines()
        assertEquals(1, log.size)
        assertTrue(log[0], log[0].startsWith("case=demucs lean=true mode=job open=120"))
    }

    private fun launch(vararg extras: Pair<String, Any>) =
        ActivityScenario.launch<ModelBenchActivity>(
            Intent(app, ModelBenchActivity::class.java).apply {
                extras.forEach { (k, v) ->
                    if (v is Boolean) putExtra(k, v) else putExtra(k, v as String)
                }
            },
        )

    @Test
    fun theActivityRunsInFrontAndShowsTheLine() {
        putModel(BenchCase.MMS)
        launch("case" to "mms", "lean" to true).use { scenario ->
            var shown = ""
            val deadline = System.currentTimeMillis() + 5_000
            while (!shown.startsWith("case=") && System.currentTimeMillis() < deadline) {
                Thread.sleep(10)
                shadowOf(Looper.getMainLooper()).idle()
                scenario.onActivity {
                    shown =
                        it.findViewById<android.view.ViewGroup>(android.R.id.content).let { v ->
                            (v.getChildAt(0) as TextView).text.toString()
                        }
                }
            }
            assertTrue(shown, shown.startsWith("case=mms lean=true mode=foreground open=120"))
            assertEquals(listOf(shown), lines())
        }
    }

    @Test
    fun theActivityWithJobEnqueuesTheWorkAndFinishes() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        putModel(BenchCase.MMS)
        launch("case" to "mms", "job" to true).use { scenario ->
            assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, scenario.state)
        }
        val log = lines()
        assertEquals(1, log.size)
        assertTrue(log[0], log[0].startsWith("case=mms lean=false mode=job open=120"))
    }
}
