package ng.tshia.tiggidytaggidy.shell.owner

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
 */
class NoticeWorkRule : ExternalResource() {
    private val idleWork =
        GrantWork(CoroutineScope(SupervisorJob() + Dispatchers.Default), { AppOpen.isOpen }) {}

    override fun before() {
        GrantWorks.useForTest(idleWork)
    }

    override fun after() {
        try {
            NoticeWork.idle()
            idleWork.stopped()
            GrantWorks.idle()
        } finally {
            GrantWorks.useForTest(null)
        }
    }
}
