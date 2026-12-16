package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import ng.tshia.tiggidytaggidy.library.CheckIntervalStore
import ng.tshia.tiggidytaggidy.library.ExistingSongsStore
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.setup.setupStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Who stores the mode and what a read says before the owner has chosen (SPEC-suggestions 4, 18): an
 * update from release 6 (setup finished, nothing stored) is automatic; a setup that is not finished
 * and has no choice yet is manual, so that nothing is written before the choice.
 */
@RunWith(RobolectricTestRunner::class)
class SettingsWriteModeTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("write-mode", Context.MODE_PRIVATE)
    private val libraryPrefs = context.getSharedPreferences("write-mode-lib", Context.MODE_PRIVATE)
    private var finished = true

    @Before
    fun clean() {
        prefs.edit().clear().commit()
        libraryPrefs.edit().clear().commit()
    }

    private fun store() =
        SettingsStore(
            prefs,
            ExistingSongsStore(libraryPrefs),
            CheckIntervalStore(libraryPrefs),
            setupFinished = { finished },
        )

    @Test
    fun anUpdateFromRelease6HasNothingStoredIsAutomaticAndIsNotAsked() {
        val store = store()
        assertEquals(WriteMode.AUTOMATIC, store.writeMode)
        assertFalse(store.writeModeChosen)
    }

    @Test
    fun aSetupNotFinishedWithoutAChoiceIsManualSoNothingIsWrittenBeforeIt() {
        finished = false
        val store = store()
        assertEquals(WriteMode.MANUAL, store.writeMode)
        assertFalse(store.writeModeChosen)
    }

    @Test
    fun theChoiceHoldsAtOnceAndForEveryNewObjectAlsoWhileTheSetupIsNotFinished() {
        finished = false
        store().writeMode = WriteMode.AUTOMATIC
        val again = store()
        assertTrue(again.writeModeChosen)
        assertEquals(WriteMode.AUTOMATIC, again.writeMode)
        again.writeMode = WriteMode.MANUAL
        assertEquals(WriteMode.MANUAL, store().writeMode)
        assertTrue(store().writeModeChosen)
    }

    @Test
    fun aValueThisBuildDoesNotKnowIsChosenAndManual() {
        prefs.edit().putString("write_mode", "FROM_A_LATER_RELEASE").commit()
        assertTrue(store().writeModeChosen)
        assertEquals(WriteMode.MANUAL, store().writeMode)
    }

    @Test
    fun storingTheModeChangesNothingButItsOneKey() {
        val store = store()
        store.setOnBar(ng.tshia.tiggidytaggidy.core.BarItem.MOOD, false)
        val before = prefs.all.toMap()
        val libraryBefore = libraryPrefs.all.toMap()
        store.writeMode = WriteMode.MANUAL
        assertEquals(before + ("write_mode" to "MANUAL"), prefs.all.toMap())
        assertEquals(libraryBefore, libraryPrefs.all.toMap())
    }

    @Test
    fun theRealFactoryAsksTheSetupStoreWhetherTheSetupIsFinished() {
        val real = settingsStore(context)
        setupStore(context).finished = false
        assertEquals(WriteMode.MANUAL, real.writeMode)
        setupStore(context).finished = true
        assertEquals(WriteMode.AUTOMATIC, real.writeMode)
        real.writeMode = WriteMode.MANUAL
        assertEquals(WriteMode.MANUAL, settingsStore(context).writeMode)
    }

    @Test
    fun storingTheModeSaysWhetherThePreferencesTookIt() {
        val flaky = FlakyPrefs(prefs)
        val store =
            SettingsStore(
                flaky,
                ExistingSongsStore(libraryPrefs),
                CheckIntervalStore(libraryPrefs),
                setupFinished = { true },
            )
        assertTrue(store.storeWriteMode(WriteMode.MANUAL))
        assertEquals(WriteMode.MANUAL, store.writeMode)
        flaky.failCommit = true
        assertFalse(store.storeWriteMode(WriteMode.AUTOMATIC))
        // Nothing was stored: the mode is what it was, and no choice was recorded either.
        assertEquals(WriteMode.MANUAL, store.writeMode)
        flaky.failCommit = false
        prefs.edit().clear().commit()
        flaky.failCommit = true
        assertFalse(store.storeWriteMode(WriteMode.MANUAL))
        assertFalse(store.writeModeChosen)
    }
}
