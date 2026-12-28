package ng.tshia.tiggidytaggidy.shell.settings

import android.text.format.Formatter
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.CheckInterval
import ng.tshia.tiggidytaggidy.models.Manifest
import ng.tshia.tiggidytaggidy.shell.parts.DOWNLOAD_BAR
import ng.tshia.tiggidytaggidy.shell.parts.DownloadShare
import ng.tshia.tiggidytaggidy.shell.theme.ColourBlocks
import ng.tshia.tiggidytaggidy.shell.theme.ColourSource
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The section "Genre and mood models" as drawn in `release5/Settings.dc.html` and
 * `SettingsConsent.dc.html`: its own rows, consent, progress and "Delete models", beside the
 * lyrics' models (SPEC-genre-mood 10).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h3200dp-xhdpi")
class SettingsGenreMoodTest {
    @get:Rule val compose = createComposeRule()

    private val moodBytes = 20_767_040L
    private val maestBytes = 92_155_617L
    private val all = Manifest.GENRE_MOOD.totalSize

    private var downloads = 0
    private var deletes = 0
    private var genreMoodDownloads = 0
    private var genreMoodDeletes = 0

    private fun section(
        mood: ModelCondition = ModelCondition.Missing,
        genre: ModelCondition = ModelCondition.Missing,
        consented: Boolean = false,
        onDisk: Boolean = false,
    ) =
        ModelSection(
            rows =
                listOf(
                    ModelRow(ModelGroup.MOOD, moodBytes, mood),
                    ModelRow(ModelGroup.GENRE, maestBytes, genre),
                ),
            consented = consented,
            bytes = all,
            onDisk = onDisk,
        )

    private fun state(genreMood: ModelSection, lyricsOnDisk: Boolean = false) =
        SettingsState(
            bar = BarItem.entries.map { BarSwitch(it, true) },
            grouping = Grouping.WEEK,
            coverQuality = CoverQuality.NICE,
            colours = ColourSource.ORIGINAL,
            colourBlock = ColourBlocks.VIOLET,
            workOnExisting = true,
            checkLyrics = false,
            interval = CheckInterval.HOUR_1,
            models =
                listOf(
                    ModelRow(ModelGroup.ALIGNER, 356_188_273L, ModelCondition.Ready),
                    ModelRow(ModelGroup.SEPARATION, 85_126_406L, ModelCondition.Ready),
                ),
            modelsConsented = true,
            modelBytes = 441_000_000L,
            modelsOnDisk = lyricsOnDisk,
            requirements = emptyList(),
            genreMood = genreMood,
        )

