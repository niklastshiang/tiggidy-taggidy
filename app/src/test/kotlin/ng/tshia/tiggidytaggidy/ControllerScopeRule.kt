package ng.tshia.tiggidytaggidy

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.rules.ExternalResource

/**
 * The scope of a controller built on the real wiring, ended with its test. Such a controller
 * listens to the process's signals (a run's end, the owner's writes) for as long as its scope
 * lives. Left behind by one test class, it read its facts in the middle of another one's test: two
 * of them, both unconfined, asked WorkManager one inside the other on the same thread, where the
 * test's synchronous executor lets the inner question wait for the outer one for ever (CI,
 * 2026-12-28: `SongDeclinedYearTest` hung until the job's time was up).
 *
 * Inside `SharedDatabaseRule` (`order = 1`), so that nobody listens when the tables are emptied.
 */
class ControllerScopeRule : ExternalResource() {
    val scope = CoroutineScope(Dispatchers.Unconfined)

    override fun after() = scope.cancel()
}
