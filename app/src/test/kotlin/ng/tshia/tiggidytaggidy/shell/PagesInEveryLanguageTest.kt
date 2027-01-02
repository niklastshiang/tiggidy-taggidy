package ng.tshia.tiggidytaggidy.shell

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.backup.HEAD
import ng.tshia.tiggidytaggidy.backup.RestoreLeft
import ng.tshia.tiggidytaggidy.backup.RestorePreview
import ng.tshia.tiggidytaggidy.library.FolderChoices
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.backup.BackupActions
import ng.tshia.tiggidytaggidy.shell.backup.BackupPage
import ng.tshia.tiggidytaggidy.shell.backup.BackupState
import ng.tshia.tiggidytaggidy.shell.backup.BackupWelcome
import ng.tshia.tiggidytaggidy.shell.backup.OpenFile
import ng.tshia.tiggidytaggidy.shell.backup.OpenFileActions
import ng.tshia.tiggidytaggidy.shell.backup.OpenFilePage
import ng.tshia.tiggidytaggidy.shell.duplicates.DuplicateSet
import ng.tshia.tiggidytaggidy.shell.duplicates.DuplicatesPage
import ng.tshia.tiggidytaggidy.shell.duplicates.DuplicatesState
import ng.tshia.tiggidytaggidy.shell.duplicates.WhichStaysPage
import ng.tshia.tiggidytaggidy.shell.duplicates.paperBoats
import ng.tshia.tiggidytaggidy.shell.leaveout.FolderPicker
import ng.tshia.tiggidytaggidy.shell.leaveout.LeaveOutActions
import ng.tshia.tiggidytaggidy.shell.leaveout.LeaveOutPage
import ng.tshia.tiggidytaggidy.shell.leaveout.leaveOutState
import ng.tshia.tiggidytaggidy.shell.list.Notice
import ng.tshia.tiggidytaggidy.shell.list.ThumbnailLoader
import ng.tshia.tiggidytaggidy.shell.news.NEWS_ENTRIES
import ng.tshia.tiggidytaggidy.shell.news.NewsPanel
import ng.tshia.tiggidytaggidy.shell.news.NewsWindow
import ng.tshia.tiggidytaggidy.shell.owntext.OwnTextPage
import ng.tshia.tiggidytaggidy.shell.owntext.OwnTextPageState
import ng.tshia.tiggidytaggidy.shell.parts.TiggidySheetSurface
import ng.tshia.tiggidytaggidy.shell.settings.PageActions
import ng.tshia.tiggidytaggidy.shell.settings.SettingsPage
import ng.tshia.tiggidytaggidy.shell.settings.SettingsPlace
import ng.tshia.tiggidytaggidy.shell.settings.everySetting
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepButtons
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.setup.texts
import ng.tshia.tiggidytaggidy.shell.song.OwnLyricsCards
import ng.tshia.tiggidytaggidy.shell.studio.studioPages
import ng.tshia.tiggidytaggidy.shell.theme.TextThickness
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import ng.tshia.tiggidytaggidy.shell.update.SHEET_NEWS
import ng.tshia.tiggidytaggidy.shell.update.UpdateCard
import ng.tshia.tiggidytaggidy.shell.update.UpdateOffer
import ng.tshia.tiggidytaggidy.shell.update.UpdateOfferCard
import ng.tshia.tiggidytaggidy.shell.update.UpdatePanel
import ng.tshia.tiggidytaggidy.shell.update.UpdateState
import ng.tshia.tiggidytaggidy.update.UpdateProblem
import ng.tshia.tiggidytaggidy.update.UpdateWork
import ng.tshia.tiggidytaggidy.update.releaseOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The pages release 12 brought (backup, duplicates, "About"), the view behind the status card
 * (SPEC-studio-view) and the list's notices in every language, with real glyph widths at font scale
 * 1 and, in the thickest letters, 2: no text is cut and no word broken (SPEC-languages, *Checks*).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h4800dp-xhdpi")