    private fun show(state: SettingsState) {
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SettingsScreen(
                    state,
                    onBack = {},
                    onBar = { _, _ -> },
                    onGrouping = {},
                    onCoverQuality = {},
                    onColours = {},
                    onColourBlock = {},
                    onWorkOnExisting = {},
                    onCheckLyrics = {},
                    onInterval = {},
                    onDownload = { downloads++ },
                    onDeleteModels = { deletes++ },
                    onFix = {},
                    onDownloadGenreMood = { genreMoodDownloads++ },
                    onDeleteGenreMood = { genreMoodDeletes++ },
                )
            }
        }
    }

    private fun size(bytes: Long) =
        Formatter.formatShortFileSize(RuntimeEnvironment.getApplication(), bytes)

    @Test
    fun theSectionListsTheTwoModelsWithSizeAndTheLicenceBeforeAnythingIsDownloaded() {
        show(state(section()))
        compose.onNodeWithText("Genre and mood models").assertExists()
        compose.onNodeWithText("Mood (EffNet and the mood model)").assertExists()
        compose.onNodeWithText("Genre (MAEST)").assertExists()
        compose.onNodeWithText("${size(moodBytes)} · Not downloaded").assertExists()
        compose.onNodeWithText("${size(maestBytes)} · Not downloaded").assertExists()
        compose
            .onNodeWithText(
                "Free for non-commercial use: CC BY-NC-ND 4.0 and CC BY-NC-SA 4.0, " +
                    "Music Technology Group, Barcelona.",
            )
            .assertExists()
        compose.onAllNodesWithText("Download").assertCountEquals(2)
        compose.onAllNodesWithText("Delete models").assertCountEquals(0)
    }

    @Test
    fun withoutConsentDownloadAsksWithSizeSourceAndLicenceAndCancelAsksNothingMore() {
        show(state(section()))
        compose.onAllNodesWithText("Download")[0].performClick()
        compose.onNodeWithText("Download the genre and mood models?").assertExists()
        compose
            .onNodeWithText(
                "With them the app hears genre and mood on the phone itself. " +
                    "Nothing of your music leaves the phone.",
            )
            .assertExists()
        compose.onNodeWithText("Size").assertExists()
        compose.onNodeWithText(size(all)).assertExists()
        compose.onNodeWithText("From").assertExists()
        compose.onNodeWithText("Music Technology Group, Universitat Pompeu Fabra").assertExists()
        compose.onNodeWithText("Licence").assertExists()
        compose.onNodeWithText("CC BY-NC-ND 4.0, CC BY-NC-SA 4.0 · non-commercial").assertExists()
        compose
            .onNodeWithText(
                "Only on a network without a data limit (usually Wi-Fi). " +
                    "You can delete the models at any time.",
            )
            .assertExists()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(0, genreMoodDownloads)
        compose.onAllNodesWithText("Download the genre and mood models?").assertCountEquals(0)
    }

    @Test
    fun theDialogsDownloadStartsOnlyTheGenreMoodDownload() {
        show(state(section()))
        compose.onAllNodesWithText("Download")[1].performClick()
        compose.onAllNodesWithText("Download")[2].performClick()
        assertEquals(1, genreMoodDownloads)
        assertEquals(0, downloads)
        compose.onAllNodesWithText("Download the genre and mood models?").assertCountEquals(0)
    }

    @Test
    fun whenConsentWasGivenDownloadStartsAtOnce() {
        val failed = ModelCondition.Failed("HTTP 503")
        show(state(section(genre = failed, consented = true)))
        compose.onNodeWithText("${size(maestBytes)} · Failed: the server is busy").assertExists()
        compose.onAllNodesWithText("Download")[1].performClick()
        assertEquals(1, genreMoodDownloads)
        compose.onAllNodesWithText("Download the genre and mood models?").assertCountEquals(0)
    }

    @Test
    fun whileLoadingTheRowsShowProgressAndOnlyTheRowsThatNeedItOfferDownload() {
        val partial = ModelCondition.Partial(40_000_000L, maestBytes)
        show(
            state(
                section(
                    mood = ModelCondition.Ready,
                    genre = partial,
                    consented = true,
                    onDisk = true,
                ),
            ),
        )
        compose.onNodeWithText("${size(moodBytes)} · Ready").assertExists()
        compose
            .onNodeWithText(
                "${size(maestBytes)} · ${size(40_000_000L)} of ${size(maestBytes)} downloaded",
            )
            .assertExists()
        val bars = compose.onAllNodesWithTag(DOWNLOAD_BAR).fetchSemanticsNodes()
        assertEquals(listOf(40_000_000f / maestBytes), bars.map { it.config[DownloadShare] })
        compose.onAllNodesWithText("Download").assertCountEquals(0)
        compose.onAllNodesWithText("Delete models").assertCountEquals(1)
    }

    @Test
    fun deleteAsksFirstAndLeavesTheLyricsModelsAlone() {
        val ready = ModelCondition.Ready
        show(state(section(ready, ready, consented = true, onDisk = true), lyricsOnDisk = true))
        compose.onAllNodesWithText("Delete models").assertCountEquals(2)
        compose.onAllNodesWithText("Delete models")[1].performClick()
        compose.onNodeWithText("Delete the genre and mood models?").assertExists()
        compose
            .onNodeWithText(
                "${size(all)} are freed. Genre and mood are not heard on the phone until " +
                    "they are downloaded again.",
            )
            .assertExists()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(0, genreMoodDeletes)
        compose.onAllNodesWithText("Delete models")[1].performClick()
        compose.onNodeWithText("Delete").performClick()
        assertEquals(1, genreMoodDeletes)
        assertEquals(0, deletes)
    }

    @Test
    fun theLyricsDeleteDoesNotTouchTheGenreMoodModels() {
        val ready = ModelCondition.Ready
        show(state(section(ready, ready, consented = true, onDisk = true), lyricsOnDisk = true))
        compose.onAllNodesWithText("Delete models")[0].performClick()
        compose.onNodeWithText("Delete the lyrics models?").assertExists()
        compose.onNodeWithText("Delete").performClick()
        assertEquals(1, deletes)
        assertEquals(0, genreMoodDeletes)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h3200dp-xhdpi")
    fun theSectionSpeaksGerman() {
        show(state(section(mood = ModelCondition.Ready, onDisk = true)))
        compose.onNodeWithText("Modelle für Genre und Stimmung").assertExists()
        compose.onNodeWithText("Stimmung (EffNet und Stimmungsmodell)").assertExists()
        compose.onNodeWithText("${size(moodBytes)} · Bereit").assertExists()
        compose.onNodeWithText("${size(maestBytes)} · Nicht heruntergeladen").assertExists()
        compose
            .onNodeWithText(
                "Frei für nicht-kommerzielle Nutzung: CC BY-NC-ND 4.0 und CC BY-NC-SA 4.0, " +
                    "Music Technology Group, Barcelona.",
            )
            .assertExists()
        compose.onNodeWithText("Herunterladen").performClick()
        compose.onNodeWithText("Modelle für Genre und Stimmung herunterladen?").assertExists()
        compose
            .onNodeWithText(
                "Damit hört die App Genre und Stimmung auf dem Handy selbst. " +
                    "Nichts von deiner Musik verlässt das Handy.",
            )
            .assertExists()
        compose.onNodeWithText("Größe").assertExists()
        compose.onNodeWithText("Von").assertExists()
        compose.onNodeWithText("Lizenz").assertExists()
        compose
            .onNodeWithText("CC BY-NC-ND 4.0, CC BY-NC-SA 4.0 · nicht kommerziell")
            .assertExists()
        compose
            .onNodeWithText(
                "Nur in einem Netz ohne Datenlimit (meist WLAN). " +
                    "Du kannst die Modelle jederzeit löschen.",
            )
            .assertExists()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h3200dp-xhdpi")
    fun theGermanDeleteDialogSpeaksGerman() {
        val ready = ModelCondition.Ready
        show(state(section(ready, ready, consented = true, onDisk = true)))
        compose.onNodeWithText("Modelle löschen").performClick()
        compose.onNodeWithText("Modelle für Genre und Stimmung löschen?").assertExists()
        compose
            .onNodeWithText(
                "${size(all)} werden frei. Genre und Stimmung werden erst wieder auf dem Handy " +
                    "gehört, wenn die Modelle neu heruntergeladen sind.",
            )
            .assertExists()
    }

    @Test
    fun withoutRowsThereIsNoSection() {
        show(state(ModelSection()))
        compose.onAllNodesWithText("Genre and mood models").assertCountEquals(0)
    }
}
