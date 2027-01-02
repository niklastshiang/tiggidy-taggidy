package ng.tshia.tiggidytaggidy.shell.news

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The window in German on a small screen (320 dp wide, 568 dp high) at font scale 2.0, with a tab
 * for each of two releases: whatever the font size, no word is cut at the side, the last point of
 * the newest entry can be scrolled to and lays out whole, and the tick and the button stay on the
 * screen (they sit under the scroll). Native graphics, because the default mode measures text
 * without real glyph widths (lesson, 2026-12-03).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w320dp-h568dp-xhdpi")
class NewsLayoutTest {
    @get:Rule val compose = createComposeRule()

    private val seven = NEWS_ENTRIES.first()
    private val lastText =
        "GrapheneOS lässt die App neuerdings nur schreiben, wenn sie offen war. Nach neuen Downloads meldet sie sich."

    private val scrollsDown =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    private fun show(
        fontScale: Float,
        entries: List<NewsEntry> = listOf(seven.copy(release = ReleaseNumber(8, 0)), seven),
    ) {
        RuntimeEnvironment.setFontScale(fontScale)
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    NewsPanel(NewsWindow(entries, tick = true))
                }
            }
        }
        compose.waitForIdle()
    }

    private fun assertWholeAt(
        fontScale: Float,
        entries: List<NewsEntry> = listOf(seven.copy(release = ReleaseNumber(8, 0)), seven),
        lastText: String = this.lastText,
    ) {
        show(fontScale, entries)
        val screen = RuntimeEnvironment.getApplication().resources.displayMetrics
        val button = compose.onNodeWithText("Schließen").fetchSemanticsNode().boundsInWindow
        val tick =
            compose
                .onNodeWithText("Nach dem nächsten Update wieder Bescheid sagen")
                .fetchSemanticsNode()
                .boundsInWindow
        assertTrue(
            "button on screen: $button",
            button.bottom <= screen.heightPixels && button.top >= 0f,
        )
        assertTrue("tick above the button: $tick, $button", tick.bottom <= button.top)
        // The tabs scroll too, sideways.
        compose.onNode(hasScrollAction() and scrollsDown).performSemanticsAction(
            SemanticsActions.ScrollBy,
        ) {
            assertTrue(it(0f, 1_000_000f))
        }
        compose.waitForIdle()
        val line = compose.onAllNodesWithText(lastText).onLast()
        val results = mutableListOf<TextLayoutResult>()
        val read = line.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action
        assertTrue(read?.invoke(results) == true)
        assertFalse("the last line is cut off", results.single().didOverflowHeight)
        val bounds = line.fetchSemanticsNode().boundsInWindow
        assertTrue("the last line ends above the tick: $bounds, $tick", bounds.bottom <= tick.top)
        assertTrue(
            "inside the width: $bounds",
            bounds.left >= 0f && bounds.right <= screen.widthPixels,
        )
        // No word is broken in two at the side: every line but the last of every text ends at a
        // space.
        val every = compose.onAllNodesWithText("", substring = true, useUnmergedTree = true)
        for (node in every.fetchSemanticsNodes()) {
            val layouts = mutableListOf<TextLayoutResult>()
            val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action
            // Only what is laid out and placed: a line scrolled away has no place yet.
            if (!node.boundsInRoot.isEmpty && action?.invoke(layouts) == true) {
                val layout = layouts.single()
                val text = layout.layoutInput.text.text
                // A break inside a word (the line does not end at a space or a hyphen) is what a
                // word too long for the line looks like: the layout cuts it in two.
                for (row in 0 until layout.lineCount - 1) {
                    val last = text[layout.getLineEnd(row) - 1]
                    assertTrue(
                        "a word is broken in two at the side of \"$text\"",
                        last.isWhitespace() || last == '-',
                    )
                }
            }
        }
        assertEquals(1, compose.onAllNodesWithText("Schließen").fetchSemanticsNodes().size)
    }

    @Test fun wholeAtTheNormalFontSize() = assertWholeAt(1.0f)

    @Test fun wholeAtFontScale2() = assertWholeAt(2.0f)

    private val eight = NEWS_ENTRIES.single { it.release == ReleaseNumber(8, 0) }

    // Release 8's entry has five points: the last one is the one at the end of the scroll.
    private val eightLast =
        "Die Einstellungen sagen jetzt, was „Einfach machen“ wirklich ändert, bevor du es einschaltest."

    @Test fun release8WholeAtTheNormalFontSize() = assertWholeAt(1.0f, listOf(eight), eightLast)

    @Test fun release8WholeAtFontScale2() = assertWholeAt(2.0f, listOf(eight), eightLast)

    @Test
    fun release8WithATabForRelease7WholeAtFontScale2() =
        assertWholeAt(2.0f, listOf(eight, seven), eightLast)

    private val nine = NEWS_ENTRIES.single { it.release == ReleaseNumber(9, 0) }

    private val nineLast =
        "Ordner und Songs, die du auslässt, fasst die App nicht mehr an. Du findest es in den Einstellungen und im Menü eines Songs."

    @Test fun release9WholeAtTheNormalFontSize() = assertWholeAt(1.0f, listOf(nine), nineLast)

    @Test fun release9WholeAtFontScale2() = assertWholeAt(2.0f, listOf(nine), nineLast)

    private val ten = NEWS_ENTRIES.single { it.release == ReleaseNumber(10, 0) }

    private val tenLast =
        "Eine Zahl bei „Songs“ sagt, wie viele neue Songs du noch nicht gesehen hast. Hast du nachgesehen, ist sie weg."

    @Test fun release10WholeAtTheNormalFontSize() = assertWholeAt(1.0f, listOf(ten), tenLast)

    @Test fun release10WholeAtFontScale2() = assertWholeAt(2.0f, listOf(ten), tenLast)

    private val eleven = NEWS_ENTRIES.single { it.release == ReleaseNumber(11, 0) }

    private val elevenLast =
        "Eine KI hat die Texte geschrieben und übersetzt. Sag, was nicht stimmt: in den Einstellungen unter „Über die App“ mit „Fehler in den Texten melden“."

    @Test fun release11WholeAtTheNormalFontSize() = assertWholeAt(1.0f, listOf(eleven), elevenLast)

    @Test fun release11WholeAtFontScale2() = assertWholeAt(2.0f, listOf(eleven), elevenLast)

    private val twelve = NEWS_ENTRIES.single { it.release == ReleaseNumber(12, 0) }

    private val twelveLast =
        "Tippe in den Einstellungen auf die Lupe und schreib, was du suchst. Du kannst es gleich dort umstellen."

    @Test fun release12WholeAtTheNormalFontSize() = assertWholeAt(1.0f, listOf(twelve), twelveLast)

    @Test fun release12WholeAtFontScale2() = assertWholeAt(2.0f, listOf(twelve), twelveLast)

    private val twelveOne = NEWS_ENTRIES.single { it.release == ReleaseNumber(12, 1) }

    private val twelveOneLast =
        "Die Schrift gibt es jetzt in drei Stärken: Fein, Mittel oder Kräftig. Du wählst sie in den Einstellungen unter „Aussehen“."

    @Test
    fun release12Point1WholeAtTheNormalFontSize() =
        assertWholeAt(1.0f, listOf(twelveOne), twelveOneLast)

    @Test
    fun release12Point1WholeAtFontScale2() = assertWholeAt(2.0f, listOf(twelveOne), twelveOneLast)

    private val thirteen = NEWS_ENTRIES.single { it.release == ReleaseNumber(13, 0) }

    private val thirteenLast =
        "Music und Download haben je einen Schalter, mit allem, was darin liegt. Ausnahmen legst du darunter fest."

    @Test
    fun release13WholeAtTheNormalFontSize() = assertWholeAt(1.0f, listOf(thirteen), thirteenLast)

    @Test fun release13WholeAtFontScale2() = assertWholeAt(2.0f, listOf(thirteen), thirteenLast)

    private val fourteen = NEWS_ENTRIES.single { it.release == ReleaseNumber(14, 0) }

    private val fourteenLast =
        "Wartezeiten stehen jetzt in Stunden oder Tagen da, nicht in tausend Minuten. " +
            "Und bei einer kurzen Pause sagt die App, wann es weitergeht."

    @Test
    fun release14WholeAtTheNormalFontSize() = assertWholeAt(1.0f, listOf(fourteen), fourteenLast)

    @Test fun release14WholeAtFontScale2() = assertWholeAt(2.0f, listOf(fourteen), fourteenLast)

    private val fifteen by lazy { NEWS_ENTRIES.single { it.release == ReleaseNumber(15, 0) } }

    private val fifteenLast =
        "Muss die App kurz überlegen, dreht sich jetzt eine Schallplatte. Ziehst du die Songs nach unten, drehst du sie selbst."

    @Test
    fun release15WholeAtTheNormalFontSize() = assertWholeAt(1.0f, listOf(fifteen), fifteenLast)

    @Test fun release15WholeAtFontScale2() = assertWholeAt(2.0f, listOf(fifteen), fifteenLast)

    private val sixteen by lazy { NEWS_ENTRIES.single { it.release == ReleaseNumber(16, 0) } }

    private val sixteenLast =
        "Was sich nicht zurückholen lässt, ist jetzt rot. Und was die App dir vorschlägt, sticht heraus."

    @Test
    fun release16WholeAtTheNormalFontSize() = assertWholeAt(1.0f, listOf(sixteen), sixteenLast)

    @Test fun release16WholeAtFontScale2() = assertWholeAt(2.0f, listOf(sixteen), sixteenLast)

    private val sixteenOne by lazy { NEWS_ENTRIES.single { it.release == ReleaseNumber(16, 1) } }

    private val sixteenOneLast =
        "Deinen Zwischenstand gibt es jetzt ab dem 14. Juni, eine Woche vor dem großen Tag. Bis dahin zählt die App still mit."

    @Test
    fun release16Point1WholeAtTheNormalFontSize() =
        assertWholeAt(1.0f, listOf(sixteenOne), sixteenOneLast)

    @Test
    fun release16Point1WholeAtFontScale2() = assertWholeAt(2.0f, listOf(sixteenOne), sixteenOneLast)
}
