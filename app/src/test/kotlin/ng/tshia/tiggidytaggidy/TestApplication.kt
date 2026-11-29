package ng.tshia.tiggidytaggidy

import android.app.Application

/**
 * The application of every Robolectric test (robolectric.properties). It does not start the
 * background jobs the way [TiggidyApp] does, so a test sets up WorkManager itself when it needs it.
 */
class TestApplication : Application()
