package ng.tshia.tiggidytaggidy.library

import android.Manifest
import android.app.AppOpsManager
import android.app.Application
import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PermissionsTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    private fun state(vararg granted: Requirement, grapheneOs: Boolean = false) =
        PermissionState(Requirement.entries.associateWith { it in granted }, grapheneOs)

    @Test
    fun requirementsAreInOrderAndOnlyManageMediaIsNotRuntime() {
        assertEquals(
            listOf(
                Requirement.READ_MEDIA_AUDIO,
                Requirement.ACCESS_MEDIA_LOCATION,
                Requirement.MANAGE_MEDIA,
                Requirement.POST_NOTIFICATIONS,
            ),
            Requirement.entries,
        )
        assertEquals("android.permission.MANAGE_MEDIA", Requirement.MANAGE_MEDIA.permission)
        assertEquals(
            listOf(Requirement.MANAGE_MEDIA),
            Requirement.entries.filterNot { it.runtime },
        )
    }

    @Test
    fun missingListsTheUngrantedOnesInEnumOrder() {
        val state = state(Requirement.ACCESS_MEDIA_LOCATION)
        assertEquals(
            listOf(
                Requirement.READ_MEDIA_AUDIO,
                Requirement.MANAGE_MEDIA,
                Requirement.POST_NOTIFICATIONS,
            ),
            state.missing,
        )
        assertFalse(state.complete)
    }

    @Test
    fun completeWhenEverythingIsGranted() {
        val state = state(*Requirement.entries.toTypedArray())
        assertTrue(state.missing.isEmpty())
        assertTrue(state.complete)
    }

    @Test
    fun anAbsentEntryCountsAsMissing() {
        val state = PermissionState(emptyMap(), false)
        assertEquals(Requirement.entries, state.missing)
    }

    @Test
    fun grapheneOsIsFoundInAnyFieldIgnoringCase() {
        assertTrue(isGrapheneOs("grapheneos-build", "google/x", "TQ3A"))
        assertTrue(isGrapheneOs("host", "GrapheneOS/shiba/shiba:16", "TQ3A"))
        assertTrue(isGrapheneOs("host", "google/x", "shiba.2026 GRAPHENEOS"))
        assertTrue(isGrapheneOs("host", "google/x", "GrapheneOs"))
    }

    @Test
    fun otherSystemsAreNotGrapheneOs() {
        assertFalse(isGrapheneOs("abfarm", "google/shiba/shiba:16/BP1A", "BP1A.250305"))
        assertFalse(isGrapheneOs("", "", ""))
        assertFalse(isGrapheneOs("graphene", "os", "grapheneOS".dropLast(2)))
    }

    @Test
    fun readsRuntimePermissionsFromTheContext() {
        shadowOf(app)
            .grantPermissions(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.POST_NOTIFICATIONS,
            )
        shadowOf(app).denyPermissions(Manifest.permission.ACCESS_MEDIA_LOCATION)
        val state = readPermissionState(app)
        assertEquals(true, state.granted[Requirement.READ_MEDIA_AUDIO])
        assertEquals(false, state.granted[Requirement.ACCESS_MEDIA_LOCATION])
        assertEquals(true, state.granted[Requirement.POST_NOTIFICATIONS])
        assertFalse(state.grapheneOs)
    }

    @Test
    fun deniedRuntimePermissionsAreMissing() {
        shadowOf(app)
            .denyPermissions(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.ACCESS_MEDIA_LOCATION,
                Manifest.permission.POST_NOTIFICATIONS,
            )
        shadowOf(app.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager)
            .setMode(
                AppOpsManager.permissionToOp(Requirement.MANAGE_MEDIA.permission),
                android.os.Process.myUid(),
                app.opPackageName,
                AppOpsManager.MODE_IGNORED,
            )
        val state = readPermissionState(app)
        assertEquals(
            listOf(
                Requirement.READ_MEDIA_AUDIO,
                Requirement.ACCESS_MEDIA_LOCATION,
                Requirement.MANAGE_MEDIA,
                Requirement.POST_NOTIFICATIONS,
            ),
            state.missing,
        )
    }

    @Test
    fun manageMediaFollowsTheAppOp() {
        val ops = shadowOf(app.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager)
        val op = AppOpsManager.permissionToOp(Requirement.MANAGE_MEDIA.permission)
        val uid = android.os.Process.myUid()
        ops.setMode(op, uid, app.opPackageName, AppOpsManager.MODE_IGNORED)
        assertFalse(readPermissionState(app).granted.getValue(Requirement.MANAGE_MEDIA))
        ops.setMode(op, uid, app.opPackageName, AppOpsManager.MODE_ALLOWED)
        assertTrue(readPermissionState(app).granted.getValue(Requirement.MANAGE_MEDIA))
    }

    @Test
    fun manageMediaIntentTargetsThePackage() {
        val intent = manageMediaIntent("ng.example.app")
        assertEquals(Settings.ACTION_REQUEST_MANAGE_MEDIA, intent.action)
        assertEquals("package:ng.example.app", intent.dataString)
    }
}
