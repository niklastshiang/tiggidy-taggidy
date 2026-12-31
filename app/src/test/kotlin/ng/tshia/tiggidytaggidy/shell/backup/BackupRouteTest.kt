package ng.tshia.tiggidytaggidy.shell.backup

import android.Manifest
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import ng.tshia.tiggidytaggidy.backup.BackupCodec
import ng.tshia.tiggidytaggidy.backup.BackupContent
import ng.tshia.tiggidytaggidy.backup.BackupFiles
import ng.tshia.tiggidytaggidy.backup.BackupFilesTest
import ng.tshia.tiggidytaggidy.backup.HEAD
import ng.tshia.tiggidytaggidy.backup.Phone
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The page and the setup's question with the file picker and the permission (SPEC-backup). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class BackupRouteTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()

    private val app: Application = RuntimeEnvironment.getApplication()
    private val phone = Phone(app)
    private val job = Job()
    private val uri: Uri = DocumentsContract.buildDocumentUri("place.test", "backup")
    private val asked = mutableListOf<String>()
    private var grants = true
    private var pickerThere = true
    private var restored = 0
    private var without = 0
    private var backs = 0

    /** Answers the permission's dialog as [grants] says and every picker with [uri]. */
    private val registry =
        object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                when (contract) {
                    is RequestPermission -> {
                        asked += "permission"
                        dispatchResult(requestCode, grants)
                    }
                    is CreateDocument,
                    is OpenDocument -> {
                        if (!pickerThere) throw ActivityNotFoundException()
                        asked += if (contract is OpenDocument) "open" else "create $input"
                        dispatchResult(requestCode, uri)
                    }
                    else -> error("not asked for: $contract")
                }
            }
        }

    private val target by lazy { File(folder.root, "backup.json") }

    private val controller by lazy {
        Robolectric.buildContentProvider(BackupFilesTest.Place::class.java)
            .create("place.test")
            .get()
            .file = target
        BackupController(
            CoroutineScope(Dispatchers.Unconfined + job),
            Dispatchers.Unconfined,
            BackupSources(
                phone.restore,
                BackupFiles(app.contentResolver),
                version = "12.0",
                now = { 0 },
                saved = { null },
                keepSaved = {},
                keyThere = { false },
                folders = { null },
                drop = {},
                readAgain = { emptyList() },
                index = {},
                startRun = {},
                changed = {},
            ),
        )
    }

    @Before fun allowMusic() = shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)

    @After
    fun stop() {
        job.cancel()
        phone.database.close()
    }

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(
            LocalActivityResultRegistryOwner provides
                object : ActivityResultRegistryOwner {
                    override val activityResultRegistry = registry
                },
        ) {
            TiggidyTheme(darkTheme = false, content = content)
        }
    }

    private fun showPage() = show { BackupRoute(controller, { backs++ }, null, onTop = true) }

    private fun showWelcome() = show {
        BackupWelcomeRoute(controller, { without++ }, { restored++ }, onTop = true)
    }

    /** Only what can be tapped: the page of an open file is called "Restore", as its button is. */
    private fun tap(text: String) =
        compose.onNode(hasText(text) and hasClickAction()).performClick()

    private fun sees(text: String) = compose.onNodeWithText(text).assertExists()

    private fun file(format: Int = 1) {
        val content = BackupContent(emptyMap(), emptyList(), emptyList(), false, null)
        val text = BackupCodec.write(content, HEAD, null).decodeToString()
        target.writeText(text.replace("\"format\": 1", "\"format\": $format"))
    }

    @Test
    fun savingAsksWhereAndWritesThere() {
        showPage()
        tap("Save backup")
        sees("The backup is saved.")
        assertTrue(asked.single().startsWith("create tiggidy-taggidy-"))
        assertTrue(target.length() > 0)
    }

    @Test
    fun aFileIsOpenedRestoredAndTheWayBackClosesItFirst() {
        file()
        showPage()
        tap("Open backup")
        sees("All settings")
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        sees("Save backup")
        assertEquals(0, backs)
        tap("Open backup")
        tap("Restore")
        sees("Everything is back")
        assertEquals(listOf("open", "open"), asked)
    }

    @Test
    fun aNewerBackupLeadsToTheReleases() {
        file(format = 2)
        showPage()
        tap("Open backup")
        tap("Get the new version")
        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(
            "https://github.com/niklastshiang/tiggidy-taggidy/releases",
            started.dataString,
        )
    }

    @Test
    fun aPhoneWithoutABrowserStaysOnThePageOfTheNewerBackup() {
        shadowOf(app).checkActivities(true)
        file(format = 2)
        showPage()
        tap("Open backup")
        tap("Get the new version")
        assertNull(shadowOf(compose.activity).nextStartedActivity)
        sees("Get the new version")
    }

    @Test
    fun aPhoneWithoutAFilePickerSaysSo() {
        pickerThere = false
        showPage()
        tap("Save backup")
        sees("That did not work. Your music files are unchanged.")
        tap("Open backup")
        sees("That did not work. Your music files are unchanged.")
    }

    @Test
    fun theSetupAsksForTheMusicFirstAndGoesOnAfterTheRestore() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        file()
        showWelcome()
        tap("Open backup")
        assertEquals(listOf("permission", "open"), asked)
        assertEquals(0, restored)
        tap("Restore")
        compose.waitForIdle()
        assertEquals(1, restored)
        assertEquals(0, without)
    }

    @Test
    fun withoutTheMusicTheSetupSaysWhyAndCanStillBeginWithoutABackup() {
        shadowOf(app).denyPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        grants = false
        showWelcome()
        tap("Open backup")
        sees("The app cannot see your songs")
        assertEquals(listOf("permission"), asked)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        tap("Begin without a backup")
        assertEquals(1, without)
    }
}
