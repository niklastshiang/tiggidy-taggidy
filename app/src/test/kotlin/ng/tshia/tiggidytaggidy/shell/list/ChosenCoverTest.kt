package ng.tshia.tiggidytaggidy.shell.list

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import kotlinx.coroutines.CompletableDeferred
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.owner.OwnersWrites
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * The list shows the cover the owner chose from the moment they leave the song (SPEC-cover 13), not
 * only once the file is written and read again.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChosenCoverTest {
    @get:Rule val compose = createComposeRule()

    private val uri = TestRows.uri(1)
    private val chosen = picture(android.graphics.Color.RED)
    private val colours = listOf(Color.Red, Color.Blue, Color.Green)

    /** The new small cover of the file, held back as a slow read does. */
    private val written = CompletableDeferred<ImageBitmap>()
    private val loader = ThumbnailLoader { name ->
        if (name == "old.webp") picture(android.graphics.Color.BLUE) else written.await()
    }
    private var thumbnail by mutableStateOf<String?>("old.webp")

    private fun picture(colour: Int) =
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
            .apply { eraseColor(colour) }
            .asImageBitmap()

    /** The process's object is the same for every test. */
    @After fun forget() = OwnersWrites.letCoverGo(uri, chosen)

    private fun show() = compose.setContent {
        TiggidyTheme(darkTheme = false) {
            SongCardView(row(1, "Papercut", thumbnail = thumbnail), loader, {}, {})
        }
    }

    /** Which of the pictures the card draws; null for none. */
    private fun drawn(): Color? {
        compose.waitForIdle()
        val pixels = compose.onRoot().captureToImage().toPixelMap()
        val seen = buildSet {
            for (x in 0 until pixels.width step 4) {
                for (y in 0 until pixels.height step 4) add(pixels[x, y])
            }
        }
        return colours.singleOrNull { it in seen }
    }

    @Test
    fun theChosenCoverIsThereAtOnceAndGivesWayToTheFilesWithoutTheOldOneInBetween() {
        show()
        assertEquals(Color.Blue, drawn())
        OwnersWrites.coverChosen(uri, chosen)
        assertEquals(Color.Red, drawn())
        // Written and in the index, but the list has not been built again yet.
        OwnersWrites.coverWritten(uri, chosen, instead = "old.webp")
        assertEquals(Color.Red, drawn())
        // The list is built, the new small cover is being read.
        thumbnail = "new.webp"
        assertEquals(Color.Red, drawn())
        written.complete(picture(android.graphics.Color.GREEN))
        assertEquals(Color.Green, drawn())
    }

    @Test
    fun aSongWithoutACoverShowsTheChosenOneToo() {
        thumbnail = null
        show()
        assertEquals(null, drawn())
        OwnersWrites.coverChosen(uri, chosen)
        assertEquals(Color.Red, drawn())
    }

    @Test
    fun aChosenCoverThatWasTakenBackDoesNotComeAgain() {
        thumbnail = null
        show()
        for (seen in listOf(true, false)) {
            OwnersWrites.coverChosen(uri, chosen)
            OwnersWrites.coverWritten(uri, chosen, instead = null)
            assertEquals(Color.Red, drawn())
            if (seen) {
                thumbnail = "new.webp"
                written.complete(picture(android.graphics.Color.GREEN))
                assertEquals(Color.Green, drawn())
                // The cover goes, by whatever way: the song has none, as before the choice.
                thumbnail = null
            } else {
                // Taken back before the list had the new one.
                OwnersWrites.takenBack(uri)
            }
            assertEquals("seen: $seen", null, drawn())
        }
    }

    @Test
    fun theOldCoverIsBackWhenTheChosenOneCouldNotBeWritten() {
        show()
        OwnersWrites.coverChosen(uri, chosen)
        assertEquals(Color.Red, drawn())
        OwnersWrites.letCoverGo(uri, chosen)
        assertEquals(Color.Blue, drawn())
    }

    @Test
    fun theEndOfAnEarlierWriteSaysNothingOfACoverChosenSince() {
        show()
        val earlier = picture(android.graphics.Color.GREEN)
        OwnersWrites.coverChosen(uri, earlier)
        OwnersWrites.coverChosen(uri, chosen)
        OwnersWrites.letCoverGo(uri, earlier)
        assertEquals(Color.Red, drawn())
        OwnersWrites.coverWritten(uri, earlier, instead = "old.webp")
        thumbnail = "new.webp"
        written.complete(earlier)
        assertEquals(Color.Red, drawn())
    }
}
