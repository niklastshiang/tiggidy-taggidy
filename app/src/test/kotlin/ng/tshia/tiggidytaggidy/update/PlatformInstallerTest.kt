package ng.tshia.tiggidytaggidy.update

import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageInstaller
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Handing the APK to Android (SPEC-auto-update, "What is checked"). */
@RunWith(RobolectricTestRunner::class)
class PlatformInstallerTest {
    private val app = RuntimeEnvironment.getApplication()
    private val packages = app.packageManager.packageInstaller
    private val file = File(app.cacheDir, "b.apk").apply { writeBytes(APK) }
    private val installer =
        PlatformInstaller(app) {
            PendingIntent.getBroadcast(
                    app,
                    0,
                    Intent("answer ${it.number}"),
                    PendingIntent.FLAG_IMMUTABLE,
                )
                .intentSender
        }

    @Test
    fun theBytesAreCopiedAndTheirHashHasToFit() {
        val copy = ByteArrayOutputStream()
        copyChecked(ByteArrayInputStream(APK), copy, shaOf(APK))
        assertArrayEquals(APK, copy.toByteArray())
        assertThrows(IOException::class.java) {
            copyChecked(ByteArrayInputStream(APK + 1), ByteArrayOutputStream(), shaOf(APK))
        }
    }

    @Test
    fun oneSessionForThisAppIsMadeAndItsAnswerIsAskedForOnlyWithTheCommit() {
        val prepared = installer.prepare(file, releaseOf("14.1"))
        assertEquals(app.packageName, packages.mySessions.single().appPackageName)
        assertEquals(0, shadowOf(app).broadcastIntents.size)
        prepared.commit()
        shadowOf(app.mainLooper).idle()
        assertEquals("answer 14.1", shadowOf(app).broadcastIntents.single().action)
    }

    @Test
    fun aFileWithAnotherHashLeavesNoSession() {
        file.writeBytes(APK + 1)
        assertThrows(IOException::class.java) { installer.prepare(file, releaseOf("14.1")) }
        assertEquals(emptyList<PackageInstaller.SessionInfo>(), packages.mySessions)
    }

    @Test
    fun anAbandonedFileLeavesNoSession() {
        installer.prepare(file, releaseOf("14.1")).abandon()
        assertEquals(emptyList<PackageInstaller.SessionInfo>(), packages.mySessions)
    }

    @Test
    fun aSessionThatAnEarlierTryLeftBehindGoesFirst() {
        installer.prepare(file, releaseOf("14.1"))
        installer.prepare(file, releaseOf("14.1"))
        assertEquals(1, packages.mySessions.size)
    }
}
