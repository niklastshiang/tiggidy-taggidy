package ng.tshia.tiggidytaggidy.shell.owner

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The pass state of SPEC-status 2g: none yet since the app came to the front, going, ended with n
 * left. The card tells "getting write access" (going, or none yet with songs waiting) from "cannot
 * be written to yet" (ended with songs left) by it.
 */
@RunWith(RobolectricTestRunner::class)
class GrantPassStateTest {
    @Before fun fresh() = GrantPassOutcome.reset()

    @After fun clean() = GrantPassOutcome.reset()

    @Test
    fun noneYetGoingAndEndedAreToldApart() {
        assertEquals(PassState.NoneYet, GrantPassOutcome.state())
        assertEquals(0, GrantPassOutcome.songsLeft())
        GrantPassOutcome.set(null)
        assertEquals(PassState.Going, GrantPassOutcome.state())
        assertEquals(0, GrantPassOutcome.songsLeft())
        GrantPassOutcome.set(3)
        assertEquals(PassState.Ended(3), GrantPassOutcome.state())
        assertEquals(3, GrantPassOutcome.songsLeft())
        GrantPassOutcome.set(0)
        assertEquals(PassState.Ended(0), GrantPassOutcome.state())
    }

    @Test
    fun theResetPutsAnEndedPassBackToNoneYet() {
        GrantPassOutcome.set(4)
        GrantPassOutcome.reset()
        assertEquals(PassState.NoneYet, GrantPassOutcome.state())
        assertEquals(0, GrantPassOutcome.songsLeft())
    }

    @Test
    fun aPassCancelledAtTheStopIsNotOneThatEnded() {
        val inside = CompletableDeferred<Unit>()
        val work =
            GrantWork(CoroutineScope(SupervisorJob() + Dispatchers.Default), { true }) {
                GrantPassOutcome.set(null)
                inside.complete(Unit)
                CompletableDeferred<Unit>().await()
            }
        work.visible()
        runBlocking { withTimeout(10_000) { inside.await() } }
        assertEquals(PassState.Going, GrantPassOutcome.state())
        work.stopped()
        work.idle()
        assertEquals(PassState.NoneYet, GrantPassOutcome.state())
    }
}
