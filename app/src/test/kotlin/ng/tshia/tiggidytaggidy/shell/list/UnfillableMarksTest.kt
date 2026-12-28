package ng.tshia.tiggidytaggidy.shell.list

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.TrackGain
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.loudness.LoudnessMemory
import ng.tshia.tiggidytaggidy.loudness.Measured
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.unfillableFrom
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The marks of an item the app heard no answer for (SPEC-standings 27a): "cannot be filled", read
 * from the real memories of tempo and genre and mood, not "missing, the app can add it".
 */
@RunWith(RobolectricTestRunner::class)
class UnfillableMarksTest {
    private val db = QueueDatabase(RuntimeEnvironment.getApplication(), null)
    private val tempo = TempoMemory(db)
    private val genreMood = GenreMoodMemory(db)
    private val loudness = LoudnessMemory(db)
    private val views = BarViews(notFillable = unfillableFrom(db))
    private val song = TestRows.complete(1).copy(mood = null, bpm = null)
    private val bar = SettingsSnapshot().barItems

    @After fun tearDown() = db.close()

    private fun marks() =
        views
            .of(listOf(song), bar, SettingsSnapshot().coverQuality)
            .single()
            .second
            .marks
            .associate {
                it.item to it.state
            }

    @Test
    fun nothingRememberedLeavesTheItemsToBeFilled() {
        val marks = marks()
        assertEquals(MarkState.MISSING_FILLABLE, marks[BarItem.BPM])
        assertEquals(MarkState.MISSING_FILLABLE, marks[BarItem.MOOD])
    }

    @Test
    fun noTempoAndNothingHeardMakeBpmAndMoodNotFillable() {
        val _ = marks()
        tempo.remember(song.uri, song.stamp, Heard.NoTempo)
        genreMood.remember(song.uri, song.stamp, mood = Field.nothingHeard())
        val marks = marks()
        assertEquals(MarkState.MISSING_NOT_FILLABLE, marks[BarItem.BPM])
        assertEquals(MarkState.MISSING_NOT_FILLABLE, marks[BarItem.MOOD])
        // The summary and the strip count gaps: still two gaps, now said as ones to live with.
        assertEquals(
            listOf(BarItem.MOOD, BarItem.BPM),
            views
                .of(listOf(song), bar, SettingsSnapshot().coverQuality)
                .single()
                .second
                .gaps
                .filter { it == BarItem.MOOD || it == BarItem.BPM },
        )
    }

    @Test
    fun aFormatThatCannotBeHeardIsNotFillableEither() {
        tempo.remember(song.uri, song.stamp, Heard.Unsupported)
        genreMood.remember(song.uri, song.stamp, mood = Field.cannotBeHeard())
        val marks = marks()
        assertEquals(MarkState.MISSING_NOT_FILLABLE, marks[BarItem.BPM])
        assertEquals(MarkState.MISSING_NOT_FILLABLE, marks[BarItem.MOOD])
    }

    @Test
    fun aMemoryOfAnotherFileOrAFieldStillToBeAskedChangesNothing() {
        tempo.remember(song.uri, FileStamp(1, 2, 3), Heard.NoTempo)
        genreMood.remember(song.uri, song.stamp, mood = Field.asked())
        val marks = marks()
        assertEquals(MarkState.MISSING_FILLABLE, marks[BarItem.BPM])
        assertEquals(MarkState.MISSING_FILLABLE, marks[BarItem.MOOD])
    }

    @Test
    fun theMarkChangesWhenTheMemoryDoesAndTheRowStaysTheSame() {
        assertEquals(MarkState.MISSING_FILLABLE, marks()[BarItem.BPM])
        tempo.remember(song.uri, song.stamp, Heard.NoTempo)
        assertEquals(MarkState.MISSING_NOT_FILLABLE, marks()[BarItem.BPM])
        tempo.forget(song.uri)
        assertEquals(MarkState.MISSING_FILLABLE, marks()[BarItem.BPM])
    }

    @Test
    fun aSongThatHasNoLoudnessToMeasureIsNotFillable() {
        val bar = listOf(BarItem.LOUDNESS)
        val song = song.copy(trackGain = null)
        val quality = SettingsSnapshot().coverQuality
        fun mark() = views.of(listOf(song), bar, quality).single().second.stateOf(BarItem.LOUDNESS)
        assertEquals(MarkState.MISSING_FILLABLE, mark())
        for (measured in listOf(Measured.None, Measured.Unsupported)) {
            loudness.remember(song.uri, song.stamp, measured)
            assertEquals(MarkState.MISSING_NOT_FILLABLE, mark())
        }
        // Measured and not written yet: the next run writes it.
        loudness.remember(song.uri, song.stamp, Measured.Loudness(TrackGain(-650, 988_553u)))
        assertEquals(MarkState.MISSING_FILLABLE, mark())
    }
}
