package ng.tshia.tiggidytaggidy.shell.setup

import android.content.Intent
import ng.tshia.tiggidytaggidy.library.appSettingsIntent
import ng.tshia.tiggidytaggidy.library.manageMediaIntent
import ng.tshia.tiggidytaggidy.models.ModelGroup

/**
 * Carries out a step's [Fix]: the thin Android layer under the setup. The runtime dialog, the
 * system pages and the consent are handed in, so the mapping from a fix to an action is a plain
 * class; the setup's composable supplies the Activity Result launcher and `startActivity`.
 */
class FixLauncher(
    private val packageName: String,
    private val requestPermission: (String) -> Unit,
    private val startPage: (Intent) -> Unit,
    private val consent: (ModelGroup) -> Unit,
) {
    /** Asks for the permission, opens the page or records the consent that [fix] stands for. */
    fun launch(fix: Fix) {
        when (fix) {
            is Fix.RequestPermission -> requestPermission(fix.permission)
            Fix.ChooseMode,
            Fix.ChooseBar -> Unit
            Fix.ManageMediaSettings -> startPage(manageMediaIntent(packageName))
            Fix.AppSettings -> startPage(appSettingsIntent(packageName))
            is Fix.DownloadModels -> consent(fix.group)
        }
    }
}
