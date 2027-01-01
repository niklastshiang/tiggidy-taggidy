package ng.tshia.tiggidytaggidy.update

import android.content.Context
import java.io.IOException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Every answer GitHub can give to a look (SPEC-auto-update, "What each source can answer"). */
@RunWith(RobolectricTestRunner::class)
class UpdateLookTest {
    private val prefs =
        RuntimeEnvironment.getApplication()
            .getSharedPreferences("updates-test", Context.MODE_PRIVATE)
    private val store = UpdateStore(prefs, INSTALLED)
    private val github = FakeGitHub()

    private fun look(at: Long = 100L) = UpdateLook(store, github, INSTALLED) { at }.look()

    @Test
    fun aNewerReleaseIsRememberedAndNothingButTheAnswerIsFetched() {
        assertEquals(Looked.Newer(releaseOf("14.1")), look())
        assertEquals(releaseOf("14.1"), store.found)
        assertEquals(100L, store.checkedAt)
        assertEquals(listOf(NEWEST_RELEASE to 0L), github.asked)
    }

    private fun withNews(number: String, text: String = newsOf(number)) {
        github.newest = releaseOf(number)
        github.answer =
            { answerOf(github.newest, more = newsAsset(number, text)).toByteArray() }
        github.news = { text.toByteArray() }
    }

    @Test
    fun theNewsOfANewerReleaseComeAlongOnce() {
        withNews("14.1")
        look()
        assertEquals(newsOf("14.1"), store.news)
        look()
        assertEquals("asked for once", 3, github.asked.size)
        withNews("14.2")
        look()
        assertEquals(newsOf("14.2"), store.news)
        // The installed release tells its news itself.
        withNews("14.0")
        look()
        assertNull(store.news)
        assertEquals(6, github.asked.size)
    }

    @Test
    fun withoutItsNewsTheReleaseIsStillFoundAndTheNextLookAsksAgain() {
        val cases =
            mapOf<String, () -> Unit>(
                "another status" to { github.newsStatus = 404 },
                "a break" to { github.news = { throw IOException("reset") } },
                "other bytes" to { github.news = { newsOf("14.9").toByteArray() } },
                "more bytes" to { github.news = { (newsOf("14.1") + " ").toByteArray() } },
            )
        for ((what, set) in cases) {
            store.forget()
            withNews("14.1")
            set()
            assertEquals(what, Looked.Newer(releaseOf("14.1")), look())
            assertNull(what, store.news)
            assertNull(what, store.problem)
            github.newsStatus = 200
            withNews("14.1")
            look()
            assertEquals(what, newsOf("14.1"), store.news)
        }
    }

    @Test
    fun theInstalledReleaseAndAnOlderOneAreNoUpdateAndAnEarlierFindGoes() {
        for (number in listOf("14.0", "13.0", "11.0")) {
            store.checked(1L, releaseOf("14.1"))
            github.newest = releaseOf(number)
            assertEquals(number, Looked.UpToDate, look())
            assertNull(number, store.found)
            assertEquals(100L, store.checkedAt)
        }
    }

    @Test
    fun withoutAnAnswerThatCanBeUsedWhatWasFoundStaysAndTheProblemIsTold() {
        val broken = answerOf(releaseOf("14.2"), draft = true).toByteArray()
        val endless =
            ByteArray(1_000_001) { ' '.code.toByte() } + answerOf(releaseOf("14.2")).toByteArray()
        val cases =
            mapOf<String, () -> Unit>(
                "no network" to { github.failure = UnknownHostException("api.github.com") },
                "a timeout" to { github.failure = IOException("timeout") },
                "too many requests" to { github.answerStatus = 403 },
                "too many requests, newly said" to { github.answerStatus = 429 },
                "no release" to { github.answerStatus = 404 },
                "a failure there" to { github.answerStatus = 502 },
                "an unusable answer" to { github.answer = { broken } },
                "an answer that is too long" to { github.answer = { endless } },
                "a break in the answer" to { github.answer = { throw IOException("reset") } },
            )
        for ((what, set) in cases) {
            store.checked(1L, releaseOf("14.1"))
            store.problem = null
            github.failure = null
            github.answerStatus = 200
            github.answer = { answerOf(releaseOf("14.2")).toByteArray() }
            set()
            assertEquals(what, Looked.NoAnswer, look())
            assertEquals(what, releaseOf("14.1"), store.found)
            assertEquals(what, 1L, store.checkedAt)
            assertEquals(what, UpdateProblem.NO_ANSWER, store.problem)
        }
    }

    @Test
    fun anAnswerEndsTheProblemOfNoAnswerAndOfAnOlderReleaseButNotOfTheSameOne() {
        store.problem = UpdateProblem.NO_ANSWER
        look()
        assertNull(store.problem)
        store.problem = UpdateProblem.INSTALL
        look()
        assertEquals(UpdateProblem.INSTALL, store.problem)
        github.newest = releaseOf("14.2")
        look()
        assertNull(store.problem)
    }
}
