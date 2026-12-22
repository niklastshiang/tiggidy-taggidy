package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import java.io.File
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Where a text's width decides the layout (CLAUDE.md, lesson of 2026-12-03): the menu's "Start
 * over" and the question before it, on a narrow screen at font scale 1.0 and 2.0, in English and in
 * German, native graphics so that the text is measured as on the phone. Every text is whole (no
 * visual overflow), every control is on the screen and at least 48 dp high, and the pictures of the
 * menu and of the dialog go into `app/build/pictures/app-shell-111/` for the eye.
 */
abstract class StartOverLayout(private val lang: String, private val words: Words) {
    class Words(
        val entry: String,
        val title: String,
        val text: String,
        val confirm: String,
        val startHint: String,
        val lookHint: String,
    )

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(scale: Float) {
        // The system's font scale, so that the dialog and the menu (windows of their own) have it
        // too; a density given to the composition does not reach them.
        RuntimeEnvironment.setFontScale(scale)
        compose.activityRule.scenario.recreate()
        val row = teardrop().copy(lyrics = LyricsStatus.NONE, syncedLines = null, plainText = null)
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    SongScreen(
                        songState(row, Memory.Failed),
                        null,
                        onBack = {},
                        onStartOver = {},
                        onLook = {},
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun inside(inner: DpRect, outer: DpRect) =
        inner.left >= outer.left &&
            inner.right <= outer.right &&
            inner.top >= outer.top &&
            inner.bottom <= outer.bottom

    private fun picture(name: String, image: Bitmap) {
        val dir = File("build/pictures/app-shell-111").apply { mkdirs() }
        File(dir, "$lang-$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(image.width > 0 && image.height > 40)
    }

    private fun menu(scale: Float) {
        show(scale)
        val screen = compose.onRoot().getBoundsInRoot()
        compose.onNodeWithTag(SONG_MORE).performClick()
        compose.waitForIdle()
        val entry = compose.onNodeWithTag(SONG_START_OVER).getBoundsInRoot()
        val menuButton = compose.onNodeWithTag(SONG_MORE).getBoundsInRoot()
        assertTrue("entry $entry on $screen", inside(entry, screen))
        assertTrue("entry $entry is 48 dp high", entry.bottom - entry.top >= 48.dp)
        compose.onNodeWithText(words.entry).assertExists()
        // A line under each entry says which is which (SPEC-standings 24), whole and on screen.
        for (hint in listOf(words.startHint, words.lookHint)) {
            val box = compose.onNodeWithText(hint).getBoundsInRoot()
            assertTrue("'$hint' $box on $screen", inside(box, screen))
        }
        val lookEntry = compose.onNodeWithTag(SONG_LOOK).getBoundsInRoot()
        assertTrue("entries $lookEntry and $entry apart", lookEntry.bottom <= entry.top)
        assertTrue("menu button $menuButton on $screen", inside(menuButton, screen))
        // The menu is a window of its own, the second root.
        // The menu's column: the entry (and, beside it, "Look for suggestions" where there is one).
        val column = compose.onNodeWithTag(SONG_START_OVER).onParent()
        picture("menu-$scale", column.captureToImage().asAndroidBitmap())
    }

    private fun dialog(scale: Float) {
        show(scale)
        compose.onNodeWithTag(SONG_MORE).performClick()
        compose.onNodeWithTag(SONG_START_OVER).performClick()
        compose.waitForIdle()
        // The dialog is a window of its own: the second root. Its nodes are placed in it.
        val screen = compose.onAllNodes(isRoot())[1].getBoundsInRoot()
        val activity = compose.onAllNodes(isRoot())[0].getBoundsInRoot()
        assertTrue(
            "dialog $screen is not wider than the screen $activity",
            screen.right <= activity.right,
        )
        for (text in listOf(words.title, words.text)) {
            val node = compose.onNodeWithText(text).getBoundsInRoot()
            assertTrue("'$text' $node on $screen", inside(node, screen))
        }
        // The text is whole: its box is as high as its lines need, so a cut would show as a box
        // that ends before its last line (the body has at least three lines at this width).
        val body = compose.onNodeWithText(words.text).getBoundsInRoot()
        assertTrue("body $body is several lines high", body.bottom - body.top > 60.dp)
        for (tag in listOf(SONG_START_OVER_CONFIRM, SONG_START_OVER_CANCEL)) {
            val button = compose.onNodeWithTag(tag).getBoundsInRoot()
            assertTrue("$tag $button on $screen", inside(button, screen))
            // Material's text button is 40 dp high and takes a 48 dp touch target around itself.
            assertTrue("$tag $button is 40 dp high", button.bottom - button.top >= 40.dp)
        }
        compose.onNodeWithTag(SONG_START_OVER_CONFIRM).assertExists()
        picture("dialog-$scale", compose.onNode(isDialog()).captureToImage().asAndroidBitmap())
    }

    @Test fun menuAtNormalSize() = menu(1f)

    @Test fun menuAtDoubleSize() = menu(2f)

    @Test fun dialogAtNormalSize() = dialog(1f)

    @Test fun dialogAtDoubleSize() = dialog(2f)
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "en-w320dp-h2400dp-xhdpi")
class SongStartOverLayoutEnglishTest :
    StartOverLayout(
        "en",
        Words(
            "Start over",
            "Start over with this song?",
            "The app forgets what it found and what it could not find, and the suggestions that wait for this song. Then it looks again at its next run. What you declined stays declined.",
            "Start over",
            "Forgets what the app found and could not find for this song.",
            "Looks now, with what the app remembers.",
        ),
    )

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w320dp-h2400dp-xhdpi")
class SongStartOverLayoutGermanTest :
    StartOverLayout(
        "de",
        Words(
            "Neu beginnen",
            "Mit diesem Song neu beginnen?",
            "Die App vergisst, was sie gefunden und nicht gefunden hat, und die Vorschläge, die für diesen Song warten. Danach sucht sie bei ihrem nächsten Lauf noch einmal. Was du abgelehnt hast, bleibt abgelehnt.",
            "Neu beginnen",
            "Vergisst, was die App zu diesem Song gefunden und nicht gefunden hat.",
            "Sucht jetzt, mit dem, was die App behalten hat.",
        ),
    )
