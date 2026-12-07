package ng.tshia.tiggidytaggidy.shell.licences

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.shell.parts.openPage

/** The id of the app's own licence, next to the libraries' ids. */
const val APP_LICENCE = "app"

/** The licences in the APK. */
fun licenceSource(context: Context): LicenceSource {
    val assets = context.applicationContext.assets
    return LicenceSource { file ->
        assets.open("licences/$file").use { it.readBytes().decodeToString() }
    }
}

/** The list of licences; [onOpen] is given the id of the one tapped. */
@Composable
fun LicencesRoute(source: LicenceSource, onBack: () -> Unit, onOpen: (String) -> Unit) {
    LicencesScreen(
        source.licences.libraries,
        onBack = onBack,
        onApp = { onOpen(APP_LICENCE) },
        onLibrary = { onOpen(it.id) },
    )
}

/**
 * The licence [id] names. An id no library has (the app was updated while the screen was saved)
 * shows the app's own. The text is read on [io], since the longest one takes a while; the screen is
 * drawn with it, so that a restored scroll position finds its paragraph.
 */
@Composable
fun LicenceRoute(
    source: LicenceSource,
    id: String,
    onBack: () -> Unit,
    io: CoroutineDispatcher = Dispatchers.IO,
) {
    val context = LocalContext.current
    val library = remember(source, id) { source.library(id) }
    val read by
        produceState<List<String>?>(null, source, id) {
            value =
                withContext(io) {
                    source.paragraphs(library?.texts ?: listOf(source.licences.app))
                }
        }
    val texts = read ?: return
    LicenceScreen(
        title = library?.name ?: stringResource(R.string.app_name),
        sub = library?.line() ?: stringResource(R.string.licences_app_sub),
        paragraphs =
            texts.ifEmpty {
                listOf(stringResource(R.string.licences_no_text, library?.licence.orEmpty()))
            },
        onBack = onBack,
        onPage =
            library?.let {
                {
                    val _ = openPage(context, it.url)
                }
            },
    )
}
