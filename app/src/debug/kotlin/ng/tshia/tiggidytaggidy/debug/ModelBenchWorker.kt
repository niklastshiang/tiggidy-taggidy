package ng.tshia.tiggidytaggidy.debug

import android.content.Context
import android.os.PowerManager
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** The background half of the model bench: one run of one case, the result line goes to the log. */
class ModelBenchWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val caseName = inputData.getString(KEY_CASE)
        val lean = inputData.getBoolean(KEY_LEAN, false)
        val mode = parseBenchMode(inputData.getString(KEY_MODE), true)
        val power = applicationContext.getSystemService(PowerManager::class.java)
        Log.i(
            MODELS_TAG,
            formatJobStartLine(
                mode,
                power.isIgnoringBatteryOptimizations(applicationContext.packageName),
                BenchHooks.cpuset("/proc/self/task/${android.os.Process.myTid()}/cpuset"),
            ),
        )
        if (mode == BenchMode.FGS) {
            val failure =
                try {
                    BenchHooks.startService(
                        applicationContext,
                        ModelBenchService.intent(applicationContext, caseName, lean),
                    )
                    null
                } catch (e: IllegalStateException) {
                    // ForegroundServiceStartNotAllowedException is one of these.
                    e
                } catch (e: SecurityException) {
                    e
                }
            Log.i(MODELS_TAG, formatFgsStartLine(failure))
        } else {
            runAndLogBench(applicationContext.filesDir, caseName, lean, BenchMode.JOB)
        }
        return Result.success()
    }

    companion object {
        private const val KEY_CASE = "case"
        private const val KEY_LEAN = "lean"
        private const val KEY_MODE = "mode"

        /**
         * A one-time request that runs [caseName] with the given memory setting in [mode], after
         * [delaySeconds] (so the app is no longer "recently visible" when the job starts).
         */
        fun request(
            caseName: String?,
            lean: Boolean,
            mode: BenchMode = BenchMode.JOB,
            delaySeconds: Long = 0,
        ): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<ModelBenchWorker>()
                .setInputData(
                    Data.Builder()
                        .apply { caseName?.let { putString(KEY_CASE, it) } }
                        .putBoolean(KEY_LEAN, lean)
                        .putString(KEY_MODE, mode.label)
                        .build(),
                )
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .build()
    }
}
