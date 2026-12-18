package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.pipeline.LookedUp
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Draws the song view's top (the cover with the back button and the menu button), the bar and what
 * lies under it down to the end of the card, in both modes, light and dark, and the note of the
 * lookup in its states at font scale 2.0, in native graphics, into
 * `app/build/pictures/app-shell-78/` for the eye. The asserts are only that something was drawn.
 */
abstract class SongLookupPictures(private val lang: String) : SongSuggestionsBase() {
    private fun write(name: String, image: Bitmap) {
        val dir = File("build/pictures/app-shell-78").apply { mkdirs() }
        File(dir, "$lang-$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(image.width > 0 && image.height > 200)
    }

    /** The view from its top to [tag]'s bottom edge. */
    private fun upTo(name: String, tag: String) {
        val bottom = compose.onNodeWithTag(tag).getBoundsInRoot().bottom.value
        val whole = compose.onRoot().captureToImage().asAndroidBitmap()
        val density = compose.activity.resources.displayMetrics.density
        val height = ((bottom + 24f) * density).toInt().coerceAtMost(whole.height)
        write(name, Bitmap.createBitmap(whole, 0, 0, whole.width, height))
    }

    private fun mode(mode: WriteMode) {
        settings = SettingsSnapshot(writeMode = mode)
        waiting += listOf(year(), genre("Synthpop"))
        lookup = { LookedUp.Found(2, written = false, unanswered = null) }
    }

    @Test
    fun automaticLight() {
        mode(WriteMode.AUTOMATIC)
        show()
        upTo("auto-light", SUGGESTIONS_CARD)
    }

    @Test
    fun automaticDark() {
        mode(WriteMode.AUTOMATIC)
        show(dark = true)
        upTo("auto-dark", SUGGESTIONS_CARD)
    }

    @Test
    fun manualLight() {
        mode(WriteMode.MANUAL)
        show()
        upTo("manual-light", SUGGESTIONS_CARD)
    }

    @Test
    fun automaticScale2() {
        mode(WriteMode.AUTOMATIC)
        show(fontScale = 2f)
        upTo("auto-scale2", SUGGESTIONS_CARD)
    }

    private fun noteAfter(name: String, end: LookedUp, scale: Float = 2f, dark: Boolean = false) {
        settings = SettingsSnapshot(writeMode = WriteMode.AUTOMATIC)
        lookup = { end }
        show(dark = dark, fontScale = scale)
        compose.onNodeWithTag(SONG_MORE).performClick()
        compose.onNodeWithTag(SONG_LOOK).performClick()
        compose.waitForIdle()
        controller.lookJob?.let { runBlocking { it.join() } }
        compose.waitForIdle()
        upTo(name, SONG_LOOK_NOTE)
    }

    @Test fun noteFound() = noteAfter("note-found", LookedUp.Found(2, false, null))

    @Test fun noteNothing() = noteAfter("note-nothing", LookedUp.NothingToSuggest, scale = 1f)

    @Test
    fun noteUnanswered() =
        noteAfter("note-unanswered", LookedUp.Found(1, true, "Cover Art Archive"), dark = true)

    @Test fun noteNoNetwork() = noteAfter("note-no-network", LookedUp.CouldNotAsk("LRCLIB", true))

    @Test fun noteLeftAlone() = noteAfter("note-left-alone", LookedUp.LeftAlone)

    @Test
    fun noteRunning() {
        val never = CompletableDeferred<Unit>()
        settings = SettingsSnapshot(writeMode = WriteMode.AUTOMATIC)
        lookup = {
            never.await()
            LookedUp.NothingToSuggest
        }
        show()
        compose.onNodeWithTag(SONG_MORE).performClick()
        compose.onNodeWithTag(SONG_LOOK).performClick()
        compose.waitForIdle()
        upTo("note-running", SONG_LOOK_NOTE)
        never.complete(Unit)
        controller.lookJob?.let { runBlocking { it.join() } }
    }
}
