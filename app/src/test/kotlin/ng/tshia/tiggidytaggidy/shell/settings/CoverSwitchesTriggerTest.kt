package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.testing.WorkManagerTestInitHelper
import ng.tshia.tiggidytaggidy.core.BarItem
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * SPEC-says-what-it-does 23 (CLAUDE.md "Triggers"): only the owner and the migration change the two
 * switches, and a change starts no run.
 */
@RunWith(RobolectricTestRunner::class)
class CoverSwitchesTriggerTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun allWork(): List<WorkInfo> =
        WorkManager.getInstance(context)
            .getWorkInfos(WorkQuery.Builder.fromStates(WorkInfo.State.entries).build())
            .get()

    @Test
    fun switchChangeEnqueuesNothing() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val before = allWork().size
        val settings = settingsStore(context)
        settings.coverFill = false
        settings.coverImprove = false
        settings.coverFill = true
        settings.coverShrink = true
        settings.coverLimit = CoverLimit.PX_2000
        settings.setOnBar(BarItem.COVER, false)
        settings.setBar(BarItem.entries.toSet(), coverImprove = true)
        assertEquals("no job was enqueued by a switch", before, allWork().size)
    }

    @Test
    fun theMigrationEnqueuesNothingAndTouchesNoOtherPreferences() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val library = context.getSharedPreferences("library", Context.MODE_PRIVATE)
        val libraryBefore = library.all.toMap()
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
        settingsStore(context)
        assertEquals(libraryBefore, library.all.toMap())
        assertEquals(0, allWork().size)
    }

    @Test
    fun theOwnersWritesOfOtherSettingsLeaveTheSwitchesAlone() {
        val settings = settingsStore(context)
        settings.coverFill = false
        settings.coverImprove = true
        settings.grouping = Grouping.DAY
        settings.coverQuality = CoverQuality.HUGE
        settings.checkLyrics = true
        settings.setOnBar(BarItem.BPM, false)
        assertEquals(
            CoverSwitches(fill = false, improve = true),
            settingsStore(context).coverSwitches,
        )
    }
}
