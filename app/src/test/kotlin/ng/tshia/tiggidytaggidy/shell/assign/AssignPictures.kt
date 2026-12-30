package ng.tshia.tiggidytaggidy.shell.assign

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import java.io.File
import ng.tshia.tiggidytaggidy.core.AssignNames
import ng.tshia.tiggidytaggidy.library.FolderChoices
import ng.tshia.tiggidytaggidy.library.LeftOutSong
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.assertNothingCut
import ng.tshia.tiggidytaggidy.shell.leaveout.FolderPicker
import ng.tshia.tiggidytaggidy.shell.leaveout.LeaveOutActions
import ng.tshia.tiggidytaggidy.shell.leaveout.LeaveOutPage
import ng.tshia.tiggidytaggidy.shell.leaveout.leaveOutState
import ng.tshia.tiggidytaggidy.shell.parts.TiggidySheetSurface
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Draws the pages "Assign song" and "Folders" in native graphics, light and dark, at font scale 1.0
 * and 2.0, into `app/build/pictures/app-shell-156/` for the eye (drawing:
 * `docs/drawings/release9/assign-and-leave-out.html`). Asserted: no text is cut.
 */
abstract class AssignPictures(private val lang: String) {
    @get:Rule val compose = createComposeRule()

    private class Look(val dark: Boolean, val scale: Float, val page: @Composable () -> Unit)

    private var look by mutableStateOf<Look?>(null)

    private fun drawAll(name: String, page: @Composable () -> Unit) {
        compose.setContent {
            val now = look ?: return@setContent
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, now.scale)) {
                TiggidyTheme(darkTheme = now.dark) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        key(now) { now.page() }
                    }
                }
            }
        }
        for ((kind, dark, scale) in
            listOf(
                Triple("light", false, 1f),
                Triple("dark", true, 1f),
                Triple("scale2", false, 2f),
            )) {
            look = Look(dark, scale, page)
            compose.waitForIdle()
            compose.assertNothingCut()
            val image = compose.onRoot().captureToImage().asAndroidBitmap()
            val dir = File("build/pictures/app-shell-156").apply { mkdirs() }
            File(dir, "$lang-$name-$kind.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    private val actions = AssignActions({ _, _ -> }, { _, _ -> }, {}, {}, { _, _ -> }, {}, {})

    private fun state() =
        AssignState(
            unnamed(),
            AssignNames("Papierboote", "Lina Falter"),
            AssignSearch.Answer(
                listOf(
                    match(),
                    match("Papierboote (Live)", album = "Live im Hafen", lengthMs = 255_000uL),
                    match(artist = "Die Halbinsel", album = "Coverband", lengthMs = 218_000uL),
                ),
            ),
            covers = mapOf("g1" to AssignCover(byteArrayOf(1), picture())),
        )

    @Test fun theMatchesHaveNoCutText() = drawAll("matches") { AssignPage(state(), actions) }

    @Test
    fun aPickedMatchHasNoCutText() =
        drawAll("picked") { AssignPage(state().copy(picked = match()), actions) }

    @Test
    fun whatIsLeftOutHasNoCutText() =
        drawAll("leave-out") {
            LeaveOutPage(folders().copy(unreadable = true, failed = true), {}, LeaveOutActions())
        }

    @Test
    fun theSheetOfFoldersHasNoCutText() =
        drawAll("folders-sheet") {
            TiggidySheetSurface { FolderPicker(folders().toLeaveOut, takeIn = false) {} }
        }

    private fun folders() =
        leaveOutState(
                mapOf(
                    "Music/" to 1_204,
                    "Music/Audiobooks/Series/" to 212,
                    "Music/Playlist for a long summer/" to 40,
                    "Music/Playlist for a long summer/At the lake/" to 4,
                    "Download/Albums/" to 18,
                    "Download/Voice memos/" to 9,
                ),
                FolderChoices(
                    out = setOf("Music/Audiobooks/", "Download/"),
                    taken = setOf("Download/Albums/"),
                ),
            )
            .copy(
                songs =
                    listOf(LeftOutSong(TestRows.uri(1), "Rain on the roof", "Field recordings")),
            )
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class AssignPicturesEnglish : AssignPictures("en")

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
class AssignPicturesGerman : AssignPictures("de")
