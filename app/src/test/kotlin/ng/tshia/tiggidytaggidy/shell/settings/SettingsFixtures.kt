package ng.tshia.tiggidytaggidy.shell.settings

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.identify.KeyStanding
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.owner.PassState
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.status.JobDetail
import ng.tshia.tiggidytaggidy.shell.status.JobShown
import ng.tshia.tiggidytaggidy.shell.status.Known
import ng.tshia.tiggidytaggidy.shell.status.PhoneDetails
import ng.tshia.tiggidytaggidy.shell.status.StatusDetails
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource

private fun rows(condition: ModelCondition, vararg groups: ModelGroup) = groups.map {
    ModelRow(it, 85_000_000L, condition)
}

/** The lyrics' models, both in [condition]. */
internal fun lyricsModels(condition: ModelCondition) =
    rows(condition, ModelGroup.ALIGNER, ModelGroup.SEPARATION)

/** Settings with something in every section, as on the drawing (`docs/drawings/release9/`). */
internal fun everySetting() =
    SettingsState(
        bar = BarItem.entries.map { BarSwitch(it, it != BarItem.BPM) },
        grouping = Grouping.WEEK,
        coverQuality = CoverQuality.NICE,
        colours = ColourSource.ORIGINAL,
        colourBlock = ColourBlocks.VIOLET,
        workOnExisting = true,
        checkLyrics = false,
        interval = CheckInterval.HOUR_1,
        models = lyricsModels(ModelCondition.Ready),
        modelsConsented = true,
        modelBytes = 441_000_000L,
        modelsOnDisk = true,
        requirements =
            listOf(
                StepStatus(SetupStep.READ_MEDIA_AUDIO, true, Fix.AppSettings),
                StepStatus(SetupStep.BATTERY, false, Fix.AppSettings),
            ),
        undoSteps = 40,
        undoBytes = 216_000_000L,
        acoustId = AcoustIdView(KeyStanding.None),
        genreMood =
            ModelSection(
                rows = rows(ModelCondition.Ready, ModelGroup.MOOD, ModelGroup.GENRE),
                consented = true,
                bytes = 170_000_000L,
                onDisk = true,
            ),
        writeMode = WriteMode.MANUAL,
    )

/** What the app is doing: the service has a song in hand or not, a job runs or waits. */
internal fun doing(service: Boolean = false, run: Boolean = false) =
    StatusDetails(
        PhoneDetails(Known.Unknown, Known.Unknown, Known.Unknown, Known.Unknown, Known.Unknown),
        listOf(
            JobDetail(
                "job",
                Known.Value(if (run) JobShown.RUNNING else JobShown.ENQUEUED),
                Known.Value(emptyList()),
            ),
        ),
        Known.Value(service),
        Known.Unknown,
        Known.Unknown,
        Known.Unknown,
        Known.Unknown,
        PassState.NoneYet,
        Known.Unknown,
    )
