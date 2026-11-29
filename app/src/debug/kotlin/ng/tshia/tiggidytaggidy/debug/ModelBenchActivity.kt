package ng.tshia.tiggidytaggidy.debug

import android.os.Bundle
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.work.WorkManager
import ng.tshia.tiggidytaggidy.R

/**
 * Debug only: runs one model case from the intent extras `case` (mms or demucs), `lean` and `job`.
 * Without `job` it runs in front, on a background thread, and shows the result line; with `job` it
 * hands the run to WorkManager and closes at once, so the work runs with the app in the background.
 */
class ModelBenchActivity : ComponentActivity() {
    private lateinit var view: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val caseName = intent.getStringExtra(EXTRA_CASE)
        val lean = intent.getBooleanExtra(EXTRA_LEAN, false)
        if (intent.getBooleanExtra(EXTRA_JOB, false)) {
            WorkManager.getInstance(this).enqueue(ModelBenchWorker.request(caseName, lean))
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
    }
}
