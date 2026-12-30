package ng.tshia.tiggidytaggidy.shell.list

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.v2.createComposeRule
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.qualityVerdict
import ng.tshia.tiggidytaggidy.quality.Examined
import ng.tshia.tiggidytaggidy.shell.BarView
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.song.FileDetails
import ng.tshia.tiggidytaggidy.shell.song.QualityLine
import ng.tshia.tiggidytaggidy.shell.song.QualityView
import ng.tshia.tiggidytaggidy.shell.song.barSummary
import ng.tshia.tiggidytaggidy.shell.song.cannotChange
import ng.tshia.tiggidytaggidy.shell.song.spoken
import ng.tshia.tiggidytaggidy.shell.song.word
import ng.tshia.tiggidytaggidy.shell.words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The words follow the verdict everywhere (SPEC-standings 16, review fix F16): over the rows of the
 * table, the mark, the row's lead and tail, the summary, the legend's line, the dot's spoken text
 * and the quality card's sentence all say low quality, or all say damaged, or none says either.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class QualityWordsTest {
    @get:Rule val compose = createComposeRule()

    private enum class Kind {
        NONE,
        OPEN,
        LOW,
        DAMAGED,
    }

    private class Row(val name: String, val facts: FileFacts, val deep: DeepCheck, val kind: Kind)

    private val greenFlac = FileFacts(Codec.FLAC, 900u, 44_100u, 16u.toUByte(), 2u.toUByte())
    private val redMp3 = FileFacts(Codec.MP3, 96u, 44_100u, null, 2u.toUByte())
    private val greenOpus = FileFacts(Codec.OPUS, 160u, 48_000u, null, 2u.toUByte())
    private val redOpus = FileFacts(Codec.OPUS, 48u, 48_000u, null, 2u.toUByte())
    private val none = DeepCheck.NotChecked

    private fun damaged(places: UInt) = DeepCheck.Checked(null, places, false)

    /** The nine rows of table 16, the two damage rows also over a file whose metadata is red. */
    private val rows =
        listOf(
            Row("metadata red, not checked", redMp3, none, Kind.LOW),
            Row("metadata red, checked", redMp3, damaged(0u), Kind.LOW),
            Row("green, not checked", greenFlac, none, Kind.OPEN),
            Row("spectrum ends early", greenFlac, DeepCheck.Checked(16_100u, 0u, false), Kind.LOW),
            Row("one damaged place", greenFlac, damaged(1u), Kind.NONE),
            Row("nine damaged places", greenFlac, damaged(9u), Kind.NONE),
            Row("ten damaged places", greenFlac, damaged(10u), Kind.DAMAGED),
            Row("cannot be decoded", greenFlac, DeepCheck.Checked(null, 0u, true), Kind.DAMAGED),
            Row("opus, metadata green", greenOpus, none, Kind.NONE),
            Row("opus, metadata red", redOpus, none, Kind.LOW),
            Row("metadata red and ten damaged", redMp3, damaged(10u), Kind.DAMAGED),
            Row(
                "metadata red and cannot be decoded",
                redMp3,
                DeepCheck.Checked(null, 0u, true),
                Kind.DAMAGED,
            ),
        )

    private fun view(row: Row) =
        BarViews(
                examined = { _, _ ->
                    (row.deep as? DeepCheck.Checked)?.let { Examined.Done(it) } ?: Examined.NotYet
                },
            )
            .of(
                listOf(TestRows.complete(1, 100).copy(file = row.facts)),
                listOf(BarItem.QUALITY),
                SettingsSnapshot().coverQuality,
            )
            .single()
            .second

    private fun card(row: Row): QualityView {
        val verdict = qualityVerdict(row.facts, row.deep)
        return QualityView(
            light = verdict.light,
            line = QualityLine(row.facts.codec, null, null, null),
            reasons = verdict.reasons,
            details =
                FileDetails("audio/flac", row.facts.codec, null, null, null, null, 1L, 1L, ""),
            deepCheck = verdict.deepCheck,
            // A format the check cannot read says so; the headline must not turn low or damaged.
            cannotBeChecked = row.facts.codec == Codec.OPUS,
            awaitsMeasuring = row.kind == Kind.OPEN,
        )
    }

    private class Said(
        val tail: String?,
        val summary: String,
        val legend: String?,
        val spoken: String?,
        val card: String?,
        val headline: String,
    )

    private fun rowOf(view: BarView) =
        noteRow("Song", listOf(BarItem.COVER))
            .copy(
                marks = listOf(Mark(BarItem.COVER, MarkState.MISSING_FILLABLE)) + view.marks,
                gaps = listOf(BarItem.COVER) + view.gaps,
                meetsBar = false,
            )

    /** Every row's words, read in one composition (a rule takes one `setContent` per test). */
    private fun saidByRow(): Map<String, Said> {
        val said = mutableMapOf<String, Said>()
        compose.setContent {
            for (row in rows) {
                val view = view(row)
                val state = view.stateOf(BarItem.QUALITY)
                said[row.name] =
                    Said(
                        rowLine(rowOf(view)).tail?.text(),
                        barSummary(view.marks),
                        state?.let { stringResource(it.words) },
                        state?.let { stringResource(it.spoken) },
                        card(row).cannotChange()?.let { stringResource(it) },
                        card(row).word().lowercase(),
                    )
            }
        }
        compose.waitForIdle()
        return said
    }

    private fun say(low: String, damaged: String, open: String) {
        val said = saidByRow()
        for (row in rows) {
            val view = view(row)
            val here = said.getValue(row.name)
            val expectedState =
                when (row.kind) {
                    Kind.NONE -> MarkState.MET
                    Kind.OPEN -> MarkState.NOT_MEASURED
                    Kind.LOW -> MarkState.LOW_QUALITY
                    Kind.DAMAGED -> MarkState.DAMAGED
                }
            assertEquals(row.name, expectedState, view.stateOf(BarItem.QUALITY))
            val only =
                rowLine(
                    noteRow("Song")
                        .copy(marks = view.marks, gaps = view.gaps, meetsBar = view.meets),
                )
            when (row.kind) {
                Kind.NONE,
                Kind.OPEN -> {
                    assertNull(row.name, here.tail)
                    val lead = if (row.kind == Kind.NONE) RowLead.Meets else RowLead.NotMeasured
                    assertEquals(row.name, lead, only.lead)
                    if (row.kind == Kind.OPEN) {
                        for (text in
                            listOf(here.summary, here.legend, here.spoken, here.headline)) {
                            assertTrue("${row.name} says $open: $text", open in text.orEmpty())
                        }
                    }
                    for (text in listOf(here.summary, here.card.orEmpty(), here.headline)) {
                        assertFalse("${row.name}: $text", low in text || damaged in text)
                    }
                }
                Kind.LOW,
                Kind.DAMAGED -> {
                    val (mine, other) = if (row.kind == Kind.LOW) low to damaged else damaged to low
                    val lead = if (row.kind == Kind.LOW) RowLead.LowQuality else RowLead.Damaged
                    assertEquals(row.name, lead, only.lead)
                    val texts =
                        mapOf(
                            "tail" to here.tail,
                            "summary" to here.summary,
                            "legend" to here.legend,
                            "spoken" to here.spoken,
                            "card" to here.card,
                            "headline" to here.headline,
                        )
                    for ((where, text) in texts) {
                        assertTrue("${row.name} ${where} says $mine: $text", mine in text.orEmpty())
                        assertFalse(
                            "${row.name} ${where} does not say $other: $text",
                            other in text.orEmpty(),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun everyWordFollowsTheVerdictInEveryRowOfTheTable() {
        say("low", "damaged", "measured yet")
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun everyGermanWordFollowsTheVerdictInEveryRowOfTheTable() {
        say("niedrig", "beschädigt", "nicht gemessen")
    }
}
