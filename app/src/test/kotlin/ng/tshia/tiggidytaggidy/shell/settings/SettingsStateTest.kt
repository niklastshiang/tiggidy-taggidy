package ng.tshia.tiggidytaggidy.shell.settings

import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.models.FileState
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.models.ModelFile
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsStateTest {
    private val manifest = Manifest.PINNED
    private val files = manifest.files.associate { it.name to it }
    private val aligner = files.getValue("mms.onnx").size + files.getValue("mms_vocab.json").size
    private val separation = files.getValue("htdemucs.onnx").size

    private fun input(
        states: Map<String, FileState> = emptyMap(),
        consented: Boolean = false,
        settings: SettingsSnapshot = SettingsSnapshot(),
        steps: List<StepStatus> = emptyList(),
        manifest: Manifest = this.manifest,
    ) = SettingsInput(settings, CheckInterval.HOUR_1, states, consented, manifest, steps)

    private val allReady = manifest.files.associate { it.name to FileState.Ready }

    @Test
    fun everyItemOfTheBarHasASwitchInTheBarsOrder() {
        val settings = SettingsSnapshot(barItems = BarItem.entries - BarItem.BPM - BarItem.MOOD)
        val state = buildSettingsState(input(settings = settings))
        assertEquals(BarItem.entries, state.bar.map { it.item })
        assertEquals(
            listOf(BarItem.MOOD, BarItem.BPM),
            state.bar.filter { !it.on }.map { it.item },
        )
    }

    @Test
    fun theOtherSettingsAreCarriedOver() {
        val settings =
            SettingsSnapshot(
                grouping = Grouping.MONTH,
                coverQuality = CoverQuality.SHARP,
                workOnExisting = false,
                checkLyrics = true,
                colours = ColourSource.OWN,
                colourBlock = 3,
            )
        val state = buildSettingsState(input(settings = settings))
        assertEquals(Grouping.MONTH, state.grouping)
        assertEquals(CoverQuality.SHARP, state.coverQuality)
        assertEquals(ColourSource.OWN, state.colours)
        assertEquals(3, state.colourBlock)
        assertEquals(false, state.workOnExisting)
        assertEquals(true, state.checkLyrics)
        assertEquals(false, buildSettingsState(input()).checkLyrics)
        assertEquals(CheckInterval.HOUR_1, state.interval)
        assertEquals(manifest.totalSize, state.modelBytes)
    }

    @Test
    fun theTwoModelsAreListedWithTheirSizes() {
        val models = buildSettingsState(input()).models
        assertEquals(listOf(ModelGroup.ALIGNER, ModelGroup.SEPARATION), models.map { it.group })
        assertEquals(listOf(aligner, separation), models.map { it.bytes })
    }

    @Test
    fun noFilesAreMissingUntilTheUserAgrees() {
        assertEquals(
            listOf(ModelCondition.Missing, ModelCondition.Missing),
            buildSettingsState(input()).models.map { it.condition },
        )
        val agreed = buildSettingsState(input(consented = true))
        assertEquals(
            listOf(ModelCondition.Waiting, ModelCondition.Waiting),
            agreed.models.map { it.condition },
        )
        assertEquals(true, agreed.modelsConsented)
    }

    @Test
    fun aModelIsReadyWhenAllItsFilesAre() {
        val state =
            buildSettingsState(
                input(
                    states =
                        mapOf(
                            "mms.onnx" to FileState.Ready,
                            "mms_vocab.json" to FileState.Ready,
                            "htdemucs.onnx" to FileState.Missing,
                        ),
                ),
            )
        assertEquals(
            listOf(ModelCondition.Ready, ModelCondition.Missing),
            state.models.map { it.condition },
        )
        assertEquals(
            listOf(ModelCondition.Ready, ModelCondition.Ready),
            buildSettingsState(input(states = allReady)).models.map { it.condition },
        )
    }

    @Test
    fun bytesOnTheDiskMakeAModelPartial() {
        val state =
            buildSettingsState(
                input(
                    states =
                        mapOf(
                            "mms.onnx" to FileState.Partial(1_000),
                            "mms_vocab.json" to FileState.Ready,
                            "htdemucs.onnx" to FileState.Partial(5),
                        ),
                    consented = true,
                ),
            )
        val vocab = files.getValue("mms_vocab.json").size
        assertEquals(
            listOf(
                ModelCondition.Partial(1_000 + vocab, aligner),
                ModelCondition.Partial(5, separation),
            ),
            state.models.map { it.condition },
        )
    }

    @Test
    fun aFailureBeatsEverythingElse() {
        val state =
            buildSettingsState(
                input(
                    states =
                        mapOf(
                            "mms.onnx" to FileState.Failed("hash mismatch"),
                            "mms_vocab.json" to FileState.Ready,
                            "htdemucs.onnx" to FileState.Ready,
                        ),
                ),
            )
        assertEquals(
            listOf(ModelCondition.Failed("hash mismatch"), ModelCondition.Ready),
            state.models.map { it.condition },
        )
    }

    @Test
    fun aManifestWithoutAGroupLeavesItOut() {
        val only = Manifest("x", listOf(ModelFile("mms.onnx", 10, "h")))
        val models = buildSettingsState(input(manifest = only)).models
        assertEquals(listOf(ModelGroup.ALIGNER), models.map { it.group })
        assertEquals(10L, models.single().bytes)
    }

    @Test
    fun theRequirementsLeaveOutTheModelsStep() {
        val steps =
            listOf(
                StepStatus(SetupStep.READ_MEDIA_AUDIO, true, Fix.AppSettings),
                StepStatus(SetupStep.BATTERY, false, Fix.AppSettings),
                StepStatus(SetupStep.MODELS, false, Fix.DownloadModels(1, true, false)),
            )
        val state = buildSettingsState(input(steps = steps))
        assertEquals(
            listOf(SetupStep.READ_MEDIA_AUDIO, SetupStep.BATTERY),
            state.requirements.map { it.step },
        )
    }

    @Test
    fun modelsAreOnDiskWhenAFileIsReadyOrPartial() {
        assertEquals(false, buildSettingsState(input()).modelsOnDisk)
        assertEquals(
            false,
            buildSettingsState(input(states = mapOf("mms.onnx" to FileState.Failed("x"))))
                .modelsOnDisk,
        )
        assertEquals(
            true,
            buildSettingsState(input(states = mapOf("htdemucs.onnx" to FileState.Partial(5))))
                .modelsOnDisk,
        )
        assertEquals(true, buildSettingsState(input(states = allReady)).modelsOnDisk)
    }
}
