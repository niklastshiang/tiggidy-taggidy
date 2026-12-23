package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import java.io.File
import ng.tshia.tiggidytaggidy.library.DeclinedNo
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans
import ng.tshia.tiggidytaggidy.shell.owner.WayBack
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Draws the card "Declined by you" (and the note under it) with the longest item names, at font
 * scale 1.0 and 2.0, light and dark, in native graphics, into `app/build/pictures/app-shell-107/`
 * for the eye. The asserts are only that something was drawn and that the card is whole.
 */
abstract class SongDeclinedPictures(private val lang: String) : SongSuggestionsBase() {
    private fun everythingDeclined() {
        row = row.copy(title = null, artist = null, year = null, genre = null, album = null)
        noes +=
            listOf(
                    SuggestionItem.NAME,
                    SuggestionItem.ALBUM,
                    SuggestionItem.YEAR,
                    SuggestionItem.GENRE,
                    SuggestionItem.LYRICS,
                )
                .map { DeclinedNo(row.uri, it, SuggestionPlans.said(row, it) ?: "") }
    }

    private fun draw(name: String) {
        val card = compose.onNodeWithTag(DECLINED_CARD)
        val bounds = card.getBoundsInRoot()
        val whole = compose.onRoot().captureToImage().asAndroidBitmap()
        val density = compose.activity.resources.displayMetrics.density
        val top = (bounds.top.value * density).toInt().coerceIn(0, whole.height - 1)
        val bottom = ((bounds.bottom.value + 12f) * density).toInt().coerceAtMost(whole.height)
        val image = Bitmap.createBitmap(whole, 0, top, whole.width, bottom - top)
        val dir = File("build/pictures/app-shell-107").apply { mkdirs() }
        File(dir, "$lang-$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(image.height > 100 && image.width > 200)
    }

    @Test
    fun aNoOnAYearTheFileHasAndTwoNoesOfOneItem() {
        // The phone's case: the year 2019 is there, "2009" was declined; and a second year no.
        noes += DeclinedNo(row.uri, SuggestionItem.YEAR, "2019", "2009")
        noes += DeclinedNo(row.uri, SuggestionItem.YEAR, "2019", "2010")
        noes +=
            DeclinedNo(
                row.uri,
                SuggestionItem.GENRE,
                SuggestionPlans.said(row, SuggestionItem.GENRE) ?: "",
                "[\"Dream Pop\",\"Shoegaze\"]",
            )
        show()
        draw("year-with-values-light")
    }

    @Test
    fun light() {
        everythingDeclined()
        show()
        draw("light")
    }

    @Test
    fun dark() {
        everythingDeclined()
        show(dark = true)
        draw("dark")
    }

    @Test
    fun scale2() {
        everythingDeclined()
        show(fontScale = 2f)
        draw("scale2")
    }

    @Test
    fun noteAfterTheTap() {
        everythingDeclined()
        wayBackEffect = { item -> noes.removeAll { it.item == item } }
        wayBackAnswer = WayBack.Done(SuggestionItem.NAME)
        show(fontScale = 2f)
        compose.onNodeWithTag(declinedBackTag(SuggestionItem.NAME)).performScrollTo().performClick()
        compose.waitForIdle()
        draw("note-done-scale2")
    }

    @Test
    fun noteWithTheCharger() {
        everythingDeclined()
        wayBackEffect = { item -> noes.removeAll { it.item == item } }
        wayBackAnswer = WayBack.Done(SuggestionItem.NAME, waitsForCharger = true)
        show(fontScale = 2f)
        compose.onNodeWithTag(declinedBackTag(SuggestionItem.NAME)).performScrollTo().performClick()
        compose.waitForIdle()
        draw("note-charger-scale2")
    }

    @Test
    fun noteWhereNothingWasChanged() {
        everythingDeclined()
        wayBackAnswer = WayBack.Busy
        show(dark = true)
        compose.onNodeWithTag(declinedBackTag(SuggestionItem.YEAR)).performScrollTo().performClick()
        compose.waitForIdle()
        draw("note-busy-dark")
    }
}
