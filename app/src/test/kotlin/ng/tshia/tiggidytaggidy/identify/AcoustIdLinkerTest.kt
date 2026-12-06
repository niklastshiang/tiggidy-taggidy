package ng.tshia.tiggidytaggidy.identify

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Connecting the owner's AcoustID key (SPEC-identify, "Changes to shipped modules", app-shell). */
@RunWith(RobolectricTestRunner::class)
class AcoustIdLinkerTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val keys = acoustIdKeys(context)

    private val links = ArrayDeque<LinkResult>()
    private val states = ArrayDeque<LinkStatusResult>()
    private val asked = mutableListOf<String>()
    private var newChances = 0
    private var notFound = 14

    private val linker =
        AcoustIdLinker(
            keys,
            requestLink = { links.removeFirst() },
            linkStatus = { key ->
                asked += key
                states.removeFirst()
            },
            newChance = {
                newChances++
                notFound
            },
        )

    private val link = LinkResult.Link("pending-key", "https://acoustid.org/link/abc", "abc", "")

    @Test
    fun withNothingDoneThereIsNoKey() {
        assertEquals(KeyStanding.None, keys.standing)
        assertNull(keys.userKey)
    }

    @Test
    fun connectingKeepsTheKeyAtOnceAndGivesTheLinkToOpen() {
        links += link
        assertEquals(LinkStep.Open("https://acoustid.org/link/abc"), linker.connect("Pixel 6"))
        assertEquals(KeyStanding.Waiting("https://acoustid.org/link/abc"), keys.standing)
        // A key waiting for its approval is not used for lookups.
        assertNull(keys.userKey)
    }

    @Test
    fun noLinkLeavesTheSectionAsItWas() {
        links += LinkResult.TryLater("HTTP 503")
        assertEquals(LinkStep.NoAnswer, linker.connect("Pixel 6"))
        assertEquals(KeyStanding.None, keys.standing)
    }

    @Test
    fun anApprovedKeyBecomesTheOwnersAndSongsNotFoundGetANewChance() {
        links += link
        linker.connect("Pixel 6")
        states += LinkStatusResult.State(KeyState.APPROVED)
        assertEquals(LinkStep.Connected(14), linker.check())
        assertEquals(listOf("pending-key"), asked)
        assertEquals("pending-key", keys.userKey)
        assertEquals(KeyStanding.Connected("key"), keys.standing)
        assertEquals(1, newChances)
    }

    @Test
    fun aPendingKeyOrNoAnswerKeepsWaiting() {
        links += link
        linker.connect("Pixel 6")
        states += LinkStatusResult.State(KeyState.PENDING)
        states += LinkStatusResult.TryLater("network")
        assertEquals(LinkStep.Waiting, linker.check())
        assertEquals(LinkStep.Waiting, linker.check())
        assertEquals(KeyStanding.Waiting("https://acoustid.org/link/abc"), keys.standing)
        assertEquals(0, newChances)
    }

    @Test
    fun anExpiredOrDeclinedLinkEndsTheWaitWithItsReason() {
        for ((state, problem) in
            listOf(
                KeyState.EXPIRED to KeyProblem.EXPIRED,
                KeyState.DECLINED to KeyProblem.DECLINED,
                KeyState.REVOKED to KeyProblem.DECLINED,
                KeyState.UNKNOWN to KeyProblem.EXPIRED,
            )) {
            links += link
            linker.connect("Pixel 6")
            states += LinkStatusResult.State(state)
            assertEquals(LinkStep.Failed, linker.check())
            assertEquals(KeyStanding.Failed(problem), keys.standing)
        }
        assertEquals(0, newChances)
    }

    @Test
    fun withNothingWaitingACheckAsksNothing() {
        assertEquals(LinkStep.Nothing, linker.check())
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun cancelForgetsThePendingKey() {
        links += link
        linker.connect("Pixel 6")
        linker.cancel()
        assertEquals(KeyStanding.None, keys.standing)
        assertEquals(LinkStep.Nothing, linker.check())
    }

    @Test
    fun aPastedKeyIsKeptOnlyWhenAcoustIdApprovesIt() {
        states += LinkStatusResult.State(KeyState.UNKNOWN)
        assertEquals(LinkStep.Refused, linker.paste("  made-up  "))
        assertEquals(listOf("made-up"), asked)
        assertEquals(KeyStanding.None, keys.standing)

        states += LinkStatusResult.TryLater("network")
        assertEquals(LinkStep.NoAnswer, linker.paste("real-key-Q2f"))
        assertNull(keys.userKey)

        states += LinkStatusResult.State(KeyState.APPROVED)
        assertEquals(LinkStep.Connected(14), linker.paste("real-key-Q2f"))
        assertEquals("real-key-Q2f", keys.userKey)
        assertEquals(KeyStanding.Connected("Q2f"), keys.standing)
        assertEquals(1, newChances)
    }

    @Test
    fun anEmptyPasteAsksNothing() {
        assertEquals(LinkStep.Refused, linker.paste("   "))
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun theSameKeyPastedAgainGivesNoNewChance() {
        states += LinkStatusResult.State(KeyState.APPROVED)
        states += LinkStatusResult.State(KeyState.APPROVED)
        linker.paste("real-key-Q2f")
        assertEquals(LinkStep.Connected(0), linker.paste("real-key-Q2f"))
        assertEquals(1, newChances)
    }

    @Test
    fun removeForgetsTheKey() {
        states += LinkStatusResult.State(KeyState.APPROVED)
        linker.paste("real-key-Q2f")
        linker.remove()
        assertNull(keys.userKey)
        assertEquals(KeyStanding.None, keys.standing)
    }

    @Test
    fun aKeyAcoustIdNoLongerAcceptsIsForgottenWithItsReason() {
        states += LinkStatusResult.State(KeyState.APPROVED)
        linker.paste("real-key-Q2f")
        keys.refused()
        assertNull(keys.userKey)
        assertEquals(KeyStanding.Failed(KeyProblem.NOT_ACCEPTED), keys.standing)
    }

    @Test
    fun theStoreReadsTheSamePreferencesAgain() {
        states += LinkStatusResult.State(KeyState.APPROVED)
        linker.paste("real-key-Q2f")
        assertEquals("real-key-Q2f", acoustIdKeys(context).userKey)
    }
}
