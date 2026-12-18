package ng.tshia.tiggidytaggidy.shell.owner

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.work.testing.WorkManagerTestInitHelper
import ng.tshia.tiggidytaggidy.MainActivity
import ng.tshia.tiggidytaggidy.shell.list.ListViewModel
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The view models of the activity of a test are built on that test's application, not on the one of
 * the first test of the JVM that built a view model (the lifecycle library keeps it in a static).
 * Otherwise a class that runs after another one that finished the setup reads that class's stores:
 * `MainActivityTest` no longer finds the setup, `SuggestionTapTest` the write mode it set
 * (2026-12-18, the order of the classes changes with a recompile). The three tests are one test
 * three times: at least two of them are not the first of the JVM.
 */
@RunWith(RobolectricTestRunner::class)
class ViewModelsOfATestUseItsApplicationTest {
    @get:Rule val work = NoticeWorkRule()

    private fun check() {
        val app: Application = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val list = ViewModelProvider(controller.get())[ListViewModel::class.java]
            assertSame(app, list.getApplication<Application>())
        } finally {
            // The app must not stay "open" for the next class (`AppOpen`).
            controller.pause().stop().destroy()
        }
    }

    @Test fun first() = check()

    @Test fun second() = check()

    @Test fun third() = check()
}
