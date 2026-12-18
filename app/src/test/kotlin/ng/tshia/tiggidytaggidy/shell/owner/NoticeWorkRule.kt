package ng.tshia.tiggidytaggidy.shell.owner

import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.rules.ExternalResource

/**
 * Keeps the app's background work of a test that starts `MainActivity` from running beside the test
 * or outliving it. Before the test, the activity's grant pass is one that does nothing: the real
 * one reads the process's one queue database and the media store through the application of the
 * first test that started it, on a thread no test owns (a test that wants a pass puts its own in
 * place with `GrantWorks.useForTest`). After the test and its own rules ended, it waits for the
 * notice's background work (`NoticeWork`) and the grant work, then puts the real work back. Put it
 * outermost: `RuleChain.outerRule(NoticeWorkRule()).around(compose)`.
 *
 * It also forgets the application that the lifecycle library's one view model factory holds
 * ([forgetFirstApplication]): without it every activity of a test run, whichever class ran first in
 * the JVM, builds its view models on the first test's application, and so reads that test's stores
 * (its setup state, its write mode) instead of its own (a full run failed 13 tests together,
 * 2026-12-18).
 */
class NoticeWorkRule : ExternalResource() {
    private val idleWork =
        GrantWork(CoroutineScope(SupervisorJob() + Dispatchers.Default), { AppOpen.isOpen }) {}

    override fun before() {
        forgetFirstApplication()
        GrantWorks.useForTest(idleWork)
    }

    override fun after() {
        try {
            NoticeWork.idle()
            idleWork.stopped()
            GrantWorks.idle()
        } finally {
            GrantWorks.useForTest(null)
            forgetFirstApplication()
        }
        // The count of started activities is a static of the process that a test cannot reset: the
        // test that leaves an activity started fails here, and not the next class that asks.
        check(!AppOpen.isOpen) { "the test left an activity started (AppOpen.isOpen)" }
    }

    private companion object {
        /**
         * `AndroidViewModelFactory.getInstance` keeps the first application it is given in a
         * static, for the life of the JVM; under Robolectric every test has its own application. A
         * library that renames the field fails here, loudly, and not as a wrong store in some later
         * test.
         */
        fun forgetFirstApplication() {
            ViewModelProvider.AndroidViewModelFactory::class
                .java
                .getDeclaredField("_instance")
                .apply { isAccessible = true }
                .set(null, null)
        }
    }
}
