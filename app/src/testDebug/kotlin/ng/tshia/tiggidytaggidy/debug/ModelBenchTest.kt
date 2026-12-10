package ng.tshia.tiggidytaggidy.debug

import android.app.Application
import android.app.Notification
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
import ng.tshia.tiggidytaggidy.core.GenreException
import ng.tshia.tiggidytaggidy.core.ModelBench
import ng.tshia.tiggidytaggidy.core.ModelException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog

private val STATUS = "Name:\ttiggidy\nVmHWM:\t2097152 kB\nVmRSS:\t1048576 kB\n"
private val BENCH =
    ModelBench(openMs = 120uL, runMs = 3400uL, outputShapes = listOf("1x2x4x343980"))

@RunWith(RobolectricTestRunner::class)
class ModelBenchTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val defaultStart = BenchHooks.startService
    private val defaultHear = BenchHooks.hear
    private val defaultNanos = BenchHooks.nanos
    private val defaultCpuset: (String) -> String? = ::readTrimmed
    private val calls = mutableListOf<Triple<String, BenchCase, Boolean>>()

    @Before
    fun fakeTheCore() {
        File(app.filesDir, "models").mkdirs()
        BenchHooks.status = { STATUS }
        BenchHooks.cpuset = { path -> if (path.endsWith("/cpuset")) "/cs${path.length}" else null }
        BenchHooks.startService = defaultStart
        BenchHooks.hear = defaultHear
        BenchHooks.nanos = defaultNanos
        BenchHooks.bench = { path, case, lean ->
            calls += Triple(path, case, lean)
            BENCH
        }
        ShadowLog.reset()
    }

    @After
    fun cleanUp() {
        BenchHooks.startService = defaultStart
        BenchHooks.hear = defaultHear
        BenchHooks.nanos = defaultNanos
        File(app.filesDir, "models").deleteRecursively()
        File(app.filesDir, "bench").deleteRecursively()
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
            "case=other lean=false mode=job error=unknown case (use mms, demucs or maest-song)",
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

    private fun putSong(name: String) =
        File(app.filesDir, "bench").apply { mkdirs() }.resolve(name).apply { writeText("song") }

    private fun putMaest() = File(app.filesDir, "models/$MAEST_FILE").writeText("x")

    @Test
    fun aSongIsHeardWithMaestAndTheLineSaysItsTimeAndBestStyle() {
        putMaest()
        putSong("b.flac")
        val song = putSong("a.mp3")
        val heard = mutableListOf<Pair<String, String>>()
        BenchHooks.hear = { fd, model ->
            heard += File("/proc/self/fd/$fd").canonicalPath to model
            listOf(0.1f, 0.84f, 0.3f)
        }
        val ticks = ArrayDeque(listOf(5_000_000L, 21_505_000_000L))
        BenchHooks.nanos = { ticks.removeFirst() }
        assertEquals(
            "case=maest-song mode=fgs song=a.mp3 ms=21500 styles=3 best=1:0.840 peak=2048 rss=1024",
            runBenchLine(app.filesDir, "maest-song", false, BenchMode.FGS),
        )
        assertEquals(
            listOf(song.canonicalPath to File(app.filesDir, "models/$MAEST_FILE").path),
            heard,
        )
        assertTrue(calls.isEmpty())
    }

    @Test
    fun withoutTheModelOrASongNothingIsHeard() {
        BenchHooks.hear = { _, _ -> error("not reached") }
        val model = runBenchLine(app.filesDir, "maest-song", false, BenchMode.JOB)
        assertTrue(
            model,
            model.startsWith("case=maest-song lean=false mode=job error=model file missing: "),
        )
        putMaest()
        assertEquals(
            "case=maest-song lean=false mode=job error=no song in ${File(app.filesDir, "bench").path}",
            runBenchLine(app.filesDir, "maest-song", false, BenchMode.JOB),
        )
    }

    @Test
    fun aSongThatCannotBeHeardIsAnErrorLine() {
        putMaest()
        putSong("a.opus")
        BenchHooks.hear = { _, _ -> throw GenreException.Unsupported("Opus") }
        assertEquals(
            "case=maest-song lean=false mode=fgs error=Opus",
            runBenchLine(app.filesDir, "maest-song", false, BenchMode.FGS),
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
        assertEquals(2, log.size)
        assertTrue(log[0], log[0].startsWith("mode=job job-start ignoringBatteryOptimizations="))
        assertTrue(log[1], log[1].startsWith("case=demucs lean=true mode=job open=120"))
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
        assertEquals(2, log.size)
        assertTrue(log[1], log[1].startsWith("case=mms lean=false mode=job open=120"))
    }

    @Test
    fun theModeExtraWinsOverTheJobFlag() {
        assertEquals(BenchMode.FGS, parseBenchMode("fgs", false))
        assertEquals(BenchMode.FGS, parseBenchMode("fgs", true))
        assertEquals(BenchMode.JOB, parseBenchMode("job", false))
        assertEquals(BenchMode.FOREGROUND, parseBenchMode("foreground", true))
        assertEquals(BenchMode.JOB, parseBenchMode(null, true))
        assertEquals(BenchMode.JOB, parseBenchMode("other", true))
        assertEquals(BenchMode.FOREGROUND, parseBenchMode(null, false))
    }

    @Test
    fun theLogLinesOfTheFgsModeHaveTheirFormats() {
        assertEquals(
            "mode=fgs job-start ignoringBatteryOptimizations=true cpuset=/background",
            formatJobStartLine(BenchMode.FGS, true, "/background"),
        )
        assertEquals(
            "mode=job job-start ignoringBatteryOptimizations=false cpuset=unknown",
            formatJobStartLine(BenchMode.JOB, false, null),
        )
        assertEquals("mode=fgs start=ok", formatFgsStartLine(null))
        assertEquals(
            "mode=fgs start=failed reason=IllegalStateException: not allowed a b",
            formatFgsStartLine(IllegalStateException("not allowed\na b")),
        )
        assertEquals(
            "mode=fgs start=failed reason=SecurityException: ",
            formatFgsStartLine(SecurityException()),
        )
        assertEquals(
            "mode=fgs cpuset phase=end tid=7 thread=/top-app process=unknown",
            formatCpusetLine("end", 7, "/top-app", null),
        )
        assertEquals(
            "mode=fgs cpuset phase=begin tid=7 thread=unknown process=/background",
            formatCpusetLine("begin", 7, null, "/background"),
        )
    }

    @Test
    fun theCpusetIsReadFromTheThreadAndTheProcessFile() {
        val paths = mutableListOf<String>()
        BenchHooks.cpuset = { path ->
            paths += path
            "/x"
        }
        assertEquals(
            "mode=fgs cpuset phase=begin tid=42 thread=/x process=/x",
            readCpusetLine("begin", 42),
        )
        assertEquals(listOf("/proc/self/task/42/cpuset", "/proc/self/cpuset"), paths)
    }

    @Test
    fun theDefaultCpusetHookReadsAFileAndSurvivesAMissingOne() {
        BenchHooks.cpuset = defaultCpuset
        val file = File(app.filesDir, "cpuset").apply { writeText("/background\n") }
        assertEquals("/background", BenchHooks.cpuset(file.path))
        assertNull(BenchHooks.cpuset(File(app.filesDir, "nope").path))
    }

    private fun fgsWork(): List<String> {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        val request = ModelBenchWorker.request("mms", true, BenchMode.FGS)
        val manager = WorkManager.getInstance(app)
        manager.enqueue(request).result.get()
        assertEquals(WorkInfo.State.SUCCEEDED, manager.getWorkInfoById(request.id).get()?.state)
        return lines()
    }

    @Test
    fun theFgsWorkerStartsTheServiceAndLogsOk() {
        val log = fgsWork()
        assertEquals(2, log.size)
        assertTrue(
            log[0],
            log[0].startsWith("mode=fgs job-start ignoringBatteryOptimizations=false"),
        )
        assertEquals("mode=fgs start=ok", log[1])
        val started = shadowOf(app).nextStartedService
        assertEquals(ModelBenchService::class.java.name, started.component?.className)
        assertEquals("mms", started.getStringExtra("case"))
        assertTrue(started.getBooleanExtra("lean", false))
    }

    @Test
    fun aRefusedServiceStartIsLoggedWithItsReason() {
        BenchHooks.startService = { _, _ -> throw IllegalStateException("denied") }
        assertEquals("mode=fgs start=failed reason=IllegalStateException: denied", fgsWork()[1])
        ShadowLog.reset()
        BenchHooks.startService = { _, _ -> throw SecurityException("no permission") }
        assertEquals("mode=fgs start=failed reason=SecurityException: no permission", fgsWork()[1])
    }

    @Test
    fun theActivityWithModeFgsEnqueuesTheJobAndFinishes() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        launch("case" to "demucs", "mode" to "fgs").use { scenario ->
            assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, scenario.state)
        }
        assertEquals("mode=fgs start=ok", lines()[1])
        assertEquals(
            "demucs",
            shadowOf(app).nextStartedService.getStringExtra("case"),
        )
    }

    private fun waitForLines(count: Int): List<String> {
        val deadline = System.currentTimeMillis() + 5_000
        while (lines().size < count && System.currentTimeMillis() < deadline) Thread.sleep(10)
        return lines()
    }

    @Test
    fun theServiceGoesToTheForegroundRunsTheCaseAndStops() {
        putModel(BenchCase.MMS)
        val service =
            Robolectric.buildService(
                    ModelBenchService::class.java,
                    ModelBenchService.intent(app, "mms", false),
                )
                .create()
                .startCommand(0, 1)
        val log = waitForLines(3)
        assertEquals(3, log.size)
        assertTrue(log[0], log[0].startsWith("mode=fgs cpuset phase=begin tid="))
        assertTrue(log[1], log[1].startsWith("case=mms lean=false mode=fgs open=120"))
        assertTrue(log[2], log[2].startsWith("mode=fgs cpuset phase=end tid="))
        assertTrue(log[2], log[2].contains(" thread=/cs"))
        val shadow = shadowOf(service.get())
        val deadline = System.currentTimeMillis() + 5_000
        while (!shadow.isStoppedBySelf && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue(shadow.isStoppedBySelf)
        assertNull(service.get().onBind(null))
    }

    @Test
    fun aTimeoutStopsTheService() {
        val service = Robolectric.buildService(ModelBenchService::class.java).create().get()
        service.onTimeout(1, 2)
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertEquals("mode=fgs timeout startId=1 type=2", lines().last())
    }

    @Test
    fun aServiceStartedWithoutExtrasLogsAnErrorLineForTheCase() {
        val controller = Robolectric.buildService(ModelBenchService::class.java).create()
        controller.get().onStartCommand(null, 0, 1)
        val log = waitForLines(3)
        assertTrue(log[1], log[1].startsWith("case=none lean=false mode=fgs error="))
    }

    @Test
    fun aServiceThatMayNotGoToTheForegroundLogsWhyAndStops() {
        val service = Robolectric.buildService(RefusingService::class.java).create().get()
        service.onStartCommand(null, 0, 1)
        assertEquals("mode=fgs start=failed reason=IllegalStateException: blocked", lines().last())
        assertTrue(shadowOf(service).isStoppedBySelf)
    }
}

/** A service whose system refuses [startForeground], as from a background start. */
class RefusingService : ModelBenchService() {
    override fun enterForeground(notification: Notification) {
        throw IllegalStateException("blocked")
    }
}