class PagesInEveryLanguageTest {
    @get:Rule val compose = createComposeRule()

    private val folders = listOf("Music/", "Music/Audio/")
    private val noThumbnails = ThumbnailLoader { null }
    private val same = DuplicateSet(listOf(paperBoats(1), paperBoats(2, red = true)))

    private val preview =
        RestorePreview(
            linkedMapOf("Music/Memos/" to true, "Music/Books/" to false),
            leftOutSongs = 5,
            leftOutFound = 3,
            found = 721,
            notFound = 13,
            unknownSettings = 2,
            mode = WriteMode.AUTOMATIC,
            connected = true,
            withKey = false,
            foldersIn = listOf("Music/Memos/Songs/"),
        )

    private val own: List<@Composable () -> Unit> =
        listOf(
            {
                val left =
                    RestoreLeft(HEAD, listOf("Music/Books/"), listOf("a.mp3"), connect = true)
                BackupPage(
                    BackupState(keyThere = true, left = left, folders = folders),
                    BackupActions(connect = {}),
                    onBack = {},
                )
            },
            {
                OpenFilePage(
                    BackupState(folders = folders),
                    OpenFile.Shown(HEAD, 734, preview),
                    OpenFileActions(),
                )
            },
            { BackupWelcome(BackupState(), onOpen = {}, onWithout = {}, onTop = false) },
            {
                val albums = listOf(paperBoats(3), paperBoats(4, album = "Single"))
                DuplicatesPage(
                    DuplicatesState(listOf(same, DuplicateSet(albums, otherAlbums = true))),
                    noThumbnails,
                    onBack = {},
                    onOpen = {},
                    onAskAgain = {},
                )
            },
            { WhichStaysPage(same, null, noThumbnails, onBack = {}, onKeepAll = {}, onKeep = {}) },
            { LeaveOutPage(folderPage(on = true), onBack = {}, LeaveOutActions()) },
            { LeaveOutPage(folderPage(on = false), onBack = {}, LeaveOutActions()) },
            {
                TiggidySheetSurface {
                    FolderPicker(folderPage(on = true).toLeaveOut, takeIn = false) {}
                }
            },
            { SettingsPage(SettingsPlace.ABOUT, everySetting(), PageActions(), onBack = {}) },
            { About(UpdateState(checkedAt = 1_800_000_000_000L)) },
            {
                val by = UpdateState(wanted = true, checkedAt = 1L, comesByItself = true)
                About(by.copy(found = releaseOf("15.1")))
            },
            { About(UpdateState(wanted = true, allowed = false, found = releaseOf("15.1"))) },
            {
                Column {
                    val states =
                        UpdateProblem.entries.map { UpdateState(problem = it) } +
                            listOf(
                                    UpdateWork.Queued,
                                    UpdateWork.Downloading(12_000_000, 47_000_000),
                                    UpdateWork.WaitsForSong,
                                    UpdateWork.Installing,
                                )
                                .map { UpdateState(work = it) }
                    for (state in states) {
                        UpdateCard(state.copy(found = releaseOf("15.1"))) {}
                    }
                    UpdateOfferCard(UpdateOffer({}, {}))
                }
            },
            // By itself: it is as high as the screen.
            { UpdatePanel(UpdateState(found = releaseOf("15.1"), news = SHEET_NEWS), all = true) },
            {
                Column {
                    val sheet = UpdateState(found = releaseOf("15.1"), news = SHEET_NEWS)
                    UpdatePanel(sheet)
                    UpdatePanel(sheet.copy(problem = UpdateProblem.DOWNLOAD, allowed = false))
                    UpdatePanel(sheet.copy(work = UpdateWork.Downloading(12_000_000, 47_000_000)))
                    UpdatePanel(sheet.copy(ready = true))
                }
            },
            { NewsPanel(NewsWindow(NEWS_ENTRIES.takeLast(3).reversed(), tick = true)) },
            {
                val pasted = OwnTextPageState("Papierboote", "Lina Falter", "la\nla", true)
                OwnTextPage(pasted, onBack = {}, onSave = {}, clipboard = { null })
            },
            { OwnLyricsCards() },
            {
                // The amber cards over the songs: the two that were broken on the phone.
                Column {
                    for (step in listOf(SetupStep.POST_NOTIFICATIONS, SetupStep.BATTERY)) {
                        Notice(StepStatus(step, false, Fix.AppSettings), waiting = 3, onFix = {})
                    }
                }
            },
        )

