package ng.tshia.tiggidytaggidy.shell.parts

import ng.tshia.tiggidytaggidy.library.ChangeItem
import ng.tshia.tiggidytaggidy.library.ChangeValue
import ng.tshia.tiggidytaggidy.library.EarlierSteps
import ng.tshia.tiggidytaggidy.library.LyricsKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The words of the undo card's sides and lines, in both languages (SPEC-changes-shown, Texts A).
 */
@RunWith(RobolectricTestRunner::class)
class UndoCardTextsTest {
    private val res = RuntimeEnvironment.getApplication().resources

    private fun lines(item: ChangeItem, before: CardSide, after: CardSide) =
        UndoCardTexts.lines(res, CardItem(item, before, after))

    private fun value(v: ChangeValue) = CardSide.Value(v)

    @Test
    fun anEmptySideUsesTheWordOfItsItem() {
        assertEquals(
            listOf("Before: empty", "After: 1999"),
            lines(ChangeItem.YEAR, CardSide.Empty, value(ChangeValue.Number(1999))),
        )
        assertEquals(
            listOf("Before: none", "After: 23 lines, 23 timed"),
            lines(
                ChangeItem.LYRICS,
                CardSide.Empty,
                value(ChangeValue.Lyrics(LyricsKind.SYNCED, 23, 23)),
            ),
        )
        assertEquals(
            listOf("Before: 500 × 400 px", "After: none"),
            lines(
                ChangeItem.COVER,
                value(ChangeValue.Picture(500, 400, "image/jpeg", null)),
                CardSide.Empty,
            ),
        )
    }

    @Test
    fun aLoudnessIsSaidInDecibelsAndADiscAsItsNumber() {
        assertEquals(
            listOf("Before: empty", "After: −6.5 dB"),
            lines(ChangeItem.LOUDNESS, CardSide.Empty, value(ChangeValue.Number(-650))),
        )
        assertEquals(
            listOf("Before: empty", "After: 2"),
            lines(ChangeItem.DISC, CardSide.Empty, value(ChangeValue.Number(2))),
        )
    }

    @Test
    fun aSideThatWasNotReadHasNoBeforeLine() {
        assertEquals(
            listOf("After: Album"),
            lines(ChangeItem.ALBUM, CardSide.NotRead, value(ChangeValue.Text("Album"))),
        )
    }

    @Test
    fun theKindsOfLyricsAndTheLrcSayTheirCounts() {
        assertEquals(
            listOf("Before: 1 line, without times", "After: instrumental"),
            lines(
                ChangeItem.LYRICS,
                value(ChangeValue.Lyrics(LyricsKind.PLAIN, 1, 0)),
                value(ChangeValue.Lyrics(LyricsKind.INSTRUMENTAL, 0, 0)),
            ),
        )
        assertEquals(
            listOf("Before: 12 lines, without times", "After: 1 line, 1 timed"),
            lines(
                ChangeItem.LYRICS,
                value(ChangeValue.Lyrics(LyricsKind.PLAIN, 12, 0)),
                value(ChangeValue.Lyrics(LyricsKind.SYNCED, 1, 1)),
            ),
        )
        assertEquals(
            listOf("Before: none", "After: 23 lines, 23 timed"),
            lines(ChangeItem.LRC, CardSide.Empty, value(ChangeValue.Lines(23))),
        )
    }

    @Test
    fun theExplicitMarkIsSaidAsAState() {
        assertEquals(
            listOf("Before: not marked as explicit", "After: marked as explicit"),
            lines(ChangeItem.EXPLICIT, CardSide.Empty, value(ChangeValue.Mark(true))),
        )
        assertEquals(
            listOf("Before: marked as explicit", "After: not marked as explicit"),
            lines(
                ChangeItem.EXPLICIT,
                value(ChangeValue.Mark(true)),
                value(ChangeValue.Mark(false)),
            ),
        )
    }

    @Test
    fun aCutTextSaysSoAndACoverThePlatformCannotMeasureNamesItsType() {
        assertEquals(
            listOf("Before: empty", "After: abc…"),
            lines(ChangeItem.TITLE, CardSide.Empty, value(ChangeValue.Text("abc", cut = true))),
        )
        assertEquals(
            listOf("Before: none", "After: image/webp"),
            lines(
                ChangeItem.COVER,
                CardSide.Empty,
                value(ChangeValue.Picture(null, null, "image/webp", null)),
            ),
        )
    }

    @Test
    fun theCoverCaptionsAndTheEarlierLineFollowTheCount() {
        assertEquals("Cover before", UndoCardTexts.coverCaption(res, before = true))
        assertEquals("Cover after", UndoCardTexts.coverCaption(res, before = false))
        assertEquals(
            "1 earlier change by the app can be undone after this one (the oldest from 3 Dec).",
            UndoCardTexts.earlier(res, EarlierSteps(1, 0), "3 Dec"),
        )
        assertEquals(
            "2 earlier changes by the app can be undone after this one, one after the other " +
                "(the oldest from 3 Dec).",
            UndoCardTexts.earlier(res, EarlierSteps(2, 0), "3 Dec"),
        )
    }

    @Test
    fun theBodyLinesAreTheSentencesOfTheTable() {
        assertEquals(
            "What exactly changed was not kept for this change.",
            UndoCardTexts.note(res, CardBody.NoDetails),
        )
        assertEquals(
            "The app rewrote the file, but no value you can see is different.",
            UndoCardTexts.note(res, CardBody.NothingVisible),
        )
        assertEquals(null, UndoCardTexts.note(res, CardBody.Items(emptyList())))
        assertEquals(
            "The file may have been changed since, by you or by another app. Undoing checks " +
                "this first.",
            UndoCardTexts.maybeChanged(res),
        )
    }

    @Test
    @Config(qualifiers = "de")
    fun theSameInGerman() {
        assertEquals(
            listOf("Vorher: keiner", "Danach: 23 Zeilen, 23 mit Zeit"),
            lines(
                ChangeItem.LYRICS,
                CardSide.Empty,
                value(ChangeValue.Lyrics(LyricsKind.SYNCED, 23, 23)),
            ),
        )
        assertEquals(
            listOf("Vorher: 12 Zeilen, ohne Zeiten", "Danach: als explizit markiert"),
            listOf(
                lines(
                    ChangeItem.LYRICS,
                    value(ChangeValue.Lyrics(LyricsKind.PLAIN, 12, 0)),
                    CardSide.Empty,
                )[0],
                lines(ChangeItem.EXPLICIT, CardSide.Empty, value(ChangeValue.Mark(true)))[1],
            ),
        )
        assertEquals("Cover vorher", UndoCardTexts.coverCaption(res, before = true))
        assertEquals("Cover danach", UndoCardTexts.coverCaption(res, before = false))
        assertEquals(
            "Davor gibt es 1 frühere Änderung der App, die sich danach rückgängig machen lässt " +
                "(die älteste vom 3.12.).",
            UndoCardTexts.earlier(res, EarlierSteps(1, 0), "3.12."),
        )
        assertEquals(
            "Was genau sich geändert hat, wurde bei dieser Änderung nicht festgehalten.",
            UndoCardTexts.note(res, CardBody.NoDetails),
        )
        assertEquals(
            "Die Datei wurde seitdem vielleicht geändert, von dir oder von einer anderen App. " +
                "Beim Rückgängigmachen prüft die App das zuerst.",
            UndoCardTexts.maybeChanged(res),
        )
    }
}
