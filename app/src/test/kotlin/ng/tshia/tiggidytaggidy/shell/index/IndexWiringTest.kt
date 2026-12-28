package ng.tshia.tiggidytaggidy.shell.index

import android.content.Context
import kotlinx.coroutines.runBlocking
import ng.tshia.tiggidytaggidy.SharedDatabaseRule
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.duplicates.SoundPrintMemory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.quality.Examined
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class IndexWiringTest {
    @get:Rule val sharedDatabase = SharedDatabaseRule()

    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun aSongThatLeavesTheLibraryTakesItsDeepCheckAlong() {
        // SPEC-quality-check 5: dropped when the song leaves the library.
        val memory = QualityMemory(QueueDatabase.shared(context))
        val stamp = FileStamp(1, 2, 3)
        memory.remember(TestRows.uri(1), stamp, DeepCheck.Checked(16_100u, 0u, false))
        memory.remember(TestRows.uri(2), stamp, DeepCheck.Checked(16_100u, 0u, false))
        val prints = SoundPrintMemory(QueueDatabase.shared(context))
        for (id in 1..2) prints.remember(TestRows.uri(id), stamp, byteArrayOf(1))
        runBlocking { songIndexer(context).remove(TestRows.uri(1)) }
        assertEquals(Examined.NotYet, memory.recall(TestRows.uri(1), stamp))
        assertEquals(
            Examined.Done(DeepCheck.Checked(16_100u, 0u, false)),
            memory.recall(TestRows.uri(2), stamp),
        )
        // SPEC-duplicates 11: and its fingerprint.
        assertEquals(listOf(false, true), (1..2).map { prints.knows(TestRows.uri(it), stamp) })
    }
}
