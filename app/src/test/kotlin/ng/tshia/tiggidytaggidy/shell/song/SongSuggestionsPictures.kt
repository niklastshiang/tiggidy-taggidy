package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import java.io.File
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Draws the card "Suggestions" in native graphics, light and dark, with many items, one item and a
 * font scale of 2.0, with real small pictures as covers, into `app/build/pictures/app-shell-74/`
 * for the eye (the drawing is `docs/drawings/release7/song-manual.html`); and the upper part of the
 * song view (bar and card). The asserts are only that something was drawn.
 */
abstract class SongSuggestionsPictures(private val lang: String) : SongSuggestionsBase() {
    private fun picture(top: Int, bottom: Int, dot: Int): ImageBitmap {
        val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, 96f, top, bottom, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 96f, 96f, paint)
        paint.shader = null
        paint.color = dot
        canvas.drawCircle(48f, 48f, 24f, paint)
        return bitmap.asImageBitmap()
    }

    /** What the file has: cool blues. */
    private val own by lazy { picture(0xFF1B4F72.toInt(), 0xFF5DADE2.toInt(), 0xFFF4D03F.toInt()) }

    /** What is suggested: warm reds. */
    private val found by lazy {
        picture(0xFF922B21.toInt(), 0xFFF5B041.toInt(), 0xFFFDFEFE.toInt())
    }

    override val fileCover: ByteArray = byteArrayOf(10)

    override fun decodeCover(bytes: ByteArray): ImageBitmap? = if (bytes.size == 1) own else found

    private fun many() {
        waiting +=
            listOf(
                name("Nachtschicht", "Die Platzhalter"),
                genre("Synthpop", "Italo Disco", "Dark Wave"),
                cover(),
                lyrics(),
                year(),
                suggestion(
                    SuggestionItem.MOOD,
                    SuggestionKind.FILLS,
                    "[\"Melancholic\",\"Dreamy\"]",
                    "heard",
                ),
            )
    }

    private fun write(name: String, image: Bitmap) {
        val dir = File("build/pictures/app-shell-74").apply { mkdirs() }
        File(dir, "$lang-$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(image.width > 0 && image.height > 200)
    }

    private fun card(name: String, dark: Boolean = false, scale: Float = 1f) {
        show(dark, scale)
        write(name, compose.onNodeWithTag(SUGGESTIONS_CARD).captureToImage().asAndroidBitmap())
    }

    /** The song view from its top down to the end of the card. */
    private fun upper(name: String, dark: Boolean) {
        show(dark = dark)
        val bounds: Rect =
            compose.onNodeWithTag(SUGGESTIONS_CARD).getBoundsInRoot().let {
                Rect(it.left.value, it.top.value, it.right.value, it.bottom.value)
            }
        val whole = compose.onRoot().captureToImage().asAndroidBitmap()
        val density = compose.activity.resources.displayMetrics.density
        val height = ((bounds.bottom + 24f) * density).toInt().coerceAtMost(whole.height)
        write(name, Bitmap.createBitmap(whole, 0, 0, whole.width, height))
    }

    @Test
    fun manyLight() {
        many()
        card("many-light")
    }

    @Test
    fun manyDark() {
        many()
        card("many-dark", dark = true)
    }

    @Test
    fun manyScale2() {
        many()
        card("many-scale2", scale = 2f)
    }

    @Test
    fun oneLight() {
        waiting += genre("Synthpop")
        card("one-light")
    }

    @Test
    fun oneDark() {
        waiting += genre("Synthpop")
        card("one-dark", dark = true)
    }

    @Test
    fun oneScale2() {
        waiting += genre("Synthpop")
        card("one-scale2", scale = 2f)
    }

    @Test
    fun coverOnlyScale2() {
        waiting += cover()
        card("cover-scale2", scale = 2f)
    }

    @Test
    fun longNames() {
        waiting +=
            listOf(
                name(
                    "Eine überaus lange Titelzeile, die über mehrere Zeilen laufen muss (Remastered 2011)",
                    "Das Ensemble der unmöglich lange benannten Künstlerinnen und Künstler",
                ),
                genre("Neue Deutsche Welle", "Elektronische Tanzmusik", "Schlager-Pop"),
            )
        card("long-scale2", scale = 2f)
    }

    @Test
    fun upperLight() {
        many()
        upper("view-light", dark = false)
    }

    @Test
    fun upperDark() {
        many()
        upper("view-dark", dark = true)
    }
}
