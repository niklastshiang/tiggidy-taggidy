package ng.tshia.tiggidytaggidy.debug

import android.os.Bundle
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity

/**
 * Debug only: looks lyrics up at LRCLIB and aligns them with a song of `Music/TiggidyTest/` (phone
 * check of SPEC-lyrics). `--es action lookup|align|cancel --es song <display name>` does one action
 * at once, off the main thread; every result line is logged with the tag `TiggidyLyrics`.
 */
class LyricsDebugActivity : ComponentActivity() {
    private lateinit var view: TextView
    private val shown = ArrayDeque<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        view = TextView(this)
        setContentView(ScrollView(this).apply { addView(view) })
        val name = intent.getStringExtra(EXTRA_ACTION)
        val action = parseLyricsAction(name)
        if (action == null) {
            val line = "action=$name error=unknown action (use $LYRICS_ACTION_USAGE)"
            Log.i(LYRICS_TAG, line)
            show(line)
            return
        }
        val song = intent.getStringExtra(EXTRA_SONG)
        val controller =
            LyricsDebugController(
                filesDir = applicationContext.filesDir,
                opener = MediaStoreSongOpener(applicationContext.contentResolver),
                log = { line ->
                    Log.i(LYRICS_TAG, line)
                    runOnUiThread { show(line) }
                },
            )
        Thread { controller.perform(action, song) }.start()
    }

    private fun show(line: String) {
        shown.addLast(line)
        while (shown.size > MAX_SHOWN) shown.removeFirst()
        view.text = shown.joinToString("\n")
    }

    companion object {
        private const val EXTRA_ACTION = "action"
        private const val EXTRA_SONG = "song"
        private const val MAX_SHOWN = 40
    }
}
