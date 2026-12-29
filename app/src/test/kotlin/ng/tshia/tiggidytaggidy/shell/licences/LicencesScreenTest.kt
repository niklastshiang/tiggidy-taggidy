package ng.tshia.tiggidytaggidy.shell.licences

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The licences the APK ships, at the Pixel 6's width with real glyph widths. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h915dp-xhdpi")
class LicencesScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val source = licenceSource(RuntimeEnvironment.getApplication())
    private val opened = mutableListOf<String>()
    private var backs = 0

    private fun list() = compose.setContent {
        TiggidyTheme(darkTheme = false) { LicencesRoute(source, { backs++ }, { opened += it }) }
    }

    private fun licence(id: String) = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            LicenceRoute(source, id, { backs++ }, Dispatchers.Unconfined)
        }
    }

    private fun library(name: String) = source.licences.libraries.single { it.name == name }

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
    }

    @Test
    fun mornyeIsListedWithWhatWasTakenFromIt() {
        list()
        scrollTo("Mornye")
        compose
            .onNodeWithText("the spectral cutoff estimator, ported to Rust · LGPL-3.0")
            .assertHasClickAction()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun mornyeIsListedWithWhatWasTakenFromItInGermanInTheGermanInterface() {
        list()
        scrollTo("Mornye")
        compose
            .onNodeWithText(
                "der Schätzer für das Ende des Spektrums, nach Rust übertragen · LGPL-3.0",
            )
            .assertHasClickAction()
        compose.onAllNodesWithText("ported to Rust", substring = true).assertCountEquals(0)
    }

    @Test
    fun theAppAndTheModelsComeFirstAndOnlyTheAppOpens() {
        list()
        compose.onNodeWithText("Licences").assertExists()
        compose.onNodeWithText("GPL-3.0-or-later", substring = true).assertHasClickAction()
        compose.onNodeWithText("CC BY-NC 4.0, non-commercial").assertHasNoClickAction()
        compose
            .onNodeWithText("HTD_16k by KTibow: declared MIT, but published", substring = true)
            .assertHasNoClickAction()
        compose.onNodeWithText("Tiggidy Taggidy").performClick()
        assertEquals(listOf(APP_LICENCE), opened)
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }

    private fun assertWhole(text: String) {
        scrollTo(text)
        val node = compose.onNodeWithText(text, useUnmergedTree = true)
        val results = mutableListOf<TextLayoutResult>()
        val _ =
            node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(results)
        val layout = results.single()
        assertEquals(text.length, layout.layoutInput.text.length)
        assertTrue("\"$text\" is ellipsised", !layout.isLineEllipsized(layout.lineCount - 1))
        assertTrue(node.getBoundsInRoot().right <= 412.dp)
    }

    @Test
    fun theGenreMoodModelsAreNamedWithTheirAuthorsLicencesAndSources() {
        list()
        scrollTo("Genre and mood models")
        compose.onNodeWithText("Genre and mood models").assertExists()
        compose
            .onNodeWithText(
                "Not part of the app; downloaded when you agree, unchanged, from " +
                    "github.com/niklastshiang/models and checked against their SHA-256.",
            )
            .assertExists()
        for (name in listOf("EffNet", "MTG-Jamendo mood head", "MAEST")) {
            scrollTo(name)
            compose.onNodeWithText(name).assertHasNoClickAction()
        }
        assertWhole(
            "CC BY-NC-ND 4.0, non-commercial · Music Technology Group, Universitat Pompeu Fabra · " +
                "Alonso-Jiménez, Serra, Bogdanov: “Music Representation Learning Based on " +
                "Editorial Metadata from Discogs”, ISMIR 2022",
        )
        assertWhole(
            "CC BY-NC-ND 4.0, non-commercial · Music Technology Group, Universitat Pompeu Fabra · " +
                "the MTG-Jamendo mood and theme head on EffNet",
        )
        assertWhole(
            "CC BY-NC-SA 4.0, non-commercial · Music Technology Group, Universitat Pompeu Fabra · " +
                "quantised and converted to ONNX by Xenova, not by the authors · " +
                "Alonso-Jiménez, Serra, Bogdanov: “Efficient Supervised Training of Audio " +
                "Transformers for Music Representation Learning”, ISMIR 2023",
        )
    }

    @Test
    @Config(qualifiers = "de-w412dp-h915dp-xhdpi")
    fun theGenreMoodModelsAreNamedInGerman() {
        list()
        scrollTo("Modelle für Genre und Stimmung")
        compose.onNodeWithText("Modelle für Genre und Stimmung").assertExists()
        assertWhole(
            "CC BY-NC-ND 4.0, nicht kommerziell · Music Technology Group, Universitat Pompeu " +
                "Fabra · Alonso-Jiménez, Serra, Bogdanov: „Music Representation Learning Based " +
                "on Editorial Metadata from Discogs“, ISMIR 2022",
        )
        assertWhole(
            "CC BY-NC-ND 4.0, nicht kommerziell · Music Technology Group, Universitat Pompeu " +
                "Fabra · der MTG-Jamendo-Kopf für Stimmung und Thema auf EffNet",
        )
        assertWhole(
            "CC BY-NC-SA 4.0, nicht kommerziell · Music Technology Group, Universitat Pompeu " +
                "Fabra · quantisiert und nach ONNX umgewandelt von Xenova, nicht von den Autoren " +
                "· Alonso-Jiménez, Serra, Bogdanov: „Efficient Supervised Training of Audio " +
                "Transformers for Music Representation Learning“, ISMIR 2023",
        )
    }

    @Test
    fun everyLibraryHasARowThatOpensIt() {
        list()
        val libraries = source.licences.libraries
        for (library in listOf(libraries.first(), library("lofty"), libraries.last())) {
            scrollTo(library.name)
            compose
                .onNodeWithText(library.name)
                .assertHeightIsAtLeast(48.dp)
                .assert(hasText("${library.version} · ${library.licence}"))
                .performClick()
            assertEquals(library.id, opened.last())
        }
    }

    @Test
    fun aLibraryShowsItsTextAndOpensItsPage() {
        val lofty = library("lofty")
        licence(lofty.id)
        compose.onNodeWithText("lofty").assertExists()
        compose.onNodeWithText("${lofty.version} · MIT").assertExists()
        compose.onNodeWithText("Permission is hereby granted", substring = true).assertExists()
        compose.onNodeWithText("Project page").performClick()
        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(lofty.url, started.dataString)
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }

    @Test
    fun aPhoneWithoutABrowserStaysOnTheScreen() {
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)
        licence(library("lofty").id)
        compose.onNodeWithText("Project page").performClick()
        assertNull(shadowOf(compose.activity).nextStartedActivity)
        compose.onNodeWithText("lofty").assertExists()
    }

    @Test
    fun aLibraryWithoutATextSaysSo() {
        val bare = source.licences.libraries.single { it.texts.isEmpty() }
        licence(bare.id)
        compose.onNodeWithText("${bare.version} · MIT, as declared").assertExists()
        compose
            .onNodeWithText(
                "This library publishes no licence text. Its Cargo.toml declares the MIT licence.",
            )
            .assertExists()
    }

    @Test
    fun theNoticesOfOnnxRuntimeCanBeReadToTheirEnd() {
        val onnx = library("ONNX Runtime")
        licence(onnx.id)
        val paragraphs = source.paragraphs(onnx.texts)
        // Two items stand above the text: the title, and the version with the button.
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(paragraphs.size + 1)
        compose.onAllNodesWithText(paragraphs.last()).onLast().assertIsDisplayed()
    }

    @Test
    fun theAppsOwnLicenceHasNoPageButton() {
        licence(APP_LICENCE)
        compose.onNodeWithText("Tiggidy Taggidy").assertExists()
        compose.onNodeWithText("GNU GENERAL PUBLIC LICENSE", substring = true).assertExists()
        compose.onNodeWithText("Project page").assertDoesNotExist()
    }

    @Test
    fun anIdNoLibraryHasShowsTheAppsOwn() {
        licence("gone 1.0")
        compose.onNodeWithText("Tiggidy Taggidy").assertExists()
    }

    @Test
    fun theAppsNameIsAsLargeAsAShortLibrarysName() {
        licence(APP_LICENCE)
        assertEquals(36.sp, layoutOf("Tiggidy Taggidy").layoutInput.style.fontSize)
    }

    private fun layoutOf(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithText(text).fetchSemanticsNode()
        val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
        return results.single()
    }

    @Test
    fun noTitleIsCutOrBrokenInsideAPartOfAName() {
        val shown = mutableStateOf("")
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                LicenceScreen(shown.value, "", emptyList(), onBack = {}, onPage = null)
            }
        }
        for (name in source.licences.libraries.map { it.name }.distinct()) {
            compose.runOnIdle { shown.value = name }
            val title = name.replace(Regex("[-._]")) { "${it.value}\u200B" }
            val layout = layoutOf(title)
            for (line in 0 until layout.lineCount - 1) {
                val before = title[layout.getLineEnd(line) - 1]
                assertTrue("$name is broken after '$before'", before in "\u200B ")
            }
            assertTrue("$name is cut", !layout.isLineEllipsized(layout.lineCount - 1))
        }
    }
}
