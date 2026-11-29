package ng.tshia.tiggidytaggidy.debug

import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.work.WorkInfo
import androidx.work.WorkManager
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.models.ModelDownloadScheduler
import ng.tshia.tiggidytaggidy.models.modelStore

/**
 * Debug only: consent, download, delete and run the model files by hand (phone check of
 * SPEC-models). `--es action consent|download|download_now|delete|run|state` does one action at
 * once; every action logs one line per result with the tag `TiggidyModels`.
 */
class ModelsDebugActivity : ComponentActivity() {
    private val store by lazy { modelStore(this) }
    private val controller by lazy {
        ModelsDebugController(store, WorkManager.getInstance(this), ModelsDebugHooks.runner)
    }
    private lateinit var stateView: TextView
    private lateinit var jobView: TextView
    private lateinit var outputView: TextView
    private var job: WorkInfo? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun button(id: Int, label: Int, action: ModelsAction) {
            column.addView(
                Button(this).apply {
                    this.id = id
                    setText(label)
                    setOnClickListener { perform(action) }
                },
            )
        }
        button(R.id.models_consent, R.string.models_consent, ModelsAction.CONSENT)
        button(R.id.models_download, R.string.models_download, ModelsAction.DOWNLOAD)
        button(R.id.models_download_now, R.string.models_download_now, ModelsAction.DOWNLOAD_NOW)
        button(R.id.models_delete, R.string.models_delete, ModelsAction.DELETE)
        button(R.id.models_run, R.string.models_run, ModelsAction.RUN)
        stateView = TextView(this).apply { id = R.id.models_state }
        jobView = TextView(this).apply { id = R.id.models_job }
        outputView = TextView(this).apply { id = R.id.models_output }
        listOf(stateView, jobView, outputView).forEach(column::addView)
        setContentView(ScrollView(this).apply { addView(column) })

        WorkManager.getInstance(this)
            .getWorkInfosForUniqueWorkLiveData(ModelDownloadScheduler.WORK)
            .observe(this) {
                job = it.firstOrNull()
                refresh()
            }
        refresh()

        intent.getStringExtra(EXTRA_ACTION)?.let { name ->
            val action = parseModelsAction(name)
            if (action == null) {
                Log.i(MODELS_TAG, "action=$name error=unknown action (use $MODELS_ACTION_USAGE)")
            } else {
                perform(action)
            }
        }
    }

    private fun refresh() {
        stateView.text = formatStateText(store.state())
        jobView.text = formatJob(job?.state, progressOf(job))
    }

    private fun perform(action: ModelsAction) {
        Thread {
            val lines = controller.perform(action)
            runOnUiThread {
                outputView.text = lines.joinToString("\n")
                refresh()
            }
        }
            .start()
    }

    private companion object {
        const val EXTRA_ACTION = "action"
    }
}
