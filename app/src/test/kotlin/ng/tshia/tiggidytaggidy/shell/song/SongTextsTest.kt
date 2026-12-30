package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.ui.test.junit4.v2.createComposeRule
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.MarkState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the summary of the song view says, and in which order (SPEC-standings 5 and 17). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SongTextsTest {
    @get:Rule val compose = createComposeRule()

    private val items =
        listOf(
            BarItem.TITLE,
            BarItem.ARTIST,
            BarItem.ALBUM,
            BarItem.COVER,
            BarItem.MOOD,
            BarItem.BPM,
            BarItem.QUALITY,
        )

    /** The seven items of [items], each [MarkState.MET] but those named in [others]. */
    private fun marks(vararg others: Pair<BarItem, MarkState>): List<Mark> {
        val by = others.toMap()
        return items.map { Mark(it, by[it] ?: MarkState.MET) }
    }

    private fun summary(marks: List<Mark>, waiting: Int = 0, spoken: Boolean = true): String {
        var said = ""
        compose.setContent { said = barSummary(marks, waiting, spoken) }
        compose.waitForIdle()
        return said
    }

    @Test
    fun aDeclinedSongThatMeetsTheBarSaysSoAndNamesWhatWasDeclined() {
        assertEquals(
            "6 of 7 · meets the bar · cover declined by you",
            summary(marks(BarItem.COVER to MarkState.DECLINED)),
        )
    }

    @Test
    fun onTheScreenTheMarkSaysThatTheSongMeetsTheBarAndTheLineDoesNot() {
        assertEquals("7 of 7", summary(marks(), spoken = false))
    }

    @Test
    fun aQualityThatIsNotMeasuredIsNotCountedAndTheSongDoesNotMeetTheBarYet() {
        assertEquals(
            "5 of 7 · cover declined by you · sound quality not measured yet",
            summary(
                marks(
                    BarItem.COVER to MarkState.DECLINED,
                    BarItem.QUALITY to MarkState.NOT_MEASURED,
                ),
            ),
        )
    }

    @Test
    fun declinedComesBeforeLowQualityAndNothingMeetsTheBarThen() {
        assertEquals(
            "5 of 7 · cover declined by you · sound quality is low",
            summary(
                marks(
                    BarItem.COVER to MarkState.DECLINED,
                    BarItem.QUALITY to MarkState.LOW_QUALITY,
                ),
            ),
        )
    }

    @Test
    fun lowQualityAloneIsToldInItsOwnWordsWithNoYetAndNoVersion() {
        assertEquals(
            "6 of 7 · sound quality is low",
            summary(marks(BarItem.QUALITY to MarkState.LOW_QUALITY)),
        )
    }

    @Test
    fun whatWaitsIsToldAloneEvenWhereSomethingWasDeclined() {
        assertEquals(
            "4 of 7 · 1 item waits for your answer",
            summary(
                marks(
                    BarItem.ALBUM to MarkState.MISSING_FILLABLE,
                    BarItem.COVER to MarkState.DECLINED,
                    BarItem.QUALITY to MarkState.LOW_QUALITY,
                ),
                waiting = 1,
            ),
        )
    }

    @Test
    fun severalDeclinedItemsAreNamedTogether() {
        val said =
            summary(
                marks(
                    BarItem.MOOD to MarkState.DECLINED,
                    BarItem.COVER to MarkState.DECLINED,
                ),
            )
        assertEquals("5 of 7 · meets the bar · cover and mood declined by you", said)
    }

    @Test
    fun aMissingItemAndADeclinedOneSayOnlyTheDeclinedOne() {
        assertEquals(
            "5 of 7 · cover declined by you",
            summary(
                marks(
                    BarItem.COVER to MarkState.DECLINED,
                    BarItem.ALBUM to MarkState.MISSING_FILLABLE,
                ),
            ),
        )
    }

    @Test
    fun anItemNoVersionCanFillIsStillToldAsBeforeAfterLowQuality() {
        assertEquals(
            "5 of 7 · sound quality is low · BPM cannot be added for this file",
            summary(
                marks(
                    BarItem.QUALITY to MarkState.LOW_QUALITY,
                    BarItem.BPM to MarkState.MISSING_NOT_FILLABLE,
                ),
            ),
        )
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanSummaryIsTheSameInGerman() {
        assertEquals(
            "5 von 7 · Cover von dir abgelehnt · Klangqualität ist niedrig",
            summary(
                marks(
                    BarItem.COVER to MarkState.DECLINED,
                    BarItem.QUALITY to MarkState.LOW_QUALITY,
                ),
            ),
        )
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun aGermanDeclinedSongThatMeetsTheBar() {
        assertEquals(
            "6 von 7 · erfüllt die Messlatte · Cover von dir abgelehnt",
            summary(marks(BarItem.COVER to MarkState.DECLINED)),
        )
    }
}
