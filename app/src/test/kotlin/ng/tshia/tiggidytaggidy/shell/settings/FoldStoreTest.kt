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
        foldStore(context).existingFolded = false
        assertFalse(foldStore(context).existingFolded)
        foldStore(context).existingFolded = true
        assertTrue(foldStore(context).existingFolded)
        // the settings themselves are untouched
        assertEquals(SettingsSnapshot(), settingsStore(context).snapshot())
    }
}
