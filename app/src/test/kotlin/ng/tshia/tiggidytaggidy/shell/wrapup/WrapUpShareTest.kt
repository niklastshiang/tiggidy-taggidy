package ng.tshia.tiggidytaggidy.shell.wrapup

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.core.graphics.createBitmap
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/** The picture goes to Android's share sheet and nowhere else (SPEC-wrap-up 16). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WrapUpShareTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val folder = File(activity.cacheDir, "wrap-up")

    private fun picture(): Bitmap = createBitmap(108, 192).apply { eraseColor(Color.MAGENTA) }

    @Test
    fun theFileIsAJpegInTheCacheAndTheOldOnesAreGone() {
        val old = writePicture(activity, picture(), "old.jpg")
        assertTrue(old.setLastModified(System.currentTimeMillis() - 61 * 60_000))
        val name = pictureName(2027, WrapPage.NEW_SONGS, PictureShape.STORY)
        assertEquals("wrap-up-2027-new_songs-story.jpg", name)
        val file = writePicture(activity, picture(), name)
        assertEquals(listOf(name), folder.list()!!.toList())
        val size = BitmapFactory.Options()
        size.inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.path, size)
        assertEquals("image/jpeg", size.outMimeType)
        assertEquals(108 to 192, size.outWidth to size.outHeight)
    }

    @Test
    fun aPictureThatWasJustSharedStaysForTheAppThatStillReadsIt() {
        val first = writePicture(activity, picture(), "first.jpg")
        writePicture(activity, picture(), "second.jpg")
        assertTrue(first.isFile)
    }

    @Test
    fun theShareSheetGetsThePictureToReadOnly() {
        val file = writePicture(activity, picture(), "wrap-up.jpg")
        assertTrue(sharePicture(activity, file))
        val sheet = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, sheet.action)
        val send = IntentCompat.getParcelableExtra(sheet, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("image/jpeg", send.type)
        val uri = IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals("content", uri.scheme)
        assertEquals("${activity.packageName}.pictures", uri.authority)
        assertEquals(uri, send.clipData!!.getItemAt(0).uri)
        val flags = send.flags
        assertTrue(flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(0, flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }

    @Test
    fun aFolderThatCannotBeMadeIsSaid() {
        folder.deleteRecursively()
        assertTrue(folder.createNewFile())
        assertThrows(IOException::class.java) { writePicture(activity, picture(), "x.jpg") }
        assertTrue(folder.delete())
    }
}
