package ng.tshia.tiggidytaggidy.loudness

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * What `loudness` remembers per song and file (SPEC-more-tags 11). That it goes along in every path
 * that writes the file is in `TempoMemoryTest`, with the other memories.
 */
@RunWith(RobolectricTestRunner::class)
class LoudnessMemoryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val db = QueueDatabase(context, null)
    private val memory = LoudnessMemory(db)
    private val stamp = FileStamp(1_000, 1_700_000_000, 42)
    private val written = FileStamp(1_200, 1_700_000_100, 43)
    private val loudness = Measured.Loudness(TrackGain(-650, 988_553u))

    @After fun tearDown() = db.close()

    private fun uri(id: Int) = Uri.parse("content://media/external/audio/media/$id")

    @Test
    fun whatWasMeasuredIsRecalledForTheFileAsItWas() {
        val quiet = Measured.Loudness(TrackGain(1_234, 0u))
        for (measured in listOf(loudness, quiet, Measured.None, Measured.Unsupported)) {
            memory.remember(uri(1), stamp, measured)
            assertEquals(measured, memory.recall(uri(1), stamp))
        }
        for (other in
            listOf(
                stamp.copy(size = 1),
                stamp.copy(dateModified = 1),
                stamp.copy(generationModified = 1),
            )) {
            assertEquals(Measured.NotYet, memory.recall(uri(1), other))
        }
        assertEquals(Measured.NotYet, memory.recall(uri(2), stamp))
    }

    @Test
    fun theMemoryGoesAlongFromTheStampItHoldsAndFromNoOther() {
        memory.remember(uri(1), stamp, loudness)
        memory.follow(uri(1), stamp, written)
        assertEquals(loudness, memory.recall(uri(1), written))
        memory.follow(uri(1), stamp, FileStamp(5, 5, 5))
        assertEquals(loudness, memory.recall(uri(1), written))
    }

    @Test
    fun startingOverForgetsTheSongOnly() {
        memory.remember(uri(1), stamp, loudness)
        memory.remember(uri(2), stamp, Measured.None)
        memory.forget(uri(1))
        assertEquals(Measured.NotYet, memory.recall(uri(1), stamp))
        assertEquals(Measured.None, memory.recall(uri(2), stamp))
        memory.remember(uri(2), stamp, Measured.NotYet)
        assertEquals(Measured.NotYet, memory.recall(uri(2), stamp))
    }
}