    @Composable
    private fun About(updates: UpdateState) =
        SettingsPage(
            SettingsPlace.ABOUT,
            everySetting().copy(updates = updates),
            PageActions(),
            onBack = {},
        )

    /** The two buttons under every step of the setup: "Download" was cut beside "Skip". */
    private val setupButtons: @Composable () -> Unit = {
        Column(Modifier.padding(horizontal = 24.dp)) {
            val actions =
                SetupStep.entries.map { it.texts.action } + R.string.setup_action_app_settings
            for (action in actions.distinct()) {
                StepButtons(stringResource(action), onAction = {}, onSkip = {})
            }
        }
    }

    private val pages = own + setupButtons + studioPages

    /** The page "Folders" with `Music` [on] or off, and an exception to that. */
    private fun folderPage(on: Boolean) =
        leaveOutState(
            mapOf("Music/" to 1_204, "Music/Audio/" to 212, "Music/Mix/" to 5, "Download/" to 18),
            if (on) FolderChoices(setOf("Music/Audio/"))
            else FolderChoices(setOf("Music/"), setOf("Music/Audio/")),
        )

    private fun nothingIsCut() {
        var step by mutableIntStateOf(0)
        compose.setContent {
            val density = LocalDensity.current
            // The large letters are also the thickest: no text of the app is wider.
            val large = step >= pages.size
            val scale = if (large) 2f else 1f
            val thickness = if (large) TextThickness.BOLD else TextThickness.DEFAULT
            CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) {
                TiggidyTheme(darkTheme = false, thickness = thickness) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        key(step) { pages[step % pages.size]() }
                    }
                }
            }
        }
        // Every page is looked at, so one run names all that is cut.
        val cut = mutableListOf<String>()
        for (next in 0 until 2 * pages.size) {
            step = next
            compose.waitForIdle()
            try {
                compose.assertNothingCut()
            } catch (found: AssertionError) {
                cut += "step $next: ${found.message}"
            }
        }
        assertEquals(emptyList<String>(), cut)
    }

    @Test fun inEnglish() = nothingIsCut()

    @Test @Config(qualifiers = "de-w412dp-h4800dp-xhdpi") fun inGerman() = nothingIsCut()

    @Test @Config(qualifiers = "es-w412dp-h4800dp-xhdpi") fun inSpanish() = nothingIsCut()

    @Test @Config(qualifiers = "fr-w412dp-h4800dp-xhdpi") fun inFrench() = nothingIsCut()

    @Test @Config(qualifiers = "it-w412dp-h4800dp-xhdpi") fun inItalian() = nothingIsCut()

    @Test @Config(qualifiers = "nl-w412dp-h4800dp-xhdpi") fun inDutch() = nothingIsCut()

    @Test @Config(qualifiers = "pl-w412dp-h4800dp-xhdpi") fun inPolish() = nothingIsCut()

    @Test @Config(qualifiers = "pt-w412dp-h4800dp-xhdpi") fun inPortuguese() = nothingIsCut()

    @Test @Config(qualifiers = "ro-w412dp-h4800dp-xhdpi") fun inRomanian() = nothingIsCut()

    @Test @Config(qualifiers = "tr-w412dp-h4800dp-xhdpi") fun inTurkish() = nothingIsCut()

    @Test @Config(qualifiers = "uk-w412dp-h4800dp-xhdpi") fun inUkrainian() = nothingIsCut()
}
