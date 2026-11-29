package ng.tshia.tiggidytaggidy.library

import android.Manifest
import android.app.AppOpsManager
import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowBuild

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

    private fun install(name: String, system: Boolean) {
        val info =
            PackageInfo().apply {
                packageName = name
                applicationInfo =
                    ApplicationInfo().apply {
                        packageName = name
                        flags = if (system) ApplicationInfo.FLAG_SYSTEM else 0
                    }
            }
        shadowOf(app.packageManager).installPackage(info)
    }

    @Test
    fun grapheneOsIsFoundByItsSystemSetupWizard() {
        // On the owner's phone no build string names GrapheneOS (2026-11-29); its system apps do.
        install("app.grapheneos.setupwizard", system = true)
        assertTrue(isGrapheneOs(app.packageManager))
        assertTrue(readPermissionState(app).grapheneOs)
    }

    @Test
    fun aUserAppWithThatNameIsNotGrapheneOs() {
        install("app.grapheneos.setupwizard", system = false)
        assertFalse(isGrapheneOs(app.packageManager))
        assertFalse(readPermissionState(app).grapheneOs)
    }

    @Test
    fun buildStringsNamingGrapheneOsNoLongerCount() {
        // The old detection read these; the real phone does not set them, so they must not matter.
        ShadowBuild.setFingerprint("GrapheneOS/komodo/komodo:17")
        assertFalse(isGrapheneOs(app.packageManager))
        assertFalse(readPermissionState(app).grapheneOs)
    }

    @Test
    fun withoutTheSetupWizardItIsNotGrapheneOs() {
        assertFalse(isGrapheneOs(app.packageManager))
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
