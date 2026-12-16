package ng.tshia.tiggidytaggidy.shell.settings

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class FoldStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun theExistingSongsAreFoldedUntilTheOwnerUnfoldsThem() {
        assertTrue(foldStore(context).existingFolded)
    }

    @Test
    fun theStateIsKeptAcrossStartsAndIsNotAnAppSetting() {
        ng.tshia.tiggidytaggidy.shell.setup.setupStore(context).finished = true
        foldStore(context).existingFolded = false
        assertFalse(foldStore(context).existingFolded)
        foldStore(context).existingFolded = true
        assertTrue(foldStore(context).existingFolded)
        // the settings themselves are untouched
        assertEquals(SettingsSnapshot(), settingsStore(context).snapshot())
    }

    @Test
    fun theOrderIsByTimeUntilTheOwnerChoosesAndIsKeptAcrossStarts() {
        ng.tshia.tiggidytaggidy.shell.setup.setupStore(context).finished = true
        assertEquals(ListOrder.TIME, foldStore(context).order)
        foldStore(context).order = ListOrder.NAME
        assertEquals(ListOrder.NAME, foldStore(context).order)
        assertTrue(foldStore(context).existingFolded)
        assertEquals(SettingsSnapshot(), settingsStore(context).snapshot())
    }

    @Test
    fun anOrderOfAnotherVersionIsByTime() {
        context
            .getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit()
            .putString("list_order", "BY_COLOUR")
            .commit()
        assertEquals(ListOrder.TIME, foldStore(context).order)
    }
}
