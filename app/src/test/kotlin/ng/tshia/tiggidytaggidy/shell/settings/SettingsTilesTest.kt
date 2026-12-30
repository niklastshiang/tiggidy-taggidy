package ng.tshia.tiggidytaggidy.shell.settings

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.identify.KeyProblem
import ng.tshia.tiggidytaggidy.identify.KeyStanding
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.Place
import ng.tshia.tiggidytaggidy.shell.status.StatusDetails
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The tiles of the settings and the line each has (SPEC-settings-tiles 1, 2). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SettingsTilesTest {
    @get:Rule val compose = createComposeRule()

    private val opened = mutableListOf<SettingsPlace>()
    private val places = mutableListOf<Place>()

    private val names =
        listOf(
            "Your bar",
            "Cover",
            "Lyrics",
            "Work",
            "Folders",
            "Genre, mood",
            "AcoustID",
            "Look",
            "Backup",
            "Undo",
            "What is running",
            "Setup",
            "About",
        )

    private fun size(bytes: Long) =
        Formatter.formatShortFileSize(RuntimeEnvironment.getApplication(), bytes)

    private val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    @Test
    fun everyTileIsOneButtonWithItsNameAndLineAndOpensItsPage() {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SettingsTiles(
                    everySetting(),
                    onOpen = { opened += it },
                    details = doing(),
                    onPlace = { places += it },
                )
            }
        }
        val lines =
            listOf(
                "13 of 14 items count",
                "Quite nice, 800 × 800",
                "Models ready",
                "Ask first, look every 1 h",
                "Nothing left out",
                "Models ready",
                "Not connected",
                "Original, by week",
                "Not saved yet",
                "Takes ${size(216_000_000L)}",
                "The studio is quiet",
                "Not allowed: 1",
                "Version ${BuildConfig.VERSION_NAME}",
            )
        for ((name, line) in names.zip(lines)) {
            compose
                .onNode(button and hasText(name) and hasText(line))
                .performScrollTo()
                .assertHasClickAction()
                .assertHeightIsAtLeast(48.dp)
                .performClick()
        }
        assertEquals(SettingsPlace.entries.toList(), opened)
        compose.onNodeWithContentDescription("Settings").assertIsSelected()
        compose.onNodeWithContentDescription("Log").performClick()
        assertEquals(listOf(Place.LOG), places)
    }

    @Test
    fun wideTilesStandAloneAndTheOthersInPairs() {
        assertEquals(
            listOf(
                listOf(SettingsPlace.BAR),
                listOf(SettingsPlace.COVER, SettingsPlace.LYRICS),
                listOf(SettingsPlace.WORK),
                listOf(SettingsPlace.LEAVE_OUT),
                listOf(SettingsPlace.GENRE_MOOD, SettingsPlace.ACOUSTID),
                listOf(SettingsPlace.LOOK),
                listOf(SettingsPlace.BACKUP),
                listOf(SettingsPlace.UNDO, SettingsPlace.RUNNING),
                listOf(SettingsPlace.SETUP, SettingsPlace.ABOUT),
            ),
            tileRows(everySetting()),
        )
    }

    @Test
    fun withoutTheAppsKeyThereIsNoAcoustIdTileAndItsNeighbourIsAlone() {
        val rows = tileRows(everySetting().copy(acoustId = null))
        assertEquals(listOf(SettingsPlace.GENRE_MOOD), rows[4])
        assertEquals(SettingsPlace.entries - SettingsPlace.ACOUSTID, rows.flatten())
    }

    private fun assertLines(
        place: SettingsPlace,
        vararg cases: Pair<SettingsState, String>,
    ) {
        val lines = mutableListOf<String>()
        compose.setContent { for ((state, _) in cases) lines += place.line(state, null) }
        compose.waitForIdle()
        assertEquals(cases.map { it.second }, lines.toList())
    }

    @Test
    fun theBarsLineCountsWhatIsOn() {
        val state = everySetting()
        assertLines(
            SettingsPlace.BAR,
            state.copy(bar = state.bar.map { it.copy(on = true) }) to "All 14 items count",
            state.copy(bar = state.bar.map { it.copy(on = false) }) to "0 of 14 items count",
        )
    }

    @Test
    fun theCoversLineSaysWhenExistingOnesStay() =
        assertLines(
            SettingsPlace.COVER,
            everySetting().copy(coverQuality = CoverQuality.HUGE) to "Huge, 1000 × 1000",
            everySetting().copy(coverImprove = false) to "Covers you have stay as they are",
        )

    @Test
    fun theModelsLineNamesAFailureFirstThenWhatIsStillToCome() {
        fun mixed(first: ModelCondition, second: ModelCondition) =
            everySetting().copy(models = lyricsModels(first).take(1) + lyricsModels(second).drop(1))
        assertLines(
            SettingsPlace.LYRICS,
            mixed(ModelCondition.Ready, ModelCondition.Missing) to "Models not downloaded",
            mixed(ModelCondition.Ready, ModelCondition.Waiting) to "Download still to finish",
            mixed(ModelCondition.Partial(1, 2), ModelCondition.Missing) to
                "Download still to finish",
            mixed(ModelCondition.Failed("HTTP 503"), ModelCondition.Waiting) to
                "The download failed",
        )
    }

    @Test
    fun theWorkLineNamesTheModeAndTheInterval() {
        assertLines(
            SettingsPlace.WORK,
            everySetting().copy(writeMode = WriteMode.AUTOMATIC, interval = CheckInterval.WEEK_1) to
                "Just do it, look every 1 week",
        )
    }

    @Test
    fun theAcoustIdLineSaysWhereTheKeyStands() {
        fun with(standing: KeyStanding) = everySetting().copy(acoustId = AcoustIdView(standing))
        val res = RuntimeEnvironment.getApplication()
        assertLines(
            SettingsPlace.ACOUSTID,
            with(KeyStanding.Connected("Q2f")) to
                res.getString(R.string.settings_acoustid_connected),
            with(KeyStanding.Waiting("https://acoustid.org/l/abc")) to
                res.getString(R.string.settings_acoustid_waiting),
            with(KeyStanding.Failed(KeyProblem.EXPIRED)) to "Not connected",
        )
    }

    @Test
    fun theLooksLineNamesTheColoursAndTheGrouping() =
        assertLines(
            SettingsPlace.LOOK,
            everySetting().copy(colours = ColourSource.MATERIAL_YOU, grouping = Grouping.DAY) to
                "Material You, by day",
            everySetting().copy(colours = ColourSource.OWN, grouping = Grouping.MONTH) to
                "Own colour, by month",
        )

    @Test
    fun theUndoLineSaysWhenThereIsNoData() =
        assertLines(
            SettingsPlace.UNDO,
            everySetting().copy(undoSteps = 0, undoBytes = 0) to "No data",
        )

    @Test
    fun theSetupsLineSaysWhenNothingIsOpen() {
        val state = everySetting()
        assertLines(
            SettingsPlace.SETUP,
            state.copy(requirements = state.requirements.map { it.copy(met = true) }) to
                "Everything is allowed",
        )
    }

    @Test
    fun theRunningLineSaysWhatIsAtWorkAndNothingBeforeItWasRead() {
        val cases = listOf(null, doing(), doing(run = true), doing(service = true, run = true))
        val lines = mutableListOf<String>()
        compose.setContent {
            for (details: StatusDetails? in cases) {
                lines += SettingsPlace.RUNNING.line(everySetting(), details)
            }
        }
        compose.waitForIdle()
        val busy =
            RuntimeEnvironment.getApplication().getString(R.string.status_details_service_busy)
        assertEquals(listOf("", "The studio is quiet", "Busy in the studio", busy), lines.toList())
        assertEquals(listOf(false, true, true), cases.drop(1).map { it!!.atWork })
    }

    @Test
    fun theLineOfWhatIsLeftOutCountsFoldersAndSongs() =
        assertLines(
            SettingsPlace.LEAVE_OUT,
            everySetting().copy(leftOutFolders = 0, leftOutSongs = 0) to "Nothing left out",
            everySetting().copy(leftOutFolders = 1, leftOutSongs = 0) to "Left out: 1 folder",
            everySetting().copy(leftOutFolders = 0, leftOutSongs = 2) to "Left out: 2 songs",
            everySetting().copy(leftOutFolders = 2, leftOutSongs = 1) to
                "Left out: 2 folders and 1 song",
        )

    @Test
    fun theBackupsLineNamesAnOpenFolderFirstThenTheDayOfTheLastOne() {
        val day = 1_798_466_400_000
        val app = RuntimeEnvironment.getApplication()
        val written = DateUtils.formatDateTime(app, day, DateUtils.FORMAT_SHOW_DATE)
        assertLines(
            SettingsPlace.BACKUP,
            everySetting().copy(backupSaved = day) to "Last saved on $written",
            everySetting().copy(backupSaved = day, openFolders = 1) to "1 folder still open",
            everySetting().copy(openFolders = 2) to "2 folders still open",
        )
    }
}
