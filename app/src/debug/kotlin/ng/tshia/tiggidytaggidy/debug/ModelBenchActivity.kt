package ng.tshia.tiggidytaggidy.debug

import android.os.Bundle
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.work.WorkManager
import ng.tshia.tiggidytaggidy.R

/**
 * Debug only: runs one model case from the intent extras `case` (mms, demucs or maest-song),
 * `lean`, `job` and `mode`. `maest-song` hears the first file, by name, of `filesDir/bench` with
 * MAEST from `filesDir/models`, decoding included. Without `job` or `mode` it runs in front, on a
 * background thread, and shows the result line. With `job` (or `mode` = job) it hands the run to
 * WorkManager and closes at once, so the work runs with the app in the background; `mode` = fgs
 * does the same, but the job then tries to start [ModelBenchService] and the run happens there.
 * `mode` wins over `job`. `delay` (seconds) holds the job back, so the app is no longer "recently
 * visible" when it starts.
 */
class ModelBenchActivity : ComponentActivity() {
    private lateinit var view: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val caseName = intent.getStringExtra(EXTRA_CASE)
        val lean = intent.getBooleanExtra(EXTRA_LEAN, false)
        val mode =
            parseBenchMode(
                intent.getStringExtra(EXTRA_MODE),
                intent.getBooleanExtra(EXTRA_JOB, false),
            )
        if (mode != BenchMode.FOREGROUND) {
            val delay = intent.getIntExtra(EXTRA_DELAY, 0).toLong()
            WorkManager.getInstance(this)
                .enqueue(ModelBenchWorker.request(caseName, lean, mode, delay))
            finish()
            return
        }
        view =
            TextView(this).apply {
                text = getString(R.string.model_bench_running, caseName ?: "none")
            }
        setContentView(view)
        val filesDir = applicationContext.filesDir
        Thread {
            val line = runAndLogBench(filesDir, caseName, lean, BenchMode.FOREGROUND)
            runOnUiThread { view.text = line }
        }
            .start()
    }

    private companion object {
        const val EXTRA_CASE = "case"
        const val EXTRA_LEAN = "lean"
        const val EXTRA_JOB = "job"
        const val EXTRA_MODE = "mode"
        const val EXTRA_DELAY = "delay"
    }
}
