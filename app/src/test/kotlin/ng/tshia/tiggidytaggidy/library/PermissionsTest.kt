package ng.tshia.tiggidytaggidy.library

import android.Manifest
import android.app.AppOpsManager
import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.provider.Settings
import android.system.ErrnoException
import android.system.OsConstants
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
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
    fun requirementsAreInOrderWithTheirGrantPaths() {
        assertEquals(
            listOf(
                Requirement.READ_MEDIA_AUDIO,
                Requirement.ACCESS_MEDIA_LOCATION,
                Requirement.MANAGE_MEDIA,
                Requirement.POST_NOTIFICATIONS,
                Requirement.INTERNET,
            ),
            Requirement.entries,
        )
        assertEquals("android.permission.MANAGE_MEDIA", Requirement.MANAGE_MEDIA.permission)
        assertEquals(
            listOf(Requirement.MANAGE_MEDIA),
            Requirement.entries.filter { it.grant == GrantPath.MANAGE_MEDIA_SETTINGS },
        )
    }

    @Test
    fun internetIsGrantedInTheAppSettings() {
        assertEquals("android.permission.INTERNET", Requirement.INTERNET.permission)
        assertEquals(GrantPath.APP_SETTINGS, Requirement.INTERNET.grant)
        assertEquals(
            listOf(Requirement.INTERNET),
            Requirement.entries.filter { it.grant == GrantPath.APP_SETTINGS },
        )
        assertEquals(
            listOf(
                Requirement.READ_MEDIA_AUDIO,
                Requirement.ACCESS_MEDIA_LOCATION,
                Requirement.POST_NOTIFICATIONS,
            ),
            Requirement.entries.filter { it.grant == GrantPath.RUNTIME_DIALOG },
        )
    }

    @Test
    fun missingListsInternetWhenItIsDenied() {
        val state = state(*Requirement.entries.filter { it != Requirement.INTERNET }.toTypedArray())
        assertEquals(listOf(Requirement.INTERNET), state.missing)
        assertFalse(state.complete)
    }

    @Test
    fun readsInternetFromTheContext() {
        shadowOf(app).grantPermissions(Manifest.permission.INTERNET)
        assertTrue(readPermissionState(app) { true }.granted.getValue(Requirement.INTERNET))
        shadowOf(app).denyPermissions(Manifest.permission.INTERNET)
        assertFalse(readPermissionState(app) { true }.granted.getValue(Requirement.INTERNET))
        assertTrue(Requirement.INTERNET in readPermissionState(app) { true }.missing)
    }

    @Test
    fun anInetSocketThatOpensMeansTheNetworkIsAllowed() {
        // Robolectric's Os.close does nothing, so a bare descriptor is enough here.
        assertTrue(canOpenInetSocket { java.io.FileDescriptor() })
    }

    @Test
    fun epermOnTheSocketMeansTheNetworkIsOff() {
        assertFalse(canOpenInetSocket { throw ErrnoException("socket", OsConstants.EPERM) })
    }

    @Test
    fun eaccesOnTheSocketMeansTheNetworkIsOff() {
        assertFalse(canOpenInetSocket { throw ErrnoException("socket", OsConstants.EACCES) })
    }

    @Test
    fun anyOtherErrnoPropagates() {
        val error =
            assertThrows(ErrnoException::class.java) {
                canOpenInetSocket { throw ErrnoException("socket", OsConstants.EMFILE) }
            }
        assertEquals(OsConstants.EMFILE, error.errno)
    }

    @Test
    fun internetIsMissingWhenTheNetworkSwitchIsOffAlthoughThePermissionIsGranted() {
        shadowOf(app).grantPermissions(Manifest.permission.INTERNET)
        val state = readPermissionState(app) { false }
        assertFalse(state.granted.getValue(Requirement.INTERNET))
        assertTrue(Requirement.INTERNET in state.missing)
    }

    @Test
    fun internetIsGrantedWhenPermissionAndNetworkSwitchAreOn() {
        shadowOf(app).grantPermissions(Manifest.permission.INTERNET)
        assertTrue(readPermissionState(app) { true }.granted.getValue(Requirement.INTERNET))
        shadowOf(app).denyPermissions(Manifest.permission.INTERNET)
        assertFalse(readPermissionState(app) { true }.granted.getValue(Requirement.INTERNET))
    }

    @Test
    fun appSettingsIntentTargetsThePackage() {
        val intent = appSettingsIntent("ng.example.app")
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
        assertEquals("package:ng.example.app", intent.dataString)
    }

    @Test
    fun missingListsTheUngrantedOnesInEnumOrder() {
        val state = state(Requirement.ACCESS_MEDIA_LOCATION)
        assertEquals(
            listOf(
                Requirement.READ_MEDIA_AUDIO,
                Requirement.MANAGE_MEDIA,
                Requirement.POST_NOTIFICATIONS,
                Requirement.INTERNET,
            ),
            state.missing,
        )
        assertFalse(state.complete)
    }

    @Test
    fun onlyFourRequirementsStopARunAndNotificationsIsNotOneOfThem() {
        assertEquals(
            listOf(
                Requirement.READ_MEDIA_AUDIO,
                Requirement.ACCESS_MEDIA_LOCATION,
                Requirement.MANAGE_MEDIA,
                Requirement.INTERNET,
            ),
            Requirement.entries.filter { it.blocksRuns },
        )
        val none = state()
        assertEquals(
            listOf(
                Requirement.READ_MEDIA_AUDIO,
                Requirement.ACCESS_MEDIA_LOCATION,
                Requirement.MANAGE_MEDIA,
                Requirement.INTERNET,
            ),
            none.blocking,
        )
        assertEquals(Requirement.entries, none.missing)
        assertFalse(none.complete)
    }

    @Test
    fun withOnlyNotificationsMissingTheStateIsCompleteForTheRunsButStillSaysItIsMissing() {
        val state =
            state(
                *Requirement.entries.filter { it != Requirement.POST_NOTIFICATIONS }.toTypedArray(),
            )
        assertEquals(listOf(Requirement.POST_NOTIFICATIONS), state.missing)
        assertEquals(emptyList<Requirement>(), state.blocking)
        assertTrue(state.complete)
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
                Manifest.permission.INTERNET,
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
                Requirement.INTERNET,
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
