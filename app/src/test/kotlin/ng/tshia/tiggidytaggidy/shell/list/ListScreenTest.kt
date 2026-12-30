package ng.tshia.tiggidytaggidy.shell.list

import android.graphics.Bitmap
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.clickTopLeft
import ng.tshia.tiggidytaggidy.shell.hasClickLabel
import ng.tshia.tiggidytaggidy.shell.owner.ChangedPart
import ng.tshia.tiggidytaggidy.shell.owner.NotWritten
import ng.tshia.tiggidytaggidy.shell.owner.NotWrittenWhy
import ng.tshia.tiggidytaggidy.shell.owner.OwnersNote
import ng.tshia.tiggidytaggidy.shell.owner.OwnersResult
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class ListScreenTest {
    @get:Rule val compose = createComposeRule()

    private val opened = mutableListOf<Uri>()
    private val fixed = mutableListOf<StepStatus>()
    private var settings = 0
    private var filter = 0
    private var existing = 0
    private var cancelled = 0
    private var syncs = 0
    private val loaded = mutableListOf<String>()

    private val loader = ThumbnailLoader { name ->
        loaded += name
        if (name == "t2.webp") {
            Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).asImageBitmap()
        } else {
            null
        }
    }

    private var lastRuns = 0
    private var asks = 0
    private var lowWithoutCharger = false

    private fun show(state: ListState, dark: Boolean = false) {
        // The question of "Undo the last run" comes from the controller; here the state takes its
        // place: asking shows it, confirming or cancelling clears it.
        val shown = mutableStateOf(state)
        compose.setContent {
            TiggidyTheme(darkTheme = dark) {
                ListScreen(
                    shown.value,
                    loader,
                    onOpenSong = { opened += it },
                    onOpenSettings = { settings++ },
                    onToggleFilter = { filter++ },
                    onToggleExisting = { existing++ },
                    onFix = { fixed += it },
                    onCancel = { cancelled++ },
                    onStartSync = { syncs++ },
                    onAskTakeBackLastRun = {
                        asks++
                        shown.value =
                            shown.value.copy(
                                accept =
                                    AcceptAllPart(
                                        takeBack = TakeBackAsk(7, shown.value.lastRunSongs),
                                        takeBackList = emptyList(),
                                    ),
                            )
                    },
                    onConfirmTakeBackRun = {
                        lastRuns++
                        shown.value = shown.value.copy(accept = AcceptAllPart())
                    },
                    onDismissTakeBackRun = {
                        shown.value = shown.value.copy(accept = AcceptAllPart())
                    },
                    lowWithoutCharger = { lowWithoutCharger },
                )
            }
        }
    }

    @Test
    fun theFoldedListShowsTheBarTheChipTheGroupsTheRowsAndTheExistingCard() {
        show(mainState().copy(progress = null))
        compose.onNodeWithText("Your songs").assertExists()
        compose.onNodeWithContentDescription("Settings").assertExists()
        compose.onNodeWithContentDescription("Only songs with gaps").assertExists()
        compose.onNodeWithText("This week").assertExists()
        compose.onNodeWithText("3 songs").assertExists()
        compose.onNodeWithText("Last week").assertExists()
        compose.onNodeWithText("2 songs").assertExists()
        compose.onNodeWithText("Teardrop").assertExists()
        compose.onNodeWithText("Massive Attack").assertExists()
        compose.onNodeWithText("Lyrics: waiting for timing").assertExists()
        compose.onNodeWithText("Missing: mood, BPM").assertExists()
        compose.onNodeWithText("Missing: cover, subgenre, mood, BPM").assertExists()
        compose.onNodeWithContentDescription("Meets the bar").assertExists()
        compose.onAllNodesWithText("Meets the bar").assertCountEquals(0)
        compose.onNodeWithText("Unknown artist").assertExists()
        compose.onNodeWithText("Existing songs").assertExists()
        compose
            .onNodeWithText("724 songs · 310 meet the bar · most common gap: mood")
            .assertExists()
        compose.onNodeWithContentDescription("Show existing songs").assertExists()
    }

    @Test
    fun theStripSaysHowManyItemsAreMet() {
        show(mainState().copy(progress = null))
        for (met in listOf(8, 9, 7, 11, 1)) {
            compose.onNodeWithContentDescription("$met of 11 items of the bar met").assertExists()
        }
    }

    @Test
    fun aLyricsLineThatGivesUpIsFollowedByTheDayItIsAskedAgain() {
        show(mainState().copy(progress = null))
        compose.onNodeWithText("Lyrics: nothing found · looked up again on Dec 9").assertExists()
    }

    @Test
    fun theOtherLyricsLinesHaveTheirWords() {
        val rows =
            listOf(
                row(1, "A", lyrics = LyricsLine.NothingFound(null), letters = "mmmmmmmmmmx"),
                row(2, "B", lyrics = LyricsLine.Failed, letters = "mmmmmmmmmmx"),
                row(3, "C", lyrics = LyricsLine.Queued, letters = "mmmmmmmmmmx"),
            )
        show(
            mainState().copy(progress = null, newSongs = listOf(SongGroup(GroupLabel.Today, rows))),
        )
        compose.onNodeWithText("Lyrics: nothing found").assertExists()
        compose.onNodeWithText("Lyrics: failed").assertExists()
        compose.onNodeWithText("Lyrics: queued").assertExists()
    }

    @Test
    fun theExistingCardUnfoldsOnATap() {
        show(mainState().copy(progress = null))
        compose.onNodeWithText("Existing songs").performClick()
        assertEquals(1, existing)
    }

    @Test
    fun theUnfoldedExistingSongsAreGroupedAndShowTheFilteredCount() {
        val groups =
            listOf(
                SongGroup(
                    GroupLabel.Week(47, 2026),
                    listOf(row(10, "One More Time"), row(11, "Starboy")),
                    total = 9,
                ),
                SongGroup(GroupLabel.Month(YearMonth.of(2026, 11)), listOf(row(12, "Old")), 1),
            )
        val state =
            mainState()
                .copy(
                    progress = null,
                    onlyMissing = true,
                    existing = ExistingPart(false, ExistingSummary(10, 4, null), groups),
                )
        show(state)
        compose.onNodeWithText("Week 47 · 2026").assertExists()
        compose.onNodeWithText("2 of 9 songs").assertExists()
        compose.onNodeWithText("November 2026").assertExists()
        compose.onNodeWithText("1 song").assertExists()
        compose.onNodeWithText("Starboy").assertExists()
        compose.onNodeWithText("10 songs · 4 meet the bar").assertExists()
        compose.onNodeWithContentDescription("Hide existing songs").assertExists()
        compose.onNodeWithContentDescription("Only songs with gaps").assertIsSelected()
    }

    @Test
    fun anUnfoldedCardWithoutRowsStillShowsItsHeader() {
        val state =
            mainState()
                .copy(existing = ExistingPart(false, ExistingSummary(1, 1, null), emptyList()))
        show(state)
        compose.onNodeWithText("1 song · 1 meets the bar").assertExists()
    }

    @Test
    fun withoutExistingSongsThereIsNoCard() {
        show(mainState().copy(existing = emptyExisting))
        compose.onAllNodesWithText("Existing songs").assertCountEquals(0)
    }

    @Test
    fun dayGroupsAreNamedByTheirDay() {
        val groups =
            listOf(
                SongGroup(GroupLabel.Today, listOf(row(1, "A"))),
                SongGroup(GroupLabel.Yesterday, listOf(row(2, "B"))),
                SongGroup(GroupLabel.Day(LocalDate.of(2026, 11, 3)), listOf(row(3, "C"))),
            )
        show(mainState().copy(newSongs = groups))
        compose.onNodeWithText("Today").assertExists()
        compose.onNodeWithText("Yesterday").assertExists()
        compose.onNodeWithText("Nov 3, 2026").assertExists()
    }

    @Test
    fun theProgressCardShowsTheSongTheCountAndCancel() {
        show(aligningAngel())
        // The count is the card's largest text; a screen reader hears the sentence it stands for.
        compose.onNodeWithContentDescription("Timing lyrics · 1 of 3").assertExists()
        compose.onNodeWithText("1/3", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Timing lyrics").assertExists()
        compose.onNodeWithText("Angel").assertExists()
        compose.onNodeWithContentDescription("Progress: 33%").assertExists()
        compose.onNodeWithText("Cancel").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, cancelled)
    }

    /** The main state with a song on the card that is in no row. */
    private fun aligningAngel() =
        mainState().let { it.copy(progress = it.progress!!.copy(title = "Angel")) }

    private fun sizeOf(text: String): TextUnit {
        val results = mutableListOf<TextLayoutResult>()
        val _ =
            compose
                .onNodeWithText(text, useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult]
                .action!!(results)
        return results.single().layoutInput.style.fontSize
    }

    @Test
    fun theTopIsLoudTheTitleInHeroTypeTheCountTheLargestOnTheCard() {
        show(aligningAngel())
        assertTrue(sizeOf("Your songs") >= 34.sp)
        assertEquals(72.sp, sizeOf("1/3"))
        assertEquals(26.sp, sizeOf("Angel"))
    }

    @Test
    fun theFilterIsATargetOf48dp() {
        show(mainState())
        compose.onNodeWithContentDescription("Only songs with gaps").assertHeightIsAtLeast(48.dp)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theProgressCardIsInGermanToo() {
        show(mainState())
        compose.onNodeWithContentDescription("Songtexte takten · 1 von 3").assertExists()
        compose.onNodeWithText("Songtexte takten").assertExists()
    }

    private fun emptyState(reason: EmptyReason?) =
        mainState()
            .copy(
                progress = null,
                newSongs = emptyList(),
                existing = emptyExisting,
                emptyReason = reason,
            )

    @Test
    fun anEmptyListWaitingForPermissionsSaysSoUnderTheNotices() {
        show(
            emptyState(EmptyReason.WAITING_FOR_PERMISSIONS)
                .copy(
                    notices = listOf(notice(SetupStep.READ_MEDIA_AUDIO)),
                    emptyBlockedBy = listOf(Requirement.READ_MEDIA_AUDIO),
                ),
        )
        compose.onNodeWithText("Music access needed").assertExists()
        compose.onNodeWithText("Songs are read as soon as Music access is allowed.").assertExists()
        compose
            .onAllNodesWithText(
                "Silence in the hall: no songs in Music or Download yet. Download one and the show begins.",
            )
            .assertCountEquals(0)
    }

    @Test
    fun theEmptyListNamesSeveralPermissionsWithCommasAndAnAnd() {
        show(
            emptyState(EmptyReason.WAITING_FOR_PERMISSIONS)
                .copy(
                    emptyBlockedBy =
                        listOf(
                            Requirement.READ_MEDIA_AUDIO,
                            Requirement.ACCESS_MEDIA_LOCATION,
                            Requirement.INTERNET,
                        ),
                ),
        )
        compose
            .onNodeWithText(
                "Songs are read as soon as Music access, Media location and Network is allowed.",
            )
            .assertExists()
    }

    @Test
    fun theEmptyListNamesTwoPermissionsWithAnAnd() {
        show(
            emptyState(EmptyReason.WAITING_FOR_PERMISSIONS)
                .copy(emptyBlockedBy = listOf(Requirement.MANAGE_MEDIA, Requirement.INTERNET)),
        )
        compose
            .onNodeWithText("Songs are read as soon as Media management and Network is allowed.")
            .assertExists()
    }

    @Test
    fun anEmptyListWithEverythingAllowedSaysThereAreNoSongs() {
        show(emptyState(EmptyReason.NO_SONGS))
        compose
            .onNodeWithText(
                "Silence in the hall: no songs in Music or Download yet. Download one and the show begins.",
            )
            .assertExists()
        compose
            .onAllNodesWithText("Songs are read as soon as", substring = true)
            .assertCountEquals(0)
    }

    @Test
    fun anEmptyListWhoseSongsAreBeingReadDoesNotSayThereAreNone() {
        show(emptyState(EmptyReason.READING))
        compose
            .onNodeWithText(
                "Still at the soundcheck: the app is reading your songs. The first time this can take a few minutes.",
            )
            .assertExists()
        compose
            .onAllNodesWithText(
                "Silence in the hall: no songs in Music or Download yet. Download one and the show begins.",
            )
            .assertCountEquals(0)
    }

    @Test
    fun aListWithSongsSaysNothingAboutBeingEmpty() {
        show(mainState().copy(progress = null))
        compose
            .onAllNodesWithText(
                "Silence in the hall: no songs in Music or Download yet. Download one and the show begins.",
            )
            .assertCountEquals(0)
    }

    @Test
    fun theNoticeForAShortStorageShowsWhenTheWriteWasRefused() {
        show(mainState().copy(storageShort = true))
        compose.onNodeWithText("Storage is short: songs cannot be changed").assertExists()
    }

    @Test
    fun noNoticeForAShortStorageWhenNothingWasRefused() {
        show(mainState())
        compose.onAllNodesWithText("Storage is short: songs cannot be changed").assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanNoticeForAShortStorageSpeaksGerman() {
        show(mainState().copy(storageShort = true))
        compose.onNodeWithText("Speicher knapp: Songs können nicht geändert werden").assertExists()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanEmptyListSpeaksGerman() {
        show(
            emptyState(EmptyReason.WAITING_FOR_PERMISSIONS)
                .copy(emptyBlockedBy = listOf(Requirement.READ_MEDIA_AUDIO, Requirement.INTERNET)),
        )
        compose
            .onNodeWithText(
                "Songs werden gelesen, sobald Zugriff auf Musik und Netzwerk erlaubt ist.",
            )
            .assertExists()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanListWithoutSongsSaysThereAreNone() {
        show(emptyState(EmptyReason.NO_SONGS))
        compose
            .onNodeWithText(
                "Stille im Saal: noch keine Songs in Music oder Download. Lade einen herunter, dann geht die Show los.",
            )
            .assertExists()
    }

    @Test
    fun theProgressCardRunsIndeterminateBeforeTheStepsAreKnown() {
        show(mainState().copy(progress = ProgressCard("Teardrop", 1, 3, 0, 0)))
        compose.onNodeWithContentDescription("Progress: 0%").assertExists()
    }

    private fun showChanging(first: ListState): (ListState) -> Unit {
        var state by androidx.compose.runtime.mutableStateOf(first)
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                ListScreen(
                    state,
                    loader,
                    onOpenSong = {},
                    onOpenSettings = {},
                    onToggleFilter = {},
                    onToggleExisting = {},
                    onFix = {},
                    onCancel = {},
                    onStartSync = {},
                )
            }
        }
        return { state = it }
    }

    @Test
    fun aProgressCardThatComesWhileTheListIsOpenIsSeenWithoutScrolling() {
        // Found on the phone, 2026-12-03: the card came in above the first row and stayed out of
        // sight until the list was pulled down. Robolectric does not show that (this test passes
        // without the fix); it holds that the card is on screen, the phone check holds the rest.
        val change = showChanging(mainState().copy(progress = null))
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        change(mainState().copy(progress = ProgressCard("Teardrop", 1, 3, 0, 0)))
        compose.onNodeWithText("Cancel").assertIsDisplayed()
    }

    private fun withGroup(base: ListState, group: SongGroup) =
        base.copy(newSongs = listOf(group) + base.newSongs)

    private fun today(vararg rows: SongRow) =
        SongGroup(GroupLabel.Today, rows.toList(), large = true)

    /**
     * Forty songs of last week in small rows: the first thing in the list is a zero-height head.
     */
    private fun longList() =
        mainState()
            .copy(
                progress = null,
                newSongs =
                    listOf(
                        SongGroup(
                            GroupLabel.LastWeek,
                            (1..40).map { row(it, "Song number $it") },
                            large = false,
                        ),
                    ),
            )

    @Test
    fun songsThatArriveWhileTheListStandsAtItsTopAreSeen() {
        // Found on the phone, 2026-12-15: a group that came in above the first group stayed out of
        // sight, because the lazy list keeps the item it showed first (the group's header) in
        // place.
        val first = longList()
        val change = showChanging(first)
        compose.waitForIdle()
        change(withGroup(first, today(row(90, "Fresh One"))))
        compose.waitForIdle()
        compose.onNodeWithText("Fresh One").assertIsDisplayed()
    }

    @Test
    fun severalArrivalsInARowAreAllSeenAtTheTop() {
        val first = longList()
        val change = showChanging(first)
        compose.waitForIdle()
        val second = withGroup(first, today(row(90, "Fresh One")))
        change(second)
        compose.waitForIdle()
        change(
            second.copy(
                newSongs =
                    listOf(today(row(91, "Fresh Two"), row(90, "Fresh One"))) + first.newSongs,
            ),
        )
        compose.waitForIdle()
        compose.onNodeWithText("Fresh Two").assertIsDisplayed()
        compose.onNodeWithText("Fresh One").assertIsDisplayed()
    }

    @Test
    fun songsThatArriveWhileTheListIsScrolledAwayKeepThePlace() {
        val first = longList()
        val change = showChanging(first)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(30)
        compose.waitForIdle()
        compose.onNodeWithText("Song number 31").assertIsDisplayed()
        change(withGroup(first, today(row(90, "Fresh One"))))
        compose.waitForIdle()
        compose.onNodeWithText("Song number 31").assertIsDisplayed()
        compose.onNodeWithText("Fresh One").assertDoesNotExist()
    }

    @Test
    fun aNoticeThatComesWhileTheListIsOpenIsSeenWithoutScrolling() {
        val change = showChanging(mainState().copy(progress = null))
        change(
            mainState()
                .copy(
                    progress = null,
                    notices = listOf(notice(SetupStep.MANAGE_MEDIA, Fix.AppSettings)),
                ),
        )
        compose.onNodeWithText("Fix").assertIsDisplayed()
    }

    @Test
    fun everyNoticeNamesItsRequirementAndOffersItsFix() {
        val notices =
            SetupStep.entries.map {
                notice(
                    it,
                    if (it == SetupStep.MODELS) Fix.DownloadModels(441_000_000L, true, false)
                    else Fix.AppSettings,
                )
            }
        show(mainState().copy(notices = notices, waitingForAlignment = 3, progress = null))
        for (title in
            listOf(
                "Music access needed",
                "Media location needed",
                "Media management needed",
                "Notifications are off",
                "Network is off",
                "Battery setting needed",
                "Lyrics models not downloaded",
            )) {
            compose.onNodeWithText(title).assertExists()
        }
        compose.onNodeWithText("3 songs wait for their lyrics to be timed.").assertExists()
        val size = Formatter.formatShortFileSize(RuntimeEnvironment.getApplication(), 441_000_000L)
        compose
            .onNodeWithText("$size, only on a network without a data limit (usually Wi-Fi).")
            .assertExists()
        compose.onNodeWithText("Without it the app cannot see your songs.").assertExists()
        compose.onNodeWithText("Needed to write into your songs without a question.").assertExists()
        compose
            .onNodeWithText("Needed to write lyrics, tags and covers in the background.")
            .assertExists()
        compose
            .onNodeWithText("The app works without them, but it cannot tell you what it is doing.")
            .assertExists()
        compose.onNodeWithText("Lyrics, tags and covers cannot be looked up.").assertExists()
        compose.onNodeWithText("Download").performClick()
        assertEquals(SetupStep.MODELS, fixed.single().step)
    }

    @Test
    fun theBatteryNoticeWithNobodyWaitingSaysWhatTheSettingIs() {
        show(mainState().copy(notices = listOf(notice(SetupStep.BATTERY)), progress = null))
        compose
            .onNodeWithText("Lyrics are timed only with the battery setting “Unrestricted”.")
            .assertExists()
        compose.onNodeWithText("Fix").performClick()
        assertEquals(listOf(SetupStep.BATTERY), fixed.map { it.step })
    }

    @Test
    fun aGivenConsentTurnsTheModelsNoticeIntoWaitingForWifi() {
        val models = notice(SetupStep.MODELS, Fix.DownloadModels(441_000_000L, true, true))
        show(mainState().copy(notices = listOf(models), progress = null))
        compose.onNodeWithText("Waiting for a network without a data limit").assertExists()
        compose.onAllNodesWithText("Download").assertCountEquals(0)
    }

    @Test
    fun theButtonsReportTheirTaps() {
        show(mainState().copy(progress = null))
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithContentDescription("Only songs with gaps").performClick()
        compose.onNodeWithText("Around the World").clickTopLeft()
        assertEquals(1, settings)
        assertEquals(1, filter)
        assertEquals(listOf(TestRows.uri(4)), opened)
    }

    @Test
    fun thumbnailsAreLoadedByNameAndASongWithoutCoverGetsNoLoad() {
        show(mainState().copy(progress = null))
        compose.waitForIdle()
        assertEquals(setOf("t2.webp", "t4.webp"), loaded.toSet())
    }

    @Test
    fun onlyTheRowsOnScreenAreComposed() {
        val many = (1..724).map { row(it, "Song $it") }
        val state =
            mainState()
                .copy(
                    progress = null,
                    newSongs = emptyList(),
                    existing =
                        ExistingPart(
                            false,
                            ExistingSummary(724, 724, null),
                            listOf(SongGroup(GroupLabel.Week(40, 2026), many)),
                        ),
                )
        show(state)
        val strips =
            compose.onAllNodes(
                hasContentDescription("11 of 11 items of the bar met", substring = true),
            )
        val shown = strips.fetchSemanticsNodes().size
        assertTrue("composed $shown rows", shown in 1..60)
        compose.onNodeWithText("Song 1").assertExists()
    }

    @Test
    fun theStripAndItsLineHaveATapTargetOfTheirOwnAtLeast48dpHigh() {
        show(mainState().copy(progress = null))
        val targets = compose.onAllNodes(hasClickLabel("What the marks mean"))
        // Five songs on screen: 3 new, 2 more in the second group.
        assertTrue(targets.fetchSemanticsNodes().size >= 5)
        targets[0].assertHeightIsAtLeast(48.dp)
        targets[0].assertHasClickAction()
    }

    @Test
    fun aTapOnTheStripOpensTheSheetOfThatSongAndDoesNotOpenTheSong() {
        show(mainState().copy(progress = null))
        compose.onAllNodes(hasClickLabel("What the marks mean"))[0].performClick()
        assertEquals(emptyList<Uri>(), opened)
        compose.onNodeWithText("What the marks mean").assertExists()
        compose.onAllNodesWithText("Teardrop").assertCountEquals(2)
        // Teardrop: mood and BPM cannot be filled yet, lyrics can be, the rest is met.
        compose.onNodeWithText("Track number").assertExists()
        compose.onAllNodesWithText("Met").assertCountEquals(8 + 1)
        compose.onAllNodesWithText("Missing, the app can fill it").assertCountEquals(1 + 1)
        compose
            .onAllNodesWithText("Missing. The app tried and cannot add it for this file.")
            .assertCountEquals(2 + 1)
        // The legend names the declined mark too, once (SPEC-standings 4).
        compose
            .onAllNodesWithText(
                "Declined by you. The app leaves it alone; the song still meets the bar.",
            )
            .assertCountEquals(1)
        compose
            .onAllNodesWithText(
                "Sound quality is low. The app cannot change that; only a better file can.",
            )
            .assertCountEquals(1)
        compose.onNodeWithText("Legend").assertExists()
        // The button may lie below the edge while the sheet is half open.
        compose.onNodeWithText("Close").performSemanticsAction(SemanticsActions.OnClick)
        compose.onAllNodesWithText("Legend").assertCountEquals(0)
    }

    @Test
    fun aTapOnTheLineBelowTheStripOpensTheSheetToo() {
        show(mainState().copy(progress = null))
        compose.onNodeWithText("Missing: mood, BPM").performClick()
        compose.onNodeWithText("Legend").assertExists()
        assertEquals(emptyList<Uri>(), opened)
    }

    @Test
    fun theRestOfTheRowStillOpensTheSong() {
        show(mainState().copy(progress = null))
        compose.onNodeWithText("Massive Attack").clickTopLeft()
        assertEquals(listOf(TestRows.uri(1)), opened)
        compose.onAllNodesWithText("Legend").assertCountEquals(0)
    }

    @Test
    fun theSheetOfAnExistingSongOpensFromTheUnfoldedCard() {
        val groups =
            listOf(
                SongGroup(
                    GroupLabel.Week(47, 2026),
                    listOf(row(10, "One More Time", letters = "mmmmmmmmmmx")),
                ),
            )
        show(
            mainState()
                .copy(
                    progress = null,
                    newSongs = emptyList(),
                    existing = ExistingPart(false, ExistingSummary(1, 0, null), groups),
                ),
        )
        compose.onAllNodes(hasClickLabel("What the marks mean"))[0].performClick()
        compose.onAllNodesWithText("One More Time").assertCountEquals(2)
        compose.onAllNodesWithText("Missing, the app can fill it").assertCountEquals(2)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanSheetSpeaksGerman() {
        show(mainState().copy(progress = null))
        compose.onAllNodes(hasClickLabel("Was die Markierungen bedeuten"))[0].performClick()
        compose.onNodeWithText("Was die Markierungen bedeuten").assertExists()
        compose.onNodeWithText("Legende").assertExists()
        compose.onAllNodesWithText("Erfüllt").assertCountEquals(8 + 1)
        compose.onAllNodesWithText("Fehlt, die App kann es ergänzen").assertCountEquals(2)
        compose
            .onAllNodesWithText(
                "Fehlt. Die App hat es versucht und kann es bei dieser Datei nicht ergänzen.",
            )
            .assertCountEquals(3)
        compose
            .onAllNodesWithText(
                "Von dir abgelehnt. Die App lässt es in Ruhe; der Song erfüllt die Messlatte trotzdem.",
            )
            .assertCountEquals(1)
        compose.onNodeWithText("Schließen").performSemanticsAction(SemanticsActions.OnClick)
        compose.onAllNodesWithText("Legende").assertCountEquals(0)
    }

    private fun openSync(
        state: ListState = mainState().copy(progress = null),
        button: String = "Work on songs now",
    ) {
        show(state)
        compose.onNodeWithContentDescription(button).performClick()
    }

    private fun openGermanSync(state: ListState = mainState().copy(progress = null)) =
        openSync(state, "Jetzt bearbeiten")

    @Test
    fun theWorkButtonIsBesideTheBarAndOpensTheDialogWithoutStarting() {
        openSync(mainState().copy(progress = null, waitingForAlignment = 3))
        compose.onNodeWithContentDescription("Settings").assertExists()
        compose.onNodeWithText("Work on songs now").assertExists()
        assertEquals(0, syncs)
    }

    @Test
    fun theDialogSaysWhatHappensWhatItCostsAndWhenItStops() {
        openSync(mainState().copy(progress = null, waitingForAlignment = 3))
        compose
            .onNodeWithText(
                "The app looks for new songs, looks up their lyrics, missing tags and covers, and times the lyrics of the songs that wait for it.",
            )
            .assertExists()
        compose.onNodeWithText("3 songs are waiting for timing.").assertExists()
        compose
            .onNodeWithText(
                "Timing a song takes about 5 minutes, also without the charger. That uses battery and warms the phone.",
            )
            .assertExists()
        compose
            .onNodeWithText(
                "The app stops when the battery reaches 20 % and the phone is not charging.",
            )
            .assertExists()
        compose.onAllNodesWithText("The lyrics models", substring = true).assertCountEquals(0)
    }

    @Test
    fun oneWaitingSongIsInTheSingular() {
        openSync(mainState().copy(progress = null, waitingForAlignment = 1))
        compose.onNodeWithText("1 song is waiting for timing.").assertExists()
    }

    @Test
    fun withNoSongWaitingTheDialogSaysSoInsteadOfACount() {
        openSync(mainState().copy(progress = null, waitingForAlignment = 0))
        compose.onNodeWithText("No song is waiting for timing yet.").assertExists()
        compose.onAllNodesWithText("are waiting for timing", substring = true).assertCountEquals(0)
    }

    @Test
    fun withTheModelsMissingTheDialogSaysAlignmentNeedsThem() {
        val models = notice(SetupStep.MODELS, Fix.DownloadModels(441_000_000L, true, false))
        openSync(mainState().copy(progress = null, notices = listOf(models)))
        compose
            .onNodeWithText(
                "The lyrics models are not downloaded. Timing needs them, so only the search for new songs and the lookups run.",
            )
            .assertExists()
    }

    @Test
    fun withTheBatterySettingMissingTheDialogSaysNothingWillBeAligned() {
        openSync(mainState().copy(progress = null, notices = listOf(notice(SetupStep.BATTERY))))
        compose
            .onNodeWithText("Nothing will be timed: the battery setting “Unrestricted” is missing.")
            .assertExists()
    }

    @Test
    fun withSyncedLyricsSwitchedOffTheDialogSaysOnlyTheSearchRuns() {
        openSync(mainState().copy(progress = null, lyricsWanted = false))
        compose
            .onNodeWithText(
                "Synced lyrics are switched off in the bar, so only the search for new songs, their tags and covers runs.",
            )
            .assertExists()
    }

    @Test
    fun theDialogSaysThatTheBpmAndTheQualityNeedTheCharger() {
        openSync(mainState().copy(progress = null))
        compose
            .onNodeWithText(
                "BPM and quality are checked only while the phone is charging. Without the charger they are left out.",
            )
            .assertExists()
    }

    @Test
    fun withTheBpmOffTheBarTheDialogNamesOnlyTheQuality() {
        openSync(mainState().copy(progress = null, bpmWanted = false))
        compose.onAllNodesWithText("BPM and", substring = true).assertCountEquals(0)
        compose
            .onNodeWithText(
                "The quality is checked only while the phone is charging. Without the charger it is left out.",
            )
            .assertExists()
    }

    @Test
    fun atTheBatteryFloorWithoutPowerTheDialogSaysNothingStartsInsteadOfWhereItStops() {
        lowWithoutCharger = true
        openSync(mainState().copy(progress = null))
        compose
            .onNodeWithText(
                "At 20 % battery or less the app without the charger only looks for new songs. It fetches no lyrics, tags or covers and times nothing.",
            )
            .assertExists()
        compose
            .onAllNodesWithText("The app stops when the battery", substring = true)
            .assertCountEquals(0)
    }

    @Test
    fun aboveTheBatteryFloorTheDialogSaysWhereTheRunStops() {
        openSync(mainState().copy(progress = null))
        compose.onAllNodesWithText("At 20 % battery or less", substring = true).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanDialogSaysWhatNeedsTheChargerAndWhatHappensAtTheFloor() {
        openGermanSync(mainState().copy(progress = null))
        compose
            .onNodeWithText(
                "BPM und Qualität prüft die App nur, während das Handy lädt. Ohne Ladegerät bleiben sie aus.",
            )
            .assertExists()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanDialogWithTheBpmOffNamesOnlyTheQuality() {
        openGermanSync(mainState().copy(progress = null, bpmWanted = false))
        compose
            .onNodeWithText(
                "Die Qualität prüft die App nur, während das Handy lädt. Ohne Ladegerät bleibt sie aus.",
            )
            .assertExists()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanDialogAtTheBatteryFloorSaysNothingStarts() {
        lowWithoutCharger = true
        openGermanSync(mainState().copy(progress = null))
        compose
            .onNodeWithText(
                "Bei 20 % Akku oder weniger sucht die App ohne Ladegerät nur nach neuen Songs. Songtexte, Tags und Cover holt sie nicht, und getaktet wird auch nichts.",
            )
            .assertExists()
    }

    @Test
    fun whenNothingIsMissingTheDialogHasNoSuchSentence() {
        openSync(mainState().copy(progress = null))
        compose.onAllNodesWithText("Nothing will be timed", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("switched off", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText("not downloaded", substring = true).assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanDialogNamesWhatIsMissing() {
        show(
            mainState()
                .copy(
                    progress = null,
                    notices = listOf(notice(SetupStep.BATTERY)),
                    lyricsWanted = false,
                ),
        )
        compose.onNodeWithContentDescription("Jetzt bearbeiten").performClick()
        compose
            .onNodeWithText("Nichts wird getaktet: Die Akkueinstellung „Uneingeschränkt“ fehlt.")
            .assertExists()
        compose
            .onNodeWithText(
                "Synchronisierte Songtexte sind in der Messlatte ausgeschaltet, deshalb läuft nur die Suche nach neuen Songs, ihren Tags und Covern.",
            )
            .assertExists()
    }

    @Test
    fun startStartsTheRunAndClosesTheDialog() {
        openSync()
        compose.onNodeWithText("Start").performClick()
        assertEquals(1, syncs)
        compose.onAllNodesWithText("Each song takes", substring = true).assertCountEquals(0)
    }

    @Test
    fun cancelClosesTheDialogWithoutStarting() {
        openSync()
        compose.onAllNodesWithText("Cancel")[0].performClick()
        assertEquals(0, syncs)
        compose.onAllNodesWithText("Each song takes", substring = true).assertCountEquals(0)
    }

    @Test
    fun whileAnAlignmentRunsTheDialogSaysSoAndOffersNothingToStart() {
        openSync(mainState())
        compose.onNodeWithText("Lyrics are being timed right now.", substring = true).assertExists()
        compose.onAllNodesWithText("Start").assertCountEquals(0)
        compose.onNodeWithText("Close").performClick()
        assertEquals(0, syncs)
        compose
            .onAllNodesWithText("Lyrics are being timed right now.", substring = true)
            .assertCountEquals(0)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanDialogSpeaksGerman() {
        val models = notice(SetupStep.MODELS, Fix.DownloadModels(441_000_000L, true, false))
        show(mainState().copy(progress = null, notices = listOf(models), waitingForAlignment = 2))
        compose.onNodeWithContentDescription("Jetzt bearbeiten").performClick()
        compose.onNodeWithText("2 Songs warten auf die Taktung.").assertExists()
        compose
            .onNodeWithText("Bei 20 % Akku hört die App auf, wenn das Handy nicht lädt.")
            .assertExists()
        compose
            .onNodeWithText("Songtext-Modelle sind nicht heruntergeladen", substring = true)
            .assertExists()
        compose.onNodeWithText("Starten").assertExists()
        compose.onAllNodesWithText("Abbrechen")[0].performClick()
    }

    @Test
    fun theDarkThemeDrawsTheSameTexts() {
        show(mainState(), dark = true)
        compose.onAllNodesWithText("Teardrop").assertCountEquals(2)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanListSpeaksGerman() {
        val state =
            mainState()
                .copy(
                    notices = listOf(notice(SetupStep.BATTERY)),
                    waitingForAlignment = 1,
                    existing =
                        ExistingPart(true, ExistingSummary(724, 310, BarItem.MOOD), emptyList()),
                )
        show(state)
        compose.onNodeWithText("Deine Songs").assertExists()
        compose.onNodeWithContentDescription("Nur Songs mit Lücken").assertExists()
        compose.onNodeWithText("Diese Woche").assertExists()
        compose.onNodeWithText("Letzte Woche").assertExists()
        compose.onNodeWithText("3 Songs").assertExists()
        compose.onNodeWithContentDescription("Songtexte takten · 1 von 3").assertExists()
        compose.onNodeWithText("Abbrechen").assertExists()
        compose.onNodeWithText("Fehlt: Stimmung, BPM").assertExists()
        compose.onNodeWithContentDescription("Erfüllt die Messlatte").assertExists()
        compose.onNodeWithText("Songtext: wartet auf Taktung").assertExists()
        compose.onNodeWithText("Songtext: nichts gefunden · neue Suche am 9. Dez.").assertExists()
        compose.onNodeWithText("Unbekannter Interpret").assertExists()
        compose
            .onNodeWithText("724 Songs · 310 erfüllen die Messlatte · häufigste Lücke: Stimmung")
            .assertExists()
        compose.onNodeWithText("Akkueinstellung nötig").assertExists()
        compose.onNodeWithText("1 Song wartet auf die Taktung seines Songtexts.").assertExists()
        compose.onNodeWithText("Beheben").assertExists()
        compose
            .onNodeWithContentDescription("8 von 11 Punkten der Messlatte erfüllt")
            .assertExists()
    }

    @Test
    fun withoutStepsOfALastRunTheListDoesNotOfferToTakeItBack() {
        show(mainState().copy(progress = null))
        compose.onAllNodesWithContentDescription("Undo the last run").assertCountEquals(0)
    }

    @Test
    fun theLastRunIsTakenBackOnlyAfterTheDialogNamedItsSongs() {
        show(mainState().copy(progress = null, lastRunSongs = 12))
        compose.onNodeWithContentDescription("Undo the last run").performClick()
        compose.onNodeWithText("Undo the last run?").assertExists()
        compose
            .onNodeWithText(
                "12 songs become what they were before the last run. The app then leaves " +
                    "them alone until you tap Start over on them.",
            )
            .assertExists()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(0, lastRuns)
        compose.onNodeWithContentDescription("Undo the last run").performClick()
        assertEquals(2, asks)
        compose.onNodeWithText("Undo").performClick()
        assertEquals(1, lastRuns)
        compose.onAllNodesWithText("Undo the last run?").assertCountEquals(0)
    }

    @Test
    fun whatBecameOfTheLastRunIsSaidInOneLine() {
        show(mainState().copy(progress = null, lastRunResult = LastRunResult(12, 1)))
        compose.onNodeWithText("12 songs undone, 1 could not be").assertExists()
    }

    @Test
    fun aLastRunThatWentBackWholeSaysOnlyThat() {
        show(mainState().copy(progress = null, lastRunResult = LastRunResult(1, 0)))
        compose.onNodeWithText("1 song undone").assertExists()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theLastRunIsInGermanToo() {
        show(
            mainState()
                .copy(progress = null, lastRunSongs = 1, lastRunResult = LastRunResult(3, 2)),
        )
        compose
            .onNodeWithText("3 Songs rückgängig gemacht, 2 ließen sich nicht rückgängig machen")
            .assertExists()
        compose.onNodeWithContentDescription("Letzten Lauf rückgängig machen").performClick()
        compose.onNodeWithText("Letzten Lauf rückgängig machen?").assertExists()
    }

    @Test
    fun theCurrentGroupIsLargeCardsEverythingElseCompactRows() {
        show(mainState().copy(progress = null))
        // This week: card titles and the larger header.
        assertEquals(22.sp, sizeOf("Blinding Lights"))
        assertEquals(24.sp, sizeOf("This week"))
        // Last week: compact rows under a smaller header.
        assertEquals(16.sp, sizeOf("Around the World"))
        assertEquals(18.sp, sizeOf("Last week"))
        // Both keep the strip's own target and every text.
        compose.onNodeWithText("The Weeknd").assertExists()
        compose.onNodeWithText("Daft Punk").assertExists()
        compose.onAllNodes(hasClickLabel("What the marks mean"))[0].assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun aLargeCardOpensItsSongAndItsStripOpensTheMarks() {
        show(mainState().copy(progress = null))
        compose.onNodeWithText("Blinding Lights").clickTopLeft()
        assertEquals(listOf(TestRows.uri(2)), opened)
        compose.onAllNodes(hasClickLabel("What the marks mean"))[1].performClick()
        compose.onNodeWithText("Legend").assertExists()
    }

    @Test
    fun theExistingSongsUnfoldedAreCompactRows() {
        val existing =
            ExistingPart(
                false,
                ExistingSummary(1, 0, BarItem.MOOD),
                listOf(SongGroup(GroupLabel.ThisWeek, listOf(row(9, "Old one", "Someone")))),
            )
        show(mainState().copy(progress = null, newSongs = emptyList(), existing = existing))
        assertEquals(16.sp, sizeOf("Old one"))
        assertEquals(18.sp, sizeOf("This week"))
    }

    private fun showNote(written: List<ChangedPart>, vararg not: NotWritten) =
        show(
            mainState()
                .copy(
                    progress = null,
                    ownersNote =
                        OwnersNote(TestRows.uri(1), "Gravity", OwnersResult(written, not.toList())),
                ),
        )

    @Test
    fun theOwnersCoverChangeIsOneLine() {
        showNote(listOf(ChangedPart.COVER))
        compose.onNodeWithText("Gravity: cover changed").assertExists()
    }

    @Test
    fun theOwnersLineNamesEverythingThatChanged() {
        showNote(listOf(ChangedPart.COVER, ChangedPart.MARKED_EXPLICIT))
        compose.onNodeWithText("Gravity: cover changed, marked as explicit").assertExists()
    }

    @Test
    fun theOwnersTempoIsNamedWrittenOrNot() {
        showNote(
            listOf(ChangedPart.BPM),
            NotWritten(listOf(ChangedPart.BPM), NotWrittenWhy.GONE),
        )
        compose
            .onNodeWithText(
                "Gravity: BPM changed\nGravity: the BPM could not be written: the file is gone",
            )
            .assertExists()
    }

    @Test
    @Config(qualifiers = "de")
    fun theOwnersLineInGerman() {
        showNote(listOf(ChangedPart.UNMARKED_EXPLICIT))
        compose.onNodeWithText("Gravity: nicht mehr als explizit markiert").assertExists()
    }

    @Test
    fun aCoverThatCouldNotBeWrittenSaysWhy() {
        showNote(emptyList(), NotWritten(listOf(ChangedPart.COVER), NotWrittenWhy.CHANGED))
        compose
            .onNodeWithText(
                "Gravity: the cover could not be written: the file changed in the meantime",
            )
            .assertExists()
    }

    @Test
    fun aMarkThatWasWrittenWithoutItsCoverSaysBoth() {
        showNote(
            listOf(ChangedPart.MARKED_EXPLICIT),
            NotWritten(listOf(ChangedPart.COVER), NotWrittenWhy.NO_PICTURE),
        )
        compose
            .onNodeWithText(
                "Gravity: marked as explicit\n" +
                    "Gravity: the cover could not be written: the picture could not be fetched or read",
            )
            .assertExists()
    }

    @Test
    fun severalPartsThatCouldNotBeWrittenAreOneReason() {
        showNote(
            emptyList(),
            NotWritten(
                listOf(ChangedPart.COVER, ChangedPart.MARKED_EXPLICIT),
                NotWrittenWhy.GONE,
            ),
        )
        compose
            .onNodeWithText("Gravity: the changes could not be written: the file is gone")
            .assertExists()
    }

    @Test
    fun theMatchTheOwnerChoseIsNamedWrittenOrNot() {
        showNote(
            listOf(ChangedPart.NAME, ChangedPart.ALBUM),
            NotWritten(listOf(ChangedPart.ALBUM), NotWrittenWhy.GONE),
        )
        compose
            .onNodeWithText(
                "Gravity: name changed, album details changed\n" +
                    "Gravity: the changes could not be written: the file is gone",
            )
            .assertExists()
    }
}
