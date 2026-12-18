package ng.tshia.tiggidytaggidy.pipeline

import java.nio.file.Files
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.WriteMode
import org.robolectric.RuntimeEnvironment

/**
 * [library] behind the gate of the app's own writes, in [WriteMode.AUTOMATIC] unless [mode] says
 * otherwise: the way every test of the job and of the service gives its fake library to them. The
 * suggestions go to a database of their own in memory and a folder that is deleted at exit.
 */
internal fun gated(
    library: Library,
    mode: () -> WriteMode = { WriteMode.AUTOMATIC },
    database: QueueDatabase = QueueDatabase(RuntimeEnvironment.getApplication(), null),
    suggestions: Suggestions =
        Suggestions(
            database,
            Files.createTempDirectory("tiggidy-suggestions").toFile().also { it.deleteOnExit() },
        ),
    grants: (Song) -> Boolean = { true },
): SelfLibrary =
    GatedLibrary(
        library,
        mode,
        SuggestionPlans(suggestions, Declined(database)) { null },
        grants = grants,
    )
