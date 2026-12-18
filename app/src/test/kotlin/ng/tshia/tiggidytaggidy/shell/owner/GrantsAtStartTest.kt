package ng.tshia.tiggidytaggidy.shell.owner

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import ng.tshia.tiggidytaggidy.MainActivity
import ng.tshia.tiggidytaggidy.shell.setup.setupStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * When the app takes the write grants (SPEC-write-grants 1, app-shell): at the activity's start and
 * at every return to the front, and a pass that goes on is cancelled when the app is stopped. The
 * work behind the activity is a fake that counts passes; every test ends when its passes have.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class GrantsAtStartTest {
    private val compose = createEmptyComposeRule()

    @get:Rule val rules: RuleChain = RuleChain.outerRule(NoticeWorkRule()).around(compose)

    private val context: Application = RuntimeEnvironment.getApplication()
    private var scenario: ActivityScenario<MainActivity>? = null
    private lateinit var work: GrantWork
    private val scopeJob = SupervisorJob()
    private var started = 0
    private val cancelled = mutableListOf<Boolean>()
    private var inside = CompletableDeferred<Unit>()

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        setupStore(context).finished = true
        work =
            GrantWork(CoroutineScope(scopeJob + Dispatchers.Default), { AppOpen.isOpen }) {
                started++
                inside.complete(Unit)
                try {
                    CompletableDeferred<Unit>().await()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    cancelled += true
                    throw e
                }
            }
        GrantWorks.useForTest(work)
    }

    @After
    fun tearDown() {
        scenario?.close()
        compose.waitForIdle()
        // A pass the stop did not cancel (the test says so) is ended here, so nothing outlives it.
        work.stopped()
        GrantWorks.idle()
        GrantWorks.useForTest(null)
    }

    private fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Your songs").fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * The media provider's own window (`PermissionActivity`, a dialog theme) shows over the
     * activity for a moment when a request is sent: it can only pause the activity, and a pause
     * neither cancels the pass nor starts another one when the activity is resumed. (That the real
     * window does not stop the activity is read from its theme, not measured: a phone step.)
     */
    @Test
    fun aWindowThatOnlyPausesTheActivityNeitherCancelsThePassNorStartsAnother() {
        launch()
        runBlocking { withTimeout(10_000) { inside.await() } }
        scenario!!.moveToState(Lifecycle.State.STARTED)
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
        assertEquals(1, started)
        // Asked of the job itself: a cancellation is marked at once, the pass's own handler runs
        // later.
        assertTrue(scopeJob.children.single().isActive)
    }

    @Test
    fun aPassStartsWithTheActivityAndIsCancelledWhenItStopsAndStartsAgainOnReturn() {
        launch()
        runBlocking { withTimeout(10_000) { inside.await() } }
        assertEquals(1, started)
        scenario!!.moveToState(Lifecycle.State.CREATED)
        GrantWorks.idle()
        assertEquals(listOf(true), cancelled)
        inside = CompletableDeferred()
        scenario!!.moveToState(Lifecycle.State.RESUMED)
        runBlocking { withTimeout(10_000) { inside.await() } }
        assertEquals(2, started)
        scenario!!.close()
        scenario = null
        GrantWorks.idle()
        assertTrue(cancelled.size == 2)
    }
}
