package ng.tshia.tiggidytaggidy.shell.list

import java.time.LocalDate
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus

/**
 * Marks written as the drawings' strings: `m` met, `x` missing and fillable, `g` missing and not
 * fillable, one letter per item of the bar in its order.
 */
internal fun marks(letters: String): List<Mark> = letters.mapIndexed { i, c ->
    Mark(
        BarItem.entries[i],
        when (c) {
            'm' -> MarkState.MET
            'x' -> MarkState.MISSING_FILLABLE
            else -> MarkState.MISSING_NOT_FILLABLE
        },
    )
}

internal fun row(
    id: Int,
    title: String,
    artist: String? = "Artist",
    letters: String = "mmmmmmmmmmm",
    lyrics: LyricsLine? = null,
    thumbnail: String? = null,
): SongRow {
    val marks = marks(letters)
    return SongRow(
        uri = TestRows.uri(id),
        title = title,
        artist = artist,
        thumbnail = thumbnail,
        marks = marks,
        meetsBar = marks.all { it.state == MarkState.MET },
        gaps = marks.filter { it.state != MarkState.MET }.map { it.item },
        lyrics = lyrics,
    )
}

/** The notice of an unmet [step] with the fix its step would have. */
internal fun notice(step: SetupStep, fix: Fix = Fix.AppSettings) = StepStatus(step, false, fix)

internal val emptyExisting = ExistingPart(true, ExistingSummary(0, 0, null), emptyList())

/**
 * The list of `Main.dc.html`: two groups of new songs, the progress card, existing songs folded.
 */
internal fun mainState() =
    ListState(
        notices = emptyList(),
        progress = ProgressCard("Teardrop", 1, 3, 4, 12),
        onlyMissing = false,
        newSongs =
            listOf(
                SongGroup(
                    GroupLabel.ThisWeek,
                    large = true,
                    rows =
                        listOf(
                            row(
                                1,
                                "Teardrop",
                                "Massive Attack",
                                "mmmmmmmggxm",
                                LyricsLine.WaitingForAlignment,
                            ),
                            row(
                                2,
                                "Blinding Lights",
                                "The Weeknd",
                                "mmmmmmmggmm",
                                thumbnail = "t2.webp",
                            ),
                            row(3, "Tilidin", "Capital Bra & Samra", "mmmmmggggmm"),
                        ),
                ),
                SongGroup(
                    GroupLabel.LastWeek,
                    listOf(
                        row(4, "Around the World", "Daft Punk", thumbnail = "t4.webp"),
                        row(
                            5,
                            "track07_final.mp3",
                            null,
                            "gggggggggxm",
                            LyricsLine.NothingFound(LocalDate.of(2026, 12, 9)),
                        ),
                    ),
                ),
            ),
        existing = ExistingPart(true, ExistingSummary(724, 310, BarItem.MOOD), emptyList()),
    )
