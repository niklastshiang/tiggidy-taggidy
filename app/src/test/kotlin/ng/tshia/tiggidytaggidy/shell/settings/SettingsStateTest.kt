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
    private val separation = files.getValue("htd_16k.onnx").size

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
                coverQuality = CoverQuality.HUGE,
                workOnExisting = false,
                checkLyrics = true,
                colours = ColourSource.OWN,
                colourBlock = 3,
            )
        val state = buildSettingsState(input(settings = settings))
        assertEquals(Grouping.MONTH, state.grouping)
        assertEquals(CoverQuality.HUGE, state.coverQuality)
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
    fun htd16kIsInTheSeparationRow() {
        val state =
            buildSettingsState(input(states = mapOf("htd_16k.onnx" to FileState.Partial(7))))
        val row = state.models.single { it.group == ModelGroup.SEPARATION }
        assertEquals(26_146_702L, row.bytes)
        assertEquals(ModelCondition.Partial(7, 26_146_702L), row.condition)
    }

    @Test
    fun theSeparationRowCountsItsFileAlone() {
        // After an update: the aligner is there, the new separator is on its way.
        val models =
            buildSettingsState(
                    input(
                        states = allReady + ("htd_16k.onnx" to FileState.Partial(5_000_000)),
                        consented = true,
                    ),
                )
                .models
        assertEquals(
            listOf(ModelCondition.Ready, ModelCondition.Partial(5_000_000, 26_146_702L)),
            models.map { it.condition },
        )
    }

    @Test
    fun syncedLyricsOffTheRowReadsNotDownloadedAndOffersDownload() {
        val off = SettingsSnapshot(barItems = BarItem.entries - BarItem.SYNCED_LYRICS)
        fun row(state: FileState): ModelCondition =
            buildSettingsState(
                    input(allReady + ("htd_16k.onnx" to state), consented = true, settings = off),
                )
                .models
                .single { it.group == ModelGroup.SEPARATION }
                .condition
        // Missing is "Not downloaded" with the button Download, not "Waiting".
        assertEquals(ModelCondition.Missing, row(FileState.Missing))
        // What is there, half there or failed reads as before.
        assertEquals(ModelCondition.Ready, row(FileState.Ready))
        assertEquals(ModelCondition.Partial(5, separation), row(FileState.Partial(5)))
        assertEquals(ModelCondition.Failed("HTTP 503"), row(FileState.Failed("HTTP 503")))
        // Only the lyrics' models: genre and mood wait as before.
        val genreMood =
            buildSettingsState(input(settings = off).copy(genreMoodConsented = true)).genreMood
        assertEquals(setOf(ModelCondition.Waiting), genreMood.rows.map { it.condition }.toSet())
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
                            "htd_16k.onnx" to FileState.Missing,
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
                            "htd_16k.onnx" to FileState.Partial(5),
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
                            "htd_16k.onnx" to FileState.Ready,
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

    private val genreMood = Manifest.GENRE_MOOD
    private val effnet = genreMood.files.first { it.name.startsWith("discogs-effnet") }
    private val head = genreMood.files.first { it.name.startsWith("mtg_jamendo") }
    private val maest = genreMood.files.first { it.name.startsWith("discogs-maest") }
    private val mood = effnet.size + head.size

    private fun genreMoodInput(
        states: Map<String, FileState> = emptyMap(),
        consented: Boolean = false,
    ) =
        SettingsInput(
            SettingsSnapshot(),
            CheckInterval.HOUR_1,
            emptyMap(),
            false,
            manifest,
            emptyList(),
            genreMoodFiles = states,
            genreMoodConsented = consented,
        )

    @Test
    fun theGenreMoodSectionListsTheMoodModelsAndMaestWithTheirSizes() {
        val section = buildSettingsState(genreMoodInput()).genreMood
        assertEquals(listOf(ModelGroup.MOOD, ModelGroup.GENRE), section.rows.map { it.group })
        assertEquals(listOf(mood, maest.size), section.rows.map { it.bytes })
        assertEquals(genreMood.totalSize, section.bytes)
        assertEquals(false, section.consented)
        assertEquals(false, section.onDisk)
        assertEquals(
            listOf(ModelCondition.Missing, ModelCondition.Missing),
            section.rows.map { it.condition },
        )
    }

    @Test
    fun theGenreMoodSectionHasItsOwnConsentAndConditions() {
        val agreed = buildSettingsState(genreMoodInput(consented = true)).genreMood
        assertEquals(true, agreed.consented)
        assertEquals(
            listOf(ModelCondition.Waiting, ModelCondition.Waiting),
            agreed.rows.map { it.condition },
        )
        // the lyrics' consent is not the genre-and-mood consent, and the other way round
        val lyricsOnly = buildSettingsState(input(consented = true))
        assertEquals(false, lyricsOnly.genreMood.consented)
        assertEquals(true, lyricsOnly.modelsConsented)
        val genreMoodOnly = buildSettingsState(genreMoodInput(consented = true))
        assertEquals(false, genreMoodOnly.modelsConsented)
        assertEquals(
            listOf(ModelCondition.Missing, ModelCondition.Missing),
            genreMoodOnly.models.map { it.condition },
        )
    }

    @Test
    fun theGenreMoodRowsAreReadyPartialOrFailedByTheirFiles() {
        val state =
            buildSettingsState(
                genreMoodInput(
                    mapOf(
                        effnet.name to FileState.Ready,
                        head.name to FileState.Ready,
                        maest.name to FileState.Partial(40_000_000),
                    ),
                    consented = true,
                ),
            )
        assertEquals(
            listOf(ModelCondition.Ready, ModelCondition.Partial(40_000_000, maest.size)),
            state.genreMood.rows.map { it.condition },
        )
        assertEquals(true, state.genreMood.onDisk)

        val failed =
            buildSettingsState(
                genreMoodInput(
                    mapOf(
                        effnet.name to FileState.Partial(10),
                        maest.name to FileState.Failed("HTTP 503"),
                    ),
                ),
            )
        assertEquals(
            listOf(ModelCondition.Partial(10, mood), ModelCondition.Failed("HTTP 503")),
            failed.genreMood.rows.map { it.condition },
        )
    }

    @Test
    fun theGenreMoodFilesDoNotTouchTheLyricsRowsOrTheirDeleteButton() {
        val state =
            buildSettingsState(
                genreMoodInput(genreMood.files.associate { it.name to FileState.Ready }),
            )
        assertEquals(false, state.modelsOnDisk)
        assertEquals(
            listOf(ModelGroup.ALIGNER, ModelGroup.SEPARATION),
            state.models.map { it.group },
        )
        assertEquals(
            listOf(ModelCondition.Ready, ModelCondition.Ready),
            state.genreMood.rows.map { it.condition },
        )
        assertEquals(true, state.genreMood.onDisk)
    }

    @Test
    fun theRequirementsLeaveOutTheModelsStep() {
        val steps =
            listOf(
                StepStatus(SetupStep.READ_MEDIA_AUDIO, true, Fix.AppSettings),
                StepStatus(SetupStep.BATTERY, false, Fix.AppSettings),
                StepStatus(SetupStep.MODELS, false, Fix.DownloadModels(1, true, false)),
                StepStatus(
                    SetupStep.GENRE_MOOD_MODELS,
                    false,
                    Fix.DownloadModels(
                        1,
                        true,
                        false,
                        group = ng.tshia.tiggidytaggidy.models.ModelGroup.GENRE_MOOD,
                    ),
                ),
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
            buildSettingsState(input(states = mapOf("htd_16k.onnx" to FileState.Partial(5))))
                .modelsOnDisk,
        )
        assertEquals(true, buildSettingsState(input(states = allReady)).modelsOnDisk)
    }

    @Test
    fun theStateCarriesTheModeAndTheRequirementsLeaveTheModeStepOut() {
        val input =
            SettingsInput(
                SettingsSnapshot(writeMode = ng.tshia.tiggidytaggidy.library.WriteMode.MANUAL),
                CheckInterval.HOUR_1,
                emptyMap(),
                false,
                Manifest.PINNED,
                listOf(
                    StepStatus(SetupStep.READ_MEDIA_AUDIO, true, Fix.AppSettings),
                    StepStatus(SetupStep.WRITE_MODE, false, Fix.ChooseMode),
                ),
            )
        val state = buildSettingsState(input)
        assertEquals(ng.tshia.tiggidytaggidy.library.WriteMode.MANUAL, state.writeMode)
        assertEquals(listOf(SetupStep.READ_MEDIA_AUDIO), state.requirements.map { it.step })
    }

    @Test
    fun theRequirementsLeaveTheBarStepOut() {
        val input =
            SettingsInput(
                SettingsSnapshot(),
                CheckInterval.HOUR_1,
                emptyMap(),
                false,
                Manifest.PINNED,
                listOf(
                    StepStatus(SetupStep.READ_MEDIA_AUDIO, true, Fix.AppSettings),
                    StepStatus(SetupStep.BAR, false, Fix.ChooseBar),
                ),
            )
        assertEquals(
            listOf(SetupStep.READ_MEDIA_AUDIO),
            buildSettingsState(input).requirements.map { it.step },
        )
    }

    @Test
    fun coverQualityDisabledWhenImproveOff() {
        // SPEC-says-what-it-does 21: the minimum size is asked only while covers are improved.
        assertEquals(true, buildSettingsState(input()).coverQualityEnabled)
        val off = buildSettingsState(input(settings = SettingsSnapshot(coverImprove = false)))
        assertEquals(false, off.coverQualityEnabled)
        assertEquals(false, off.coverImprove)
        assertEquals(true, off.coverFill)
    }

    @Test
    fun theCoverRowOfTheBarIsTheFillSwitch() {
        val fillOff =
            buildSettingsState(
                input(settings = SettingsSnapshot(coverFill = false, coverImprove = true)),
            )
        assertEquals(false, fillOff.bar.single { it.item == BarItem.COVER }.on)
        val improveOff =
            buildSettingsState(
                input(settings = SettingsSnapshot(coverFill = true, coverImprove = false)),
            )
        assertEquals(true, improveOff.bar.single { it.item == BarItem.COVER }.on)
        assertEquals(true, improveOff.coverFill)
        assertEquals(false, improveOff.coverImprove)
    }

    @Test
    fun legendMatchesIsFilled() {
        // The legend says: bold is what the app fills when it is empty (SPEC-says-what-it-does 14).
        assertEquals(
            setOf(
                BarItem.TITLE,
                BarItem.ARTIST,
                BarItem.ALBUM,
                BarItem.YEAR,
                BarItem.TRACK_NUMBER,
                BarItem.COVER,
                BarItem.BPM,
                BarItem.ALBUM_ARTIST,
                BarItem.DISC_NUMBER,
                BarItem.LOUDNESS,
            ),
            BarItem.entries.filter { it.isFilled }.toSet(),
        )
    }
}
