package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.OpenedSong
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongResult
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.WriteOutcome
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What the gate of the app's own writes says about a song's write grant (SPEC-write-grants 3): it
 * asks the system's answer in the automatic mode, needs none in the manual mode (nothing is written
 * there), and reads the mode at the moment of the question.
 */
@RunWith(RobolectricTestRunner::class)
class GateGrantsTest {
    private val untouched =
        object : Library {
            override fun openForReading(song: Song): OpenedSong = error("not read")

            override suspend fun write(batch: List<SongResult>): WriteOutcome = error("not written")
        }
    private val song =
        Song(Uri.parse("content://media/external/audio/media/1"), "M/", "a.mp3", "audio/mpeg", 1, 1)
    private var mode = WriteMode.AUTOMATIC
    private var granted = false
    private val asked = mutableListOf<Song>()
    private val gate =
        gated(
            untouched,
            { mode },
            grants = {
                asked += it
                granted
            },
        )

    @Test
    fun theAutomaticModeAsksTheSystemsAnswerEachTime() {
        assertEquals(false, gate.canWrite(song))
        granted = true
        assertEquals(true, gate.canWrite(song))
        assertEquals(listOf(song, song), asked)
    }

    @Test
    fun theManualModeNeedsNoGrantBecauseNothingIsWrittenAndAsksNothing() {
        mode = WriteMode.MANUAL
        assertEquals(true, gate.canWrite(song))
        assertEquals(emptyList<Song>(), asked)
    }

    @Test
    fun theModeIsReadAtTheMomentOfTheQuestion() {
        mode = WriteMode.MANUAL
        assertEquals(true, gate.canWrite(song))
        mode = WriteMode.AUTOMATIC
        assertEquals(false, gate.canWrite(song))
    }
}
