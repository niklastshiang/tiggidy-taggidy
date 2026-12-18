package ng.tshia.tiggidytaggidy.shell.news

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.shell.setup.setupStore

/**
 * The news window's state holder on the real stores: the version code of this build, the setup's
 * `finished` and the tick, which is the setting "News after an update". [code] and [entries] are
 * the build's own; a test gives others, so that it does not depend on the version the branch is at.
 */
fun newsController(
    context: Context,
    code: Int = BuildConfig.VERSION_CODE,
    entries: List<NewsEntry> = NEWS_ENTRIES,
): NewsController {
    val app = context.applicationContext
    val settings = settingsStore(app)
    val setup = setupStore(app)
    return NewsController(
        store = newsStore(app),
        code = code,
        setupFinished = { setup.finished },
        wanted = { settings.newsWanted },
        setWanted = { settings.newsWanted = it },
        entries = entries,
    )
}

/**
 * Holds the [NewsController] across a turn of the screen, so a window that is open stays the same
 * one; built when the app starts, which is when the decision is made.
 */
class NewsViewModel(application: Application) : AndroidViewModel(application) {
    /** The news on the real system. */
    val controller: NewsController = newsController(application)
}
