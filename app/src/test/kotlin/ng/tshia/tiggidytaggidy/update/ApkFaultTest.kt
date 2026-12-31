package ng.tshia.tiggidytaggidy.update

import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** The last look at an APK before Android gets it (SPEC-auto-update, "What is checked"). */
@RunWith(RobolectricTestRunner::class)
class ApkFaultTest {
    private val app = RuntimeEnvironment.getApplication()
    private val file = File(app.cacheDir, "a.apk").apply { writeText("x") }
    private val release = releaseOf("14.1")

    private fun signing(vararg signers: String) =
        SigningInfo().also {
            shadowOf(it).setSignatures(signers.map { text -> Signature(text) }.toTypedArray())
        }

    private fun packageOf(
        name: String = app.packageName,
        code: Long = 14_001,
        signing: SigningInfo? = signing("0a"),
    ) =
        PackageInfo().apply {
            packageName = name
            longVersionCode = code
            signingInfo = signing
        }

    private fun faultOf(apk: PackageInfo?): String? {
        shadowOf(app.packageManager).setPackageArchiveInfo(file.path, apk)
        return apkFault(app, file, release)
    }

    @Before
    fun theAppIsInstalledWithItsCertificate() {
        val installed = packageOf(code = INSTALLED.toLong())
        installed.applicationInfo = app.applicationInfo
        shadowOf(app.packageManager).installPackage(installed)
    }

    @Test fun theAnnouncedApkOfThisAppHasNoFault() = assertNull(faultOf(packageOf()))

    @Test
    fun everythingElseHasOne() {
        val cases =
            mapOf(
                "no APK" to null,
                "another app" to packageOf(name = "org.example"),
                "another version" to packageOf(code = 14_002),
                "the installed version" to packageOf(code = INSTALLED.toLong()),
                "the code with a major part" to packageOf(code = (1L shl 32) + 14_001),
                "another certificate" to packageOf(signing = signing("0b")),
                "one certificate more" to packageOf(signing = signing("0a", "0b")),
                "no certificate" to packageOf(signing = signing()),
                "nothing about a signature" to packageOf(signing = null),
            )
        for ((what, apk) in cases) assertNotNull(what, faultOf(apk))
    }

    @Test
    fun anInstalledAppWithoutAReadableCertificateTakesNothing() {
        val installed = packageOf(code = INSTALLED.toLong(), signing = null)
        installed.applicationInfo = app.applicationInfo
        shadowOf(app.packageManager).installPackage(installed)
        assertNotNull(faultOf(packageOf(signing = null)))
        assertEquals(true, faultOf(packageOf(signing = signing())) != null)
    }
}
