package ng.tshia.tiggidytaggidy

import android.app.Application
import android.net.Uri

/**
 * An application whose system says that no URI is granted for writing, for the tests of the real
 * wiring of the count of songs that wait for the app (Robolectric says yes to every URI, and the
 * count now asks the grant for the songs of the queue state too).
 */
class NoGrantApplication : Application() {
    override fun checkUriPermission(uri: Uri, pid: Int, uid: Int, modeFlags: Int): Int =
        android.content.pm.PackageManager.PERMISSION_DENIED
}
