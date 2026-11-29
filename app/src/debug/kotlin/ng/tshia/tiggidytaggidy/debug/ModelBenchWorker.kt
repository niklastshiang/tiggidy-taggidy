package ng.tshia.tiggidytaggidy.debug

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters

/** The background half of the model bench: one run of one case, the result line goes to the log. */
class ModelBenchWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        runAndLogBench(
            applicationContext.filesDir,
            inputData.getString(KEY_CASE),
            inputData.getBoolean(KEY_LEAN, false),
            BenchMode.JOB,
        )
        return Result.success()
    }

    companion object {
        private const val KEY_CASE = "case"
        private const val KEY_LEAN = "lean"

        /** A one-time request that runs [caseName] with the given memory setting. */
        fun request(caseName: String?, lean: Boolean): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<ModelBenchWorker>()
                .setInputData(
                    Data.Builder()
                        .apply { caseName?.let { putString(KEY_CASE, it) } }
                        .putBoolean(KEY_LEAN, lean)
                        .build(),
                )
                .build()
    }
}
