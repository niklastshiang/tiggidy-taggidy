package ng.tshia.tiggidytaggidy.spike.colours

import android.app.Activity
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import kotlin.concurrent.thread
import kotlin.system.measureNanoTime

/**
 * The timing on the phone: every way over every cover in the app's external files folder
 * (`covers/`, pushed by adb), the first call apart (it loads classes), then the median of
 * [REPEATS]. The table goes to the screen and to logcat under the tag `covercolours`.
 */
class TimingActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = TextView(this).apply { setPadding(32, 96, 32, 32) }
        setContentView(ScrollView(this).apply { addView(text) })
        thread {
            val report = measure()
            Log.i(TAG, report)
            runOnUiThread { text.text = report }
        }
    }

    private fun measure(): String {
        val files =
            File(getExternalFilesDir(null), "covers").listFiles()?.sortedBy { it.name }.orEmpty()
        if (files.isEmpty()) return "No covers in ${getExternalFilesDir(null)}/covers"
        val lines = mutableListOf("way; first call ms; median ms; slowest ms; decode median ms")
        val decodes = mutableListOf<Double>()
        val covers =
            files.mapNotNull { file ->
                var decoded: android.graphics.Bitmap? = null
                decodes += measureNanoTime { decoded = BitmapFactory.decodeFile(file.path) } / 1e6
                decoded
            }
        for (way in ways) {
            val first = measureNanoTime { way.make(covers.first()) } / 1e6
            val times =
                covers.flatMap { cover ->
                    List(REPEATS) { measureNanoTime { way.make(cover) } / 1e6 }
                }
            lines +=
                "%s; %.1f; %.2f; %.2f; %.1f"
                    .format(way.id, first, times.sorted()[times.size / 2], times.max(), median(decodes))
        }
        return lines.joinToString("\n")
    }

    private fun median(values: List<Double>) = values.sorted()[values.size / 2]

    private companion object {
        const val TAG = "covercolours"
        const val REPEATS = 5
    }
}
