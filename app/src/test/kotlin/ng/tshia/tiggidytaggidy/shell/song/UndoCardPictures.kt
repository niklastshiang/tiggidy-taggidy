package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import java.io.File
import ng.tshia.tiggidytaggidy.library.ChangeItem
import ng.tshia.tiggidytaggidy.library.ChangeValue
import ng.tshia.tiggidytaggidy.library.ChangedItem
import ng.tshia.tiggidytaggidy.library.EarlierSteps
import ng.tshia.tiggidytaggidy.library.FileVsStep
import ng.tshia.tiggidytaggidy.shell.parts.UndoCardState
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Draws the undo card in native graphics (SPEC-changes-shown 3, 4; CLAUDE.md, lesson 2026-12-03):
 * long title, artist and genre values, the two cover thumbnails, light and dark, font scale 1.0 and
 * 2.0. The pictures go to `app/build/pictures/app-shell-141/` for the eye; the asserts are that
 * something was drawn and that no text ends beyond the right edge of the screen.
 */
abstract class UndoCardPictures(private val lang: String) {
    @get:Rule val compose = createComposeRule()

    private val long =
        textItem(
            ChangeItem.TITLE,
            "Eine überaus lange Titelzeile, die über mehrere Zeilen laufen muss (Remastered 2011)",
            "Another very long title that has to run over several lines (Deluxe Edition 2024)",
        )
    private val artist =
        textItem(
            ChangeItem.ARTIST,
            "Das Ensemble der unmöglich lange benannten Künstlerinnen und Künstler",
            "The Ensemble of Impossibly Long Named Artists and Their Friends",
        )
    private val cover =
        coverItem(
            ChangeValue.Picture(500, 500, "image/jpeg", realThumb(500, 0xFF1B4F72.toInt())),
            ChangeValue.Picture(1200, 1200, "image/jpeg", realThumb(1200, 0xFF922B21.toInt())),
        )
    private val rest =
        arrayOf(
            textItem(ChangeItem.ALBUM, null, "Mezzanine"),
            ChangedItem(ChangeItem.YEAR, ChangeValue.Number(1998), ChangeValue.Number(1999)),
            ChangedItem(ChangeItem.LYRICS, null, syncedLyrics(23)),
            textItem(
                ChangeItem.GENRE,
                "Pop",
                "Synth-pop; Italo Disco; Dark Wave; Neue Deutsche Welle; Schlager",
            ),
            textItem(ChangeItem.MOOD, null, "Melancholic; Dreamy"),
            ChangedItem(ChangeItem.BPM, null, ChangeValue.Number(104)),
            ChangedItem(ChangeItem.EXPLICIT, null, ChangeValue.Mark(true)),
        )

    private fun many() =
        undoCardOf(
            long,
            artist,
            cover,
            *rest,
            earlier = EarlierSteps(3, OLDEST_AT),
            file = FileVsStep.MAYBE_CHANGED,
        )

    private fun draw(name: String, card: UndoCardState, dark: Boolean, scale: Float) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                TiggidyTheme(darkTheme = dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box { UndoCard(card.writtenAt, card, null, null) {} }
                    }
                }
            }
        }
        compose.waitForIdle()
        val image = compose.onNodeWithTag(UNDO_CARD).captureToImage().asAndroidBitmap()
        val dir = File("build/pictures/app-shell-141").apply { mkdirs() }
        File(dir, "$lang-$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(image.width > 0 && image.height > 200)
        assertNoTextBeyondTheEdge()
    }

    private fun assertNoTextBeyondTheEdge() {
        val root = compose.onRoot().fetchSemanticsNode()
        val edge = root.boundsInRoot.right
        val texts = mutableListOf<androidx.compose.ui.semantics.SemanticsNode>()
        fun walk(node: androidx.compose.ui.semantics.SemanticsNode) {
            if (SemanticsProperties.Text in node.config) texts += node
            node.children.forEach(::walk)
        }
        walk(root)
        assertTrue(texts.size > 2)
        for (node in texts) {
            assertTrue(
                "$lang: ${node.config[SemanticsProperties.Text]} ends at ${node.boundsInRoot.right}",
                node.boundsInRoot.right <= edge + 0.5f,
            )
        }
    }

    @Test fun manyLight() = draw("many-light", many(), dark = false, scale = 1f)

    @Test fun manyDark() = draw("many-dark", many(), dark = true, scale = 1f)

    @Test fun manyScale2Light() = draw("many-scale2-light", many(), dark = false, scale = 2f)

    @Test fun manyScale2Dark() = draw("many-scale2-dark", many(), dark = true, scale = 2f)

    @Test fun coverOnlyScale2() = draw("cover-scale2", undoCardOf(cover), dark = false, scale = 2f)

    @Test
    fun coverOnlyScale1AndAHalf() =
        draw("cover-scale1.5", undoCardOf(cover), dark = false, scale = 1.5f)

    @Test
    fun noDetailsLight() = draw("no-details", undoCardOf(json = null), dark = false, scale = 1f)

    @Test
    fun noDetailsScale2() =
        draw("no-details-scale2", undoCardOf(json = null), dark = true, scale = 2f)
}
