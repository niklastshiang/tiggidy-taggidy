package ng.tshia.affinityprobe

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.TextView

/** Keeps the app on screen and starts the service when the intent names a run. */
class ProbeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(TextView(this).apply { text = "Affinity probe\nLog tag: $TAG" })
        if (savedInstanceState == null) start(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        start(intent)
    }

    override fun onResume() {
        super.onResume()
        onScreen = true
    }

    override fun onPause() {
        onScreen = false
        super.onPause()
    }

    private fun start(intent: Intent) {
        if (!intent.hasExtra(ProbeService.RUN)) return
        startForegroundService(Intent(this, ProbeService::class.java).putExtras(intent))
    }

    companion object {
        const val TAG = "AffinityProbe"

        /** Whether the activity is resumed; written to every log line. */
        @Volatile var onScreen = false
    }
}
