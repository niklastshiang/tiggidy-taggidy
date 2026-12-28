package ng.tshia.tiggidytaggidy.shell.setup

import android.content.Context
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The bar step's place and state (SPEC-setup-bar 2, 5, 6; app-shell-125): after the mode step,
 * answered by `bar_chosen` and not by what the bar holds, left out of the list's notices, and the
 * two model steps there only while the bar asks for what they download.
 */
@RunWith(RobolectricTestRunner::class)
class SetupBarStatusTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun facts(bar: Set<BarItem> = BarItem.entries.toSet(), chosen: Boolean = false) =
        SetupFacts(
            PermissionState(Requirement.entries.associateWith { true }, false),
            batteryExempt = true,
            modelsReady = false,
            modelsConsented = false,
            modelBytes = 441_000_000L,
            genreMoodBytes = 113_000_000L,
            bar = bar,
            barChosen = chosen,
        )

    @Test
    fun theBarStepSitsBetweenTheModeStepAndTheMediaManagement() {
        val order = SetupStep.entries
        assertEquals(
            listOf(SetupStep.WRITE_MODE, SetupStep.BAR, SetupStep.MANAGE_MEDIA),
            order.subList(
                order.indexOf(SetupStep.WRITE_MODE),
                order.indexOf(SetupStep.WRITE_MODE) + 3,
            ),
        )
    }

    @Test
    fun theStepIsMetOnlyWhenItWasAnsweredAndItsFixIsTheChoice() {
        val open = stepStatuses(facts(chosen = false)).first { it.step == SetupStep.BAR }
        assertFalse(open.met)
        assertEquals(Fix.ChooseBar, open.fix)
        val answered = stepStatuses(facts(chosen = true)).first { it.step == SetupStep.BAR }
        assertTrue(answered.met)
    }

    @Test
    fun allOnIsNoAnswerAndAnEmptyBarIsAnAnswerOnlyOnceChosen() {
        val all = stepStatuses(facts(bar = BarItem.entries.toSet(), chosen = false))
        assertFalse(all.first { it.step == SetupStep.BAR }.met)
        val none = stepStatuses(facts(bar = emptySet(), chosen = true))
        assertTrue(none.first { it.step == SetupStep.BAR }.met)
    }

    @Test
    fun theListsNoticesNeverNameTheBarStep() {
        val statuses = stepStatuses(facts(chosen = false))
        assertTrue(statuses.any { it.step == SetupStep.BAR && !it.met })
        assertTrue(missingSteps(statuses).none { it.step == SetupStep.BAR })
    }

    @Test
    fun theModelStepsFollowTheBarInEveryCombinationOfLyricsSubgenreAndMood() {
        for (lyrics in listOf(true, false)) {
            for (subgenre in listOf(true, false)) {
                for (mood in listOf(true, false)) {
                    val bar = buildSet {
                        add(BarItem.TITLE)
                        add(BarItem.COVER)
                        if (lyrics) add(BarItem.SYNCED_LYRICS)
                        if (subgenre) add(BarItem.SUBGENRE)
                        if (mood) add(BarItem.MOOD)
                    }
                    val steps = stepStatuses(facts(bar)).map { it.step }
                    val label = "lyrics=$lyrics subgenre=$subgenre mood=$mood"
                    assertEquals(label, lyrics, SetupStep.MODELS in steps)
                    assertEquals(label, subgenre || mood, SetupStep.GENRE_MOOD_MODELS in steps)
                }
            }
        }
    }

    @Test
    fun withTheWholeBarOnBothModelStepsAreThereAsToday() {
        val steps = stepStatuses(facts()).map { it.step }
        assertTrue(SetupStep.MODELS in steps)
        assertTrue(SetupStep.GENRE_MOOD_MODELS in steps)
    }

    @Test
    fun theListsNoticeFollowsTheBarToo() {
        val withoutLyrics = BarItem.entries.toSet() - BarItem.SYNCED_LYRICS
        val notices = missingSteps(stepStatuses(facts(withoutLyrics))).map { it.step }
        assertFalse(SetupStep.MODELS in notices)
        assertTrue(SetupStep.GENRE_MOOD_MODELS in notices)
    }

    @Test
    fun theFactsReadTheBarFromTheSettingsAndTheAnswerFromTheSetupStore() {
        val permissions = { facts().permissions }
        val before = readSetupFacts(context, permissions, { true })
        assertEquals(BarItem.entries.toSet(), before.bar)
        assertFalse(before.barChosen)

        settingsStore(context).setOnBar(BarItem.SYNCED_LYRICS, false)
        settingsStore(context).coverFill = false
        setupStore(context).barChosen = true
        val after = readSetupFacts(context, permissions, { true })
        assertEquals(BarItem.entries.toSet() - BarItem.SYNCED_LYRICS, after.bar)
        assertTrue(after.barChosen)
    }

    @Test
    fun theCoverStaysInTheFactsWhileEitherOfItsSwitchesIsOn() {
        val settings = settingsStore(context)
        settings.coverFill = false
        settings.coverImprove = true
        val permissions = { facts().permissions }
        assertTrue(BarItem.COVER in readSetupFacts(context, permissions, { true }).bar)
        settings.coverImprove = false
        assertFalse(BarItem.COVER in readSetupFacts(context, permissions, { true }).bar)
    }

    @Test
    fun theAnswerIsKeptApartFromFinishedAndFromTheBar() {
        val store = setupStore(context)
        assertFalse(store.barChosen)
        store.finished = true
        assertFalse(store.barChosen)
        store.barChosen = true
        assertTrue(setupStore(context).barChosen)
        assertTrue(setupStore(context).finished)
    }
}
