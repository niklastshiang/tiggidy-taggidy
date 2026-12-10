package ng.tshia.tiggidytaggidy.shell.setup

import android.content.Intent
import android.provider.Settings
import ng.tshia.tiggidytaggidy.models.ModelGroup
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FixLauncherTest {
    private val permissions = mutableListOf<String>()
    private val pages = mutableListOf<Intent>()
    private val consents = mutableListOf<ModelGroup>()
    private val launcher =
        FixLauncher("ng.example.app", permissions::add, pages::add, consents::add)

    @Test
    fun aRuntimePermissionIsAskedForInTheSystemDialog() {
        launcher.launch(Fix.RequestPermission("android.permission.POST_NOTIFICATIONS"))
        assertEquals(listOf("android.permission.POST_NOTIFICATIONS"), permissions)
        assertEquals(0, pages.size)
    }

    @Test
    fun mediaManagementOpensItsSettingsPage() {
        launcher.launch(Fix.ManageMediaSettings)
        assertEquals(Settings.ACTION_REQUEST_MANAGE_MEDIA, pages.single().action)
        assertEquals("package:ng.example.app", pages.single().dataString)
    }

    @Test
    fun theAppSettingsFixOpensTheAppsDetailsPage() {
        launcher.launch(Fix.AppSettings)
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pages.single().action)
        assertEquals("package:ng.example.app", pages.single().dataString)
    }

    @Test
    fun theDownloadFixRecordsTheConsent() {
        launcher.launch(Fix.DownloadModels(441_000_000L, wifiOnly = true, consented = false))
        assertEquals(listOf(ModelGroup.LYRICS), consents)
        assertEquals(0, permissions.size + pages.size)
    }

    @Test
    fun theGenreMoodFixRecordsTheConsentOfItsOwnGroup() {
        launcher.launch(
            Fix.DownloadModels(
                113_000_000L,
                wifiOnly = true,
                consented = false,
                group = ModelGroup.GENRE_MOOD,
            ),
        )
        assertEquals(listOf(ModelGroup.GENRE_MOOD), consents)
    }
}
