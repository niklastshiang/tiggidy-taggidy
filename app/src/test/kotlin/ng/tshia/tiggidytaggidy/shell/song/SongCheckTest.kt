package ng.tshia.tiggidytaggidy.shell.song

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import java.util.Locale
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.core.Reason
import ng.tshia.tiggidytaggidy.shell.parts.MEASURING_MARK
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the song view says about the deep check: the findings, and their words in both languages.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SongCheckTest {
    @get:Rule val compose = createComposeRule()

    private fun view(
        deep: DeepCheck,
        reasons: List<Reason> = emptyList(),
        cannot: Boolean = false,
    ) =
        songState(teardrop())
            .quality
            .copy(deepCheck = deep, reasons = reasons, cannotBeChecked = cannot)

    /** The card of a green file nobody listened to yet, as the builder makes it. */
    private val open: QualityView
        get() = view(DeepCheck.NotChecked).copy(awaitsMeasuring = true)

    private val red = DeepCheck.Checked(16_100u, 0u, false)
    private val redReason = Reason.LowCutoff(16_100u, 128u)
    private val yellow = DeepCheck.Checked(18_600u, 0u, false)
    private val yellowReason = Reason.LowCutoff(18_600u, 192u)

    @Test
    fun theKilohertzHaveOneDecimalInTheLocalesSeparator() {
        assertEquals("16.1", formatCutoffKilohertz(16_100, Locale.US))
        assertEquals("16,1", formatCutoffKilohertz(16_100, Locale.GERMANY))
        assertEquals("19.0", formatCutoffKilohertz(19_000, Locale.US))
        assertEquals("17.3", formatCutoffKilohertz(17_250, Locale.US))
    }

    @Test
    fun everyStateOfTheCheckHasItsFindings() {
        assertEquals(listOf(CheckFinding.NotYet), view(DeepCheck.NotChecked).checkFindings())
        assertEquals(
            listOf(CheckFinding.CannotBeChecked),
            view(DeepCheck.NotChecked, cannot = true).checkFindings(),
        )
        assertEquals(
            listOf(CheckFinding.Cutoff(16_100, 128)),
            view(red, listOf(redReason)).checkFindings(),
        )
        assertEquals(
            listOf(CheckFinding.Cutoff(18_600, 192)),
            view(yellow, listOf(yellowReason)).checkFindings(),
        )
        assertEquals(
            listOf(CheckFinding.Damaged(3)),
            view(DeepCheck.Checked(21_000u, 3u, false), listOf(Reason.Damaged(3u))).checkFindings(),
        )
        assertEquals(
            listOf(CheckFinding.Unreadable),
            view(DeepCheck.Checked(null, 0u, true), listOf(Reason.Unreadable)).checkFindings(),
        )
        assertEquals(
            listOf(CheckFinding.NoneFound),
            view(DeepCheck.Checked(21_000u, 0u, false)).checkFindings(),
        )
        assertEquals(
            listOf(CheckFinding.NoneFoundUnmeasured),
            view(DeepCheck.Checked(null, 0u, false)).checkFindings(),
        )
    }

    @Test
    fun aVorbisFileWithoutACutoffIsNotSaidToBeUnmeasured() {
        val vorbis = view(DeepCheck.Checked(null, 0u, false))
        val shown = vorbis.copy(details = vorbis.details.copy(codec = Codec.VORBIS))
        assertEquals(listOf(CheckFinding.NoneFound), shown.checkFindings())
    }

    @Test
    fun aCutoffAndADamageAreTwoFindingsInTheCoresOrder() {
        val both = DeepCheck.Checked(16_100u, 2u, false)
        assertEquals(
            listOf(CheckFinding.Cutoff(16_100, 128), CheckFinding.Damaged(2)),
            view(both, listOf(redReason, Reason.Damaged(2u))).checkFindings(),
        )
    }

    private fun says(view: QualityView, vararg lines: String) {
        compose.setContent { TiggidyTheme { QualityCard(view) } }
        for (line in lines) compose.onNodeWithText(line).assertExists()
    }

    private val cannotChange =
        "Sound quality is low. The app cannot change that; only a better file can."
    private val damagedCannotChange =
        "The file is damaged. The app cannot repair it; only another copy can."

    /** How many lines of the card say each of [texts]. */
    private fun lineCounts(view: QualityView, vararg texts: String): List<Int> {
        compose.setContent { TiggidyTheme { QualityCard(view) } }
        return texts.map { compose.onAllNodesWithText(it).fetchSemanticsNodes().size }
    }

    private fun lineCount(view: QualityView, text: String): Int = lineCounts(view, text).single()

    @Test
    fun aRedLightSaysTheAppCannotChangeIt() {
        // SPEC-standings 17: for a red light of the file's facts, and for a red cutoff.
        val facts =
            view(DeepCheck.NotChecked, listOf(Reason.LowBitrate(96u))).copy(light = Light.RED)
        assertEquals(listOf(1, 0), lineCounts(facts, cannotChange, damagedCannotChange))
    }

    @Test
    fun aRedCutoffSaysTheSame() {
        val cutoff = view(red, listOf(redReason)).copy(light = Light.RED)
        assertEquals(1, lineCount(cutoff, cannotChange))
    }

    @Test
    fun tenDamagedPlacesAndAFileThatCannotBeReadSayTheFileIsDamaged() {
        val ten =
            view(DeepCheck.Checked(null, 10u, false), listOf(Reason.Damaged(10u)))
                .copy(light = Light.RED)
        // One sentence for the verdict: the count does not say it a second time.
        assertEquals(emptyList<CheckFinding>(), ten.checkFindings())
        assertEquals(
            listOf(1, 0, 0),
            lineCounts(
                ten,
                damagedCannotChange,
                "Damaged: 10 places could not be read.",
                cannotChange,
            ),
        )
    }

    @Test
    fun anUnreadableFileSaysTheFileIsDamaged() {
        val unreadable =
            view(DeepCheck.Checked(null, 0u, true), listOf(Reason.Unreadable))
                .copy(light = Light.RED)
        // ... and says no second sentence for the same verdict, nor "none found" (it is not true).
        assertEquals(emptyList<CheckFinding>(), unreadable.checkFindings())
        assertEquals(
            listOf(1, 0),
            lineCounts(unreadable, damagedCannotChange, "The file cannot be read."),
        )
    }

    @Test
    fun aDamageThatIsNotRedKeepsItsCountAndAFileThatIsNotRedKeepsItsFinding() {
        val few =
            view(DeepCheck.Checked(21_000u, 3u, false), listOf(Reason.Damaged(3u)))
                .copy(light = Light.YELLOW)
        assertEquals(listOf(CheckFinding.Damaged(3)), few.checkFindings())
    }

    @Test
    fun aGreenOrYellowLightSaysNothingOfTheKind() {
        val yellowCard = view(yellow, listOf(yellowReason)).copy(light = Light.YELLOW)
        assertEquals(listOf(0, 0), lineCounts(yellowCard, cannotChange, damagedCannotChange))
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanLinesAreInGerman() {
        val facts =
            view(DeepCheck.NotChecked, listOf(Reason.LowBitrate(96u))).copy(light = Light.RED)
        assertEquals(
            1,
            lineCount(
                facts,
                "Die Klangqualität ist niedrig. Das kann die App nicht ändern; nur eine bessere Datei hilft.",
            ),
        )
    }

    @Test
    fun everyLineIsSaidInEnglish() {
        says(
            view(red, listOf(redReason)),
            "The spectrum ends at 16.1 kHz, typical of an MP3 at 128 kbps.",
        )
    }

    @Test
    fun theYellowCutoffIsSaidInEnglish() {
        says(
            view(yellow, listOf(yellowReason)),
            "The spectrum ends at 18.6 kHz; it may come from an MP3 at 192 kbps.",
        )
    }

    @Test
    fun damageIsCountedInEnglish() {
        says(
            view(DeepCheck.Checked(21_000u, 3u, false), listOf(Reason.Damaged(3u))),
            "Damaged: 3 places could not be read.",
        )
    }

    @Test
    fun oneDamagedPlaceIsSingular() {
        says(
            view(DeepCheck.Checked(21_000u, 1u, false), listOf(Reason.Damaged(1u))),
            "Damaged: 1 place could not be read.",
        )
    }

    @Test
    fun anUnreadableFileIsSaidInEnglish() {
        says(
            view(DeepCheck.Checked(null, 0u, true), listOf(Reason.Unreadable)),
            "The file cannot be read.",
        )
    }

    @Test
    fun theOtherStatesAreSaidInEnglish() {
        says(
            view(DeepCheck.Checked(21_000u, 0u, false)),
            "Damage and fake quality: none found.",
        )
    }

    @Test
    fun noMeasurementIsSaidInEnglish() {
        says(
            view(DeepCheck.Checked(null, 0u, false)),
            "Damage and fake quality: none found; the spectrum could not be measured.",
        )
    }

    @Test
    fun notCheckedYetIsSaidInEnglish() {
        says(
            view(DeepCheck.NotChecked),
            "Damage and fake quality: not checked yet (happens at the charger).",
        )
    }

    @Test
    fun aFileThatIsNotMeasuredYetHasNoLightsWordAndTheHourglass() {
        // SPEC-song-status 7: the word of the metadata's light would be a verdict.
        assertEquals(listOf(CheckFinding.AtTheCharger), open.checkFindings())
        says(
            open,
            "Not measured yet",
            "FLAC 16 bit / 44.1 kHz",
            "Happens as soon as the phone is charging.",
        )
        compose.onAllNodesWithText("Top").assertCountEquals(0)
        compose.onNodeWithTag(MEASURING_MARK, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aFormatThatCannotBeCheckedIsSaidInEnglish() {
        says(
            view(DeepCheck.NotChecked, cannot = true),
            "Damage and fake quality: cannot be checked for this format.",
        )
        compose
            .onAllNodesWithText(
                "Damage and fake quality: not checked yet (happens at the charger).",
            )
            .assertCountEquals(0)
    }

    @Test
    fun aCutoffAndADamageAreShownOnTheirOwnLines() {
        says(
            view(DeepCheck.Checked(16_100u, 2u, false), listOf(redReason, Reason.Damaged(2u))),
            "The spectrum ends at 16.1 kHz, typical of an MP3 at 128 kbps.",
            "Damaged: 2 places could not be read.",
        )
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theLinesAreInGerman() {
        val states =
            listOf(
                view(red, listOf(redReason)) to
                    "Das Spektrum endet bei 16,1 kHz, typisch für eine MP3 mit 128 kbit/s.",
                view(yellow, listOf(yellowReason)) to
                    "Das Spektrum endet bei 18,6 kHz; vielleicht stammt es von einer MP3 mit 192 kbit/s.",
                view(DeepCheck.Checked(21_000u, 3u, false), listOf(Reason.Damaged(3u))) to
                    "Beschädigt: 3 Stellen ließen sich nicht lesen.",
                view(DeepCheck.Checked(21_000u, 1u, false), listOf(Reason.Damaged(1u))) to
                    "Beschädigt: 1 Stelle ließ sich nicht lesen.",
                view(DeepCheck.Checked(null, 0u, true), listOf(Reason.Unreadable)) to
                    "Die Datei lässt sich nicht lesen.",
                view(DeepCheck.Checked(21_000u, 0u, false)) to
                    "Beschädigung und Fake-Qualität: nichts gefunden.",
                view(DeepCheck.Checked(null, 0u, false)) to
                    "Beschädigung und Fake-Qualität: nichts gefunden; das Spektrum ließ sich nicht messen.",
                view(DeepCheck.NotChecked) to
                    "Beschädigung und Fake-Qualität: noch nicht geprüft (passiert am Ladegerät).",
                view(DeepCheck.NotChecked, cannot = true) to
                    "Beschädigung und Fake-Qualität: für dieses Format nicht prüfbar.",
            )
        var shown by mutableStateOf(states.first().first)
        compose.setContent { TiggidyTheme { QualityCard(shown) } }
        for ((state, line) in states) {
            shown = state
            compose.onNodeWithText(line).assertExists()
        }
    }
}
