package ng.tshia.tiggidytaggidy.shell.setup

import ng.tshia.tiggidytaggidy.library.PermissionState
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.models.ModelGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequirementsTest {
    private fun facts(
        missing: Set<Requirement> = emptySet(),
        grapheneOs: Boolean = false,
        battery: Boolean = true,
        modelsReady: Boolean = true,
        consented: Boolean = false,
        genreMoodReady: Boolean = true,
        genreMoodConsented: Boolean = false,
    ) =
        SetupFacts(
            PermissionState(Requirement.entries.associateWith { it !in missing }, grapheneOs),
            battery,
            modelsReady,
            consented,
            441_000_000L,
            genreMoodReady = genreMoodReady,
            genreMoodConsented = genreMoodConsented,
            genreMoodBytes = 113_000_000L,
            genreMoodOnDisk = 5_000_000L,
            genreMoodFailure = "HTTP 503",
        )

    private fun byStep(statuses: List<StepStatus>) = statuses.associateBy { it.step }

    @Test
    fun everythingMetOnStockAndroidHasNineStepsWithoutTheNetworkStep() {
        val statuses = stepStatuses(facts().copy(modeChosen = true, barChosen = true))
        assertEquals(SetupStep.entries - SetupStep.NETWORK, statuses.map { it.step })
        assertTrue(statuses.all { it.met })
        assertEquals(emptyList<StepStatus>(), missingSteps(statuses))
    }

    @Test
    fun theNetworkStepAppliesOnGrapheneOsAndWhereThePermissionIsOff() {
        assertEquals(SetupStep.entries, stepStatuses(facts(grapheneOs = true)).map { it.step })
        val off = stepStatuses(facts(missing = setOf(Requirement.INTERNET)))
        assertEquals(SetupStep.entries, off.map { it.step })
        assertFalse(byStep(off).getValue(SetupStep.NETWORK).met)
        assertEquals(Fix.AppSettings, byStep(off).getValue(SetupStep.NETWORK).fix)
    }

    @Test
    fun eachMissingStepHasItsFix() {
        val all = Requirement.entries.toSet()
        val statuses =
            byStep(
                stepStatuses(
                    facts(
                        missing = all,
                        battery = false,
                        modelsReady = false,
                        genreMoodReady = false,
                    ),
                ),
            )
        assertEquals(
            Fix.RequestPermission(Requirement.READ_MEDIA_AUDIO.permission),
            statuses.getValue(SetupStep.READ_MEDIA_AUDIO).fix,
        )
        assertEquals(
            Fix.RequestPermission(Requirement.ACCESS_MEDIA_LOCATION.permission),
            statuses.getValue(SetupStep.ACCESS_MEDIA_LOCATION).fix,
        )
        assertEquals(Fix.ManageMediaSettings, statuses.getValue(SetupStep.MANAGE_MEDIA).fix)
        assertEquals(
            Fix.RequestPermission(Requirement.POST_NOTIFICATIONS.permission),
            statuses.getValue(SetupStep.POST_NOTIFICATIONS).fix,
        )
        assertEquals(Fix.AppSettings, statuses.getValue(SetupStep.BATTERY).fix)
        assertEquals(
            Fix.DownloadModels(441_000_000L, wifiOnly = true, consented = false),
            statuses.getValue(SetupStep.MODELS).fix,
        )
        assertEquals(
            Fix.DownloadModels(
                113_000_000L,
                wifiOnly = true,
                consented = false,
                onDisk = 5_000_000L,
                failure = "HTTP 503",
                group = ModelGroup.GENRE_MOOD,
            ),
            statuses.getValue(SetupStep.GENRE_MOOD_MODELS).fix,
        )
        assertTrue(statuses.values.none { it.met })
    }

    @Test
    fun theGenreMoodStepHasItsOwnConsentAndItsOwnReadiness() {
        val own =
            byStep(
                stepStatuses(
                    facts(modelsReady = true, genreMoodReady = false, genreMoodConsented = true),
                ),
            )
        assertTrue(own.getValue(SetupStep.MODELS).met)
        assertFalse(own.getValue(SetupStep.GENRE_MOOD_MODELS).met)
        assertTrue((own.getValue(SetupStep.GENRE_MOOD_MODELS).fix as Fix.DownloadModels).consented)
        assertFalse((own.getValue(SetupStep.MODELS).fix as Fix.DownloadModels).consented)

        val lyricsOnly =
            byStep(
                stepStatuses(
                    facts(modelsReady = false, consented = true, genreMoodReady = true),
                ),
            )
        assertFalse(lyricsOnly.getValue(SetupStep.MODELS).met)
        assertTrue(lyricsOnly.getValue(SetupStep.GENRE_MOOD_MODELS).met)
        val lyricsFix = lyricsOnly.getValue(SetupStep.MODELS).fix as Fix.DownloadModels
        assertEquals(ModelGroup.LYRICS, lyricsFix.group)
    }

    @Test
    fun theModelStepRemembersTheConsent() {
        val status =
            byStep(stepStatuses(facts(modelsReady = false, consented = true)))
                .getValue(SetupStep.MODELS)
        assertFalse(status.met)
        assertEquals(Fix.DownloadModels(441_000_000L, true, true), status.fix)
    }

    @Test
    fun afterTwoRefusalsARuntimePermissionOpensTheAppsSettings() {
        val missing = setOf(Requirement.READ_MEDIA_AUDIO, Requirement.MANAGE_MEDIA)
        fun fix(refusals: Int) = byStep(stepStatuses(facts(missing = missing)) { refusals })
        assertEquals(
            Fix.RequestPermission(Requirement.READ_MEDIA_AUDIO.permission),
            fix(1).getValue(SetupStep.READ_MEDIA_AUDIO).fix,
        )
        assertEquals(Fix.AppSettings, fix(2).getValue(SetupStep.READ_MEDIA_AUDIO).fix)
        assertEquals(Fix.ManageMediaSettings, fix(5).getValue(SetupStep.MANAGE_MEDIA).fix)
    }

    @Test
    fun theStepsAreInTheSpecsOrder() {
        assertEquals(
            listOf(
                SetupStep.READ_MEDIA_AUDIO,
                SetupStep.ACCESS_MEDIA_LOCATION,
                SetupStep.WRITE_MODE,
                SetupStep.BAR,
                SetupStep.MANAGE_MEDIA,
                SetupStep.POST_NOTIFICATIONS,
                SetupStep.NETWORK,
                SetupStep.BATTERY,
                SetupStep.MODELS,
                SetupStep.GENRE_MOOD_MODELS,
            ),
            SetupStep.entries,
        )
    }

    @Test
    fun theModeStepIsMetOnlyWhenAChoiceIsStoredHasItsOwnFixAndNeverMakesANotice() {
        val open = stepStatuses(facts()).first { it.step == SetupStep.WRITE_MODE }
        assertFalse(open.met)
        assertEquals(Fix.ChooseMode, open.fix)
        val chosen =
            stepStatuses(facts().copy(modeChosen = true)).first { it.step == SetupStep.WRITE_MODE }
        assertTrue(chosen.met)
        assertTrue(missingSteps(stepStatuses(facts())).none { it.step == SetupStep.WRITE_MODE })
    }

    @Test
    fun theModeStepIsThirdInTheOrder() {
        assertEquals(
            listOf(
                SetupStep.READ_MEDIA_AUDIO,
                SetupStep.ACCESS_MEDIA_LOCATION,
                SetupStep.WRITE_MODE,
            ),
            SetupStep.entries.take(3),
        )
    }
}
