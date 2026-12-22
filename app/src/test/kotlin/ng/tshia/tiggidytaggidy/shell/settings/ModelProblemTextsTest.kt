package ng.tshia.tiggidytaggidy.shell.settings

import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.models.HASH_MISMATCH
import ng.tshia.tiggidytaggidy.models.ModelProblem
import ng.tshia.tiggidytaggidy.models.NETWORK_REASON
import ng.tshia.tiggidytaggidy.models.NO_SPACE_REASON
import ng.tshia.tiggidytaggidy.models.TOO_LARGE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Which words each group of failures has, and that a stored text of an earlier release (the raw
 * texts of releases 2 to 7, among them a platform text) reads as its group and is never shown
 * (SPEC-changes-shown 18, 20 to 22).
 */
@RunWith(RobolectricTestRunner::class)
class ModelProblemTextsTest {
    private val res = RuntimeEnvironment.getApplication().resources

    @Test
    fun everyGroupHasItsOwnReasonAndItsOwnNextStep() {
        val expected =
            mapOf(
                ModelProblem.MISSING to
                    (R.string.model_problem_missing to R.string.model_problem_missing_next),
                ModelProblem.BUSY to
                    (R.string.model_problem_busy to R.string.model_problem_busy_next),
                ModelProblem.WRONG to
                    (R.string.model_problem_wrong to R.string.model_problem_wrong_next),
                ModelProblem.INTERRUPTED to
                    (R.string.model_problem_interrupted to R.string.model_problem_interrupted_next),
                ModelProblem.NO_SPACE to
                    (R.string.model_problem_space to R.string.model_problem_space_next),
                ModelProblem.OTHER to
                    (R.string.model_problem_other to R.string.model_problem_other_next),
            )
        assertEquals(ModelProblem.entries.toSet(), expected.keys)
        for ((group, ids) in expected) {
            assertEquals(group.name, ids.first, group.reasonRes)
            assertEquals(group.name, ids.second, group.nextRes)
        }
    }

    /**
     * What earlier releases stored, as they stored it (ModelStore, HttpModelSource, the platform).
     */
    private val stored =
        listOf(
            "HTTP 404" to ModelProblem.MISSING,
            "HTTP 403" to ModelProblem.MISSING,
            "redirect 302 without a Location" to ModelProblem.MISSING,
            "too many redirects" to ModelProblem.MISSING,
            "refusing http to models.example.test" to ModelProblem.MISSING,
            "HTTP 429" to ModelProblem.BUSY,
            "HTTP 503" to ModelProblem.BUSY,
            HASH_MISMATCH to ModelProblem.WRONG,
            TOO_LARGE to ModelProblem.WRONG,
            "incomplete" to ModelProblem.INTERRUPTED,
            NETWORK_REASON to ModelProblem.INTERRUPTED,
            NO_SPACE_REASON to ModelProblem.NO_SPACE,
            // The platform's own texts, which releases before the short reasons stored as they
            // were.
            "connection reset" to ModelProblem.OTHER,
            "Unable to resolve host \"models.example.test\": No address associated with hostname" to
                ModelProblem.OTHER,
            "No space left on device" to ModelProblem.OTHER,
            "SocketTimeoutException" to ModelProblem.OTHER,
            "" to ModelProblem.OTHER,
        )

    @Test
    fun aStoredTextOfAnEarlierReleaseReadsAsItsGroup() {
        for ((text, group) in stored) assertEquals(text, group, ModelProblem.of(text))
    }

    @Test
    fun noGroupSaysTheRawTextOrAHostName() {
        // The app's own short reasons are plain words that a sentence may use too ("network").
        val own = setOf("", NETWORK_REASON, NO_SPACE_REASON, "incomplete", HASH_MISMATCH, TOO_LARGE)
        for ((text, group) in stored.filter { it.first !in own }) {
            for (id in listOf(group.reasonRes, group.nextRes)) {
                val words = res.getString(id)
                assertFalse("$text in: $words", words.contains(text))
                assertFalse("a host name in: $words", words.contains("example.test"))
            }
        }
    }

    @Test
    fun theSixReasonsAreSixDifferentSentences() {
        val reasons = ModelProblem.entries.map { res.getString(it.reasonRes) }
        assertEquals(6, reasons.toSet().size)
        assertNotEquals(
            res.getString(ModelProblem.OTHER.nextRes),
            res.getString(ModelProblem.BUSY.nextRes),
        )
    }

    @Test
    @Config(qualifiers = "de")
    fun inGermanTheNextStepOfAWrongFileNamesTheButtonOfTheWordList() {
        assertEquals(
            "Die App hat sie verworfen. Tippe auf „Herunterladen“, um es noch einmal zu versuchen. " +
                "Klappt es wieder nicht, hilft nur ein Update der App.",
            res.getString(ModelProblem.WRONG.nextRes),
        )
        assertEquals("der Server ist gerade überlastet", res.getString(ModelProblem.BUSY.reasonRes))
    }
}
