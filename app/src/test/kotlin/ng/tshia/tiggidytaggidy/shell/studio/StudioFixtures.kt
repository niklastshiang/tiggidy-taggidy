package ng.tshia.tiggidytaggidy.shell.studio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.library.RunReason
import ng.tshia.tiggidytaggidy.pipeline.StepState
import ng.tshia.tiggidytaggidy.pipeline.WorkStep
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.list.ProgressCard
import ng.tshia.tiggidytaggidy.shell.list.ThumbnailLoader
import ng.tshia.tiggidytaggidy.shell.parts.CardBody
import ng.tshia.tiggidytaggidy.shell.status.StatusCardState

internal fun studioSong(id: Int, title: String = "Song $id") =
    StudioSong(TestRows.uri(id), title, "Artist $id")

internal val someRecent =
    StudioRecent(
        listOf(
            StudioEnded(studioSong(7), StudioResult.Changed(CardBody.NoDetails)),
            StudioEnded(studioSong(8), StudioResult.Unchanged),
            StudioEnded(studioSong(9), StudioResult.Suggested),
        ),
        justNow = true,
    )

internal fun workingOn(steps: Map<WorkStep, StepState>) =
    StudioState(
        StudioWork(SongNow(studioSong(1), steps), listOf(studioSong(2), studioSong(3)), more = 12),
        someRecent,
    )

internal fun noTaps() = StudioTaps({}, {}, {}, {}, {}, {}, {})

private val everyStep: List<@Composable () -> Unit> =
    StepState.entries.map { state ->
        @Composable {
            Page(
                StudioCard(
                    StatusCardState.Working(7, 740, RunReason.entries.associateWith { 148 }),
                    null,
                ),
                workingOn(WorkStep.entries.associateWith { state }),
            )
        }
    }

private val everyWait: List<@Composable () -> Unit> =
    listOf(
        {
            val network = StatusCardState.WaitingForNetwork(1)
            Page(
                StudioCard(StatusCardState.WaitingForCharger(729, alsoNetwork = true), null),
                StudioState(StudioWork(), someRecent.copy(justNow = false, network = network)),
            )
        },
        {
            // After a run of the owner's: the lookups go on without the charger.
            val network = StatusCardState.WaitingForNetwork(9)
            val charger = StatusCardState.WaitingForCharger(720, false, lookupsGoOn = true)
            Page(
                StudioCard(charger, null),
                StudioState(StudioWork(), someRecent.copy(network = network)),
            )
        },
        {
            val offline = StatusCardState.WaitingForNetwork(729, offline = true)
            Page(StudioCard(offline, null), null)
        },
        {
            Page(
                StudioCard(StatusCardState.Timing, ProgressCard("Song", 2, 5, 1, 4)),
                workingOn(emptyMap()),
            )
        },
    )

/** The view with every text it has: each step in each state, both waits, the service. */
internal val studioPages: List<@Composable () -> Unit> = everyStep + everyWait

@Composable
private fun Page(card: StudioCard, studio: StudioState?) {
    // The sides of the sheet.
    Column(Modifier.padding(horizontal = 20.dp)) {
        StudioBody(card, studio, ThumbnailLoader { null }, noTaps())
    }
}
