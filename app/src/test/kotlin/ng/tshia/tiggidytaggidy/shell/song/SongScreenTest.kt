package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.DeclinedNo
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.TakeBackResult
import ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.hasClickLabel
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.parts.ButtonWeight
import ng.tshia.tiggidytaggidy.shell.parts.StripFill
import ng.tshia.tiggidytaggidy.shell.parts.assertWeight
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SongScreenTest {
    @get:Rule val compose = createComposeRule()

    private var backs = 0
    private var retries = 0

    private var takeBacks = 0

    private fun show(
        state: SongState,
        dark: Boolean = false,
        withCover: Boolean = false,
        undoResult: TakeBackResult? = null,
        undoneStepAt: Long? = null,
        beingAligned: Boolean = false,
    ) {
        val cover =
            if (withCover) Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).asImageBitmap()
            else null
        compose.setContent {
            TiggidyTheme(darkTheme = dark) {
                SongScreen(
                    state,
                    cover,
                    onBack = { backs++ },
                    onStartOver = { retries++ },
                    undoResult = undoResult,
                    undoneStepAt = undoneStepAt,
                    onTakeBack = { takeBacks++ },
                    beingAligned = beingAligned,
                )
            }
        }
    }

    @Test
    fun aSyncedSongShowsItsTagsItsLyricsAndItsQuality() {
        show(songState(teardrop()))
        compose.onAllNodesWithText("Teardrop").assertCountEquals(2)
        compose.onAllNodesWithText("Massive Attack").assertCountEquals(2)
        compose.onNodeWithText("Mezzanine").assertExists()
        compose.onNodeWithText("Album artist").assertExists()
        compose.onNodeWithText("1998").assertExists()
        compose.onNodeWithText("3").assertExists()
        compose.onNodeWithText("Trip Hop").assertExists()
        // In the tags' card, and under the cover (the swipe's first page, SPEC-cover 12).
        compose.onAllNodesWithText("1200 × 1200 px").assertCountEquals(2)
        compose.onNodeWithText("38 lines, 37 timed").assertExists()
        compose.onNodeWithText("Synced lyrics").assertExists()
        compose.onNodeWithText("Quality").assertExists()
        compose.onNodeWithText("Top").assertExists()
        compose.onNodeWithText(" · FLAC 16 bit / 44.1 kHz").assertExists()
        compose
            .onNodeWithText("Damage and fake quality: cannot be checked for this format.")
            .assertExists()
        compose.onAllNodesWithText("Start over").assertCountEquals(0)
    }

    @Test
    fun theMissingValuesAreSaidAndTheMarksAreOnlyThereForItemsOnTheBar() {
        show(songState(teardrop()))
        compose.onAllNodesWithText("Missing").assertCountEquals(3)
        compose.onAllNodesWithContentDescription("Met").assertCountEquals(8)
        // The app fills every item of the bar now, the genre and the mood too (SPEC-genre-mood).
        compose
            .onAllNodesWithContentDescription(
                "Missing. The app tried and cannot add it for this file.",
            )
            .assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Missing").assertCountEquals(2)
        compose.onNodeWithContentDescription("9 of 11").assertExists()
    }

    @Test
    fun aDeclinedItemHasItsOwnDotAndNoGapPill() {
        // SPEC-standings 3, 4: the mood of Teardrop is declined; the BPM is still a gap.
        val row = teardrop()
        val no =
            DeclinedNo(
                row.uri,
                SuggestionItem.MOOD,
                SuggestionPlans.said(row, SuggestionItem.MOOD) ?: "",
            )
        show(songState(row, declined = listOf(no)))
        compose.onAllNodesWithContentDescription("Declined by you").assertCountEquals(1)
        compose.onAllNodesWithText("Gap").assertCountEquals(1)
        // Declined is no unmet item: the summary counts it as the strip's fourth mark.
        compose.onAllNodesWithContentDescription("Missing").assertCountEquals(1)
    }

    @Test
    fun anItemDroppedFromTheBarHasNoMarkButKeepsItsValue() {
        val settings =
            SettingsSnapshot(barItems = SettingsSnapshot().barItems - BarItem.MOOD - BarItem.BPM)
        show(songState(teardrop(), settings = settings))
        compose
            .onAllNodesWithContentDescription(
                "Missing. The app tried and cannot add it for this file.",
            )
            .assertCountEquals(0)
        compose.onAllNodesWithText("Missing").assertCountEquals(3)
        compose.onNodeWithContentDescription("9 of 9 · meets the bar").assertExists()
    }

    @Test
    fun theStripOpensTheSheetOfMarksAndItClosesAgain() {
        show(songState(missingLyrics()))
        val strip = hasClickLabel("Explain the marks")
        compose.onNode(strip).assertHeightIsAtLeast(48.dp)
        compose.onAllNodesWithText("Legend").assertCountEquals(0)
        compose.onNode(strip).performClick()
        compose.onNodeWithText("Legend").assertExists()
        // The button may lie below the edge while the sheet is half open.
        compose.onNodeWithText("Close").performSemanticsAction(SemanticsActions.OnClick)
        compose.onAllNodesWithText("Legend").assertCountEquals(0)
    }

    @Test
    fun theDetailsUnfoldFromTheQualityCard() {
        show(songState(teardrop()))
        compose.onAllNodesWithText("Sample rate").assertCountEquals(0)
        compose.onNodeWithContentDescription("Show details").performClick()
        compose.onNodeWithContentDescription("Hide details").assertExists()
        val size =
            Formatter.formatShortFileSize(RuntimeEnvironment.getApplication(), TestRows.stamp.size)
        for (text in
            listOf(
                "Format",
                "Codec",
                "Bitrate",
                "884 kbps",
                "Sample rate",
                "44.1 kHz",
                "Bit depth",
                "16 bit",
                "Channels",
                "2 (stereo)",
                "Duration",
                "3:35",
                "File size",
                size,
                "Path",
                "Music/Massive Attack/Mezzanine/file1.flac",
            )) {
            compose.onNodeWithText(text).assertExists()
        }
        // The format's name and the codec are both "FLAC"; the MIME type itself is not shown.
        compose.onAllNodesWithText("FLAC").assertCountEquals(2)
        compose.onAllNodesWithText("audio/flac").assertCountEquals(0)
        compose.onNodeWithContentDescription("Hide details").performClick()
        compose.onAllNodesWithText("Sample rate").assertCountEquals(0)
    }

    @Test
    fun theSyncedLinesUnfoldAndUntimedOnesHaveNoTime() {
        show(songState(teardrop()))
        compose.onNodeWithText("Line 2").assertExists()
        compose.onAllNodesWithText("Line 3").assertCountEquals(0)
        compose.onNodeWithText("0:39.2").assertExists()
        compose.onNodeWithText("Show all 38 lines").performClick()
        compose.onNodeWithText("Line 3").assertExists()
        compose.onNodeWithText("—").assertExists()
        compose.onNodeWithText("Show fewer lines").performClick()
        compose.onAllNodesWithText("Line 3").assertCountEquals(0)
    }

    @Test
    fun aSongWithThreeLinesNeedsNoUnfolding() {
        val row = teardrop().copy(syncedLines = teardrop().syncedLines!!.take(3))
        show(songState(row))
        compose.onNodeWithText("3 lines, 3 timed").assertExists()
        compose.onAllNodesWithText("Show all 3 lines").assertCountEquals(0)
    }

    /** Opens the menu and gives its "Start over" entry (SPEC-standings 22). */
    private fun startOverEntry(): SemanticsNodeInteraction {
        compose.onNodeWithTag(SONG_MORE).performClick()
        return compose.onNodeWithTag(SONG_START_OVER)
    }

    private fun missingLyrics() =
        teardrop().copy(lyrics = LyricsStatus.NONE, syncedLines = null, plainText = null)

    @Test
    fun aWaitingSongShowsItsStateWithoutRetry() {
        show(songState(missingLyrics(), Memory.Waiting("text")))
        compose.onNodeWithText("Waiting for timing").assertExists()
        compose.onAllNodesWithText("Start over").assertCountEquals(0)
        // The lyrics, the BPM and the mood, which the app all fills.
        compose.onAllNodesWithContentDescription("Missing").assertCountEquals(3)
    }

    @Test
    fun aSongWithNothingFoundSaysWhenItIsAskedAgainAndOffersRetry() {
        val memory = Memory.NoLyrics(1u, LocalDate.of(2026, 12, 2).toEpochDay())
        show(songState(missingLyrics(), memory))
        compose.onNodeWithText("Nothing found · looked up again on Dec 9").assertExists()
        startOverEntry().performClick()
        // It asks first, and says what is lost (SPEC-standings 25).
        assertEquals(0, retries)
        compose.onNodeWithText("Start over with this song?").assertExists()
        compose.onNodeWithText("What you declined stays declined.", substring = true).assertExists()
        compose
            .onNodeWithTag(SONG_START_OVER_CONFIRM)
            .assertWeight(ButtonWeight.FINAL)
            .performClick()
        assertEquals(1, retries)
        compose.onAllNodesWithText("Start over with this song?").assertCountEquals(0)
    }

    @Test
    fun cancellingTheQuestionForgetsNothing() {
        show(songState(missingLyrics(), Memory.Failed))
        startOverEntry().performClick()
        compose.onNodeWithTag(SONG_START_OVER_CANCEL).performClick()
        assertEquals(0, retries)
        compose.onAllNodesWithText("Start over with this song?").assertCountEquals(0)
    }

    @Test
    fun theMenuHasNoStartOverForASongWithItsLyricsAndACleanMemory() {
        // Nothing found, failed, taken back and not recognised offer it (RememberedMissesTest);
        // a song with its lyrics and a clean memory has no menu at all.
        show(songState(teardrop()))
        compose.onAllNodesWithTag(SONG_MORE).assertCountEquals(0)
    }

    @Test
    fun theMenuHasNoStartOverForAWaitingSong() {
        show(songState(missingLyrics(), Memory.Waiting("text")))
        compose.onAllNodesWithTag(SONG_MORE).assertCountEquals(0)
    }

    @Test
    fun theMenuHasNoStartOverForAQueuedSong() {
        show(songState(missingLyrics(), Memory.New, queued = true))
        compose.onAllNodesWithTag(SONG_MORE).assertCountEquals(0)
    }

    @Test
    fun aSongThatIsNotAskedAnyMoreJustSaysNothingFound() {
        show(songState(missingLyrics(), Memory.NoLyrics(3u, 20_000)))
        compose.onNodeWithText("Nothing found").assertExists()
        startOverEntry().assertExists()
    }

    @Test
    fun aFailedSongOffersRetryAndAQueuedOneDoesNot() {
        show(songState(missingLyrics(), Memory.Failed))
        compose.onNodeWithText("Failed").assertExists()
        startOverEntry().assertExists()
    }

    @Test
    fun aQueuedSongSaysSo() {
        show(songState(missingLyrics(), Memory.New, queued = true))
        compose.onNodeWithText("Queued for the next run").assertExists()
        compose.onAllNodesWithText("Start over").assertCountEquals(0)
    }

    @Test
    fun theOtherKindsOfLyricsHaveTheirWords() {
        show(songState(missingLyrics().copy(lyrics = LyricsStatus.INSTRUMENTAL)))
        compose.onNodeWithText("Instrumental").assertExists()
    }

    @Test
    fun plainLyricsAreListedWithoutTimes() {
        show(
            songState(missingLyrics().copy(lyrics = LyricsStatus.PLAIN, plainText = "alpha\nbeta")),
        )
        compose.onNodeWithText("Plain lyrics, not synced").assertExists()
        compose.onNodeWithText("alpha").assertExists()
        compose.onNodeWithText("beta").assertExists()
    }

    @Test
    fun aSongBeingAlignedShowsTheLoadingIndicatorBesideItsLyricsLine() {
        // SPEC-expressive-look, 6: the app waits without knowing how long.
        show(songState(missingLyrics()), beingAligned = true)
        compose
            .onNodeWithContentDescription("Being timed now")
            .assertWidthIsEqualTo(32.dp)
            .assertHeightIsEqualTo(32.dp)
    }

    @Test
    fun aSongNotBeingAlignedShowsNoLoadingIndicator() {
        show(songState(missingLyrics()))
        compose.onNodeWithContentDescription("Being timed now").assertDoesNotExist()
    }

    @Test
    fun aSongWithoutLyricsSaysNoLyrics() {
        show(songState(missingLyrics()))
        compose.onNodeWithText("No lyrics").assertExists()
    }

    @Test
    fun theQualityCardHasAWordPerLight() {
        val ok =
            teardrop()
                .copy(
                    file = FileFacts(Codec.MP3, 192u, 44_100u, null, 1u.toUByte()),
                    light = Light.YELLOW,
                )
        show(songState(ok))
        compose.onNodeWithText("OK").assertExists()
        compose.onNodeWithText(" · MP3 192 kbps").assertExists()
    }

    @Test
    fun aLowQualityLooksLowAndAnUnknownCodecIsOther() {
        val low =
            TestRows.bare(2)
                .copy(title = "Low", file = FileFacts(Codec.OTHER, null, null, null, 6u.toUByte()))
        show(songState(low))
        compose.onAllNodesWithText("Low").assertCountEquals(3)
        compose.onNodeWithText(" · Other").assertExists()
        compose.onNodeWithContentDescription("Show details").performClick()
        compose.onNodeWithText("6").assertExists()
        compose.onAllNodesWithText("—").assertCountEquals(3)
    }

    @Test
    fun aSongWithoutTagsHasItsFileNameAndNoCover() {
        show(songState(TestRows.bare(3).copy(displayName = "track07_final.mp3")))
        compose.onNodeWithText("track07_final.mp3").assertExists()
        compose.onNodeWithText("Unknown artist").assertExists()
    }

    @Test
    fun aCoverWithoutASizeIsStillCountedAsThere() {
        show(songState(teardrop().copy(cover = CoverInfo(null, null, "image/png"))))
        compose.onNodeWithText("Size not known").assertExists()
    }

    @Test
    fun backAndTheCoverAreThere() {
        show(songState(teardrop()), dark = true, withCover = true)
        compose.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }

    @Test
    fun theMonoAndMultichannelCounts() {
        val mono =
            teardrop()
                .copy(file = FileFacts(Codec.FLAC, 500u, 96_000u, 24u.toUByte(), 1u.toUByte()))
        show(songState(mono.copy(origin = Origin.BACKLOG)))
        compose.onNodeWithContentDescription("Show details").performClick()
        compose.onNodeWithText("1 (mono)").assertExists()
        compose.onNodeWithText("96 kHz").assertExists()
    }

    /** A file the quality check fails: the one item of the bar the app cannot fill. */
    private fun lowQuality() =
        teardrop().copy(file = FileFacts(Codec.MP3, 64u, 44_100u, null, 2u.toUByte()))

    @Test
    fun aQualityTheAppCannotFillIsSaidInTheStrip() {
        show(songState(lowQuality()))
        compose
            .onNodeWithContentDescription("8 of 11 · sound quality is low", substring = true)
            .assertExists()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun aQualityTheAppCannotFillIsSaidInGerman() {
        show(songState(lowQuality()))
        compose
            .onNodeWithContentDescription("Klangqualität ist niedrig", substring = true)
            .assertExists()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theGermanSongScreenSpeaksGerman() {
        val memory = Memory.NoLyrics(1u, LocalDate.of(2026, 12, 2).toEpochDay())
        show(songState(missingLyrics(), memory))
        compose.onNodeWithContentDescription("Zurück").assertExists()
        compose.onNodeWithText("Album-Interpret").assertExists()
        compose.onAllNodesWithText("Fehlt").assertCountEquals(3)
        compose.onNodeWithText("Nichts gefunden · neue Suche am 9. Dez.").assertExists()
        startOverEntry().assertExists()
        compose.onNodeWithText("Neu beginnen").assertExists()
        compose.onNodeWithText("Top").assertExists()
        compose
            .onNodeWithText("Beschädigung und Fake-Qualität: für dieses Format nicht prüfbar.")
            .assertExists()
        compose.onNodeWithContentDescription("Details anzeigen").performClick()
        compose.onNodeWithText("Abtastrate").assertExists()
        compose.onNodeWithText("44,1 kHz").assertExists()
        compose.onNodeWithText("2 (Stereo)").assertExists()
        compose.onNodeWithContentDescription("8 von 11").assertExists()
    }

    @Test
    fun aSongWithoutAStepOffersNoUndo() {
        show(songState(teardrop()))
        compose.onAllNodesWithText("Undo change").assertCountEquals(0)
        compose.onAllNodesWithText("Undo").assertCountEquals(0)
    }

    @Test
    fun theUndoCardOfTheStateIsDrawnInTheScreen() {
        show(
            songState(
                teardrop(),
                undoWrittenAt = STEP_AT,
                undoCard =
                    undoCardOf(
                        textItem(
                            ng.tshia.tiggidytaggidy.library.ChangeItem.ALBUM,
                            "Old",
                            "Mezzanine",
                        ),
                    ),
            ),
        )
        compose.onNodeWithText("The app changed this file on Dec 3, 2026.").assertExists()
        compose.onNodeWithText("Before: Old").assertExists()
        compose.onNodeWithText("After: Mezzanine").assertExists()
    }

    @Test
    fun aSongTheAppWroteOffersToTakeTheChangeBackAndAsksOnce() {
        // 3 December 2026, noon UTC.
        show(songState(teardrop(), undoWrittenAt = 1_796_299_200_000))
        compose.onNodeWithText("The app changed this file on Dec 3, 2026.").assertExists()
        compose
            .onNodeWithText("Undo change")
            .assertWeight(ButtonWeight.LEVEL)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        compose.onNodeWithText("Undo the change?").assertExists()
        compose.onNodeWithText("The file becomes what it was before Dec 3, 2026.").assertExists()
        assertEquals(0, takeBacks)
        compose.onNodeWithText("Cancel").performClick()
        compose.onAllNodesWithText("Undo the change?").assertCountEquals(0)
        assertEquals(0, takeBacks)
        compose.onNodeWithText("Undo change").performClick()
        compose
            .onNode(hasText("Undo") and hasAnyAncestor(isDialog()))
            .assertWeight(ButtonWeight.FINAL)
            .performClick()
        assertEquals(1, takeBacks)
        compose.onAllNodesWithText("Undo the change?").assertCountEquals(0)
    }

    @Test
    fun everyResultOfTakingBackIsSaid() {
        val texts =
            mapOf(
                TakeBackResult.TAKEN_BACK to "Undone: the change of Dec 3, 2026.",
                TakeBackResult.CHANGED_OUTSIDE to
                    "The file was changed outside the app, it cannot be undone.",
                TakeBackResult.NO_ROOM to "Not enough storage to undo the change.",
                TakeBackResult.FAILED to "Could not be undone.",
                TakeBackResult.NOTHING to "Could not be undone.",
                TakeBackResult.BUSY to
                    "The app is working on songs right now. Try again afterwards.",
            )
        var result by mutableStateOf<TakeBackResult?>(null)
        compose.setContent {
            TiggidyTheme {
                SongScreen(
                    songState(teardrop()),
                    null,
                    onBack = {},
                    undoResult = result,
                    // 3 December 2026, noon UTC.
                    undoneStepAt = 1_796_299_200_000,
                )
            }
        }
        for ((value, text) in texts) {
            result = value
            compose.onNodeWithText(text).assertExists()
        }
    }

    @Test
    fun aSongTakenBackSaysThatTheAppLeavesItAloneAndOffersRetry() {
        show(songState(missingLyrics(), Memory.Failed, takenBack = true))
        compose.onNodeWithText("Undone. The app leaves this song alone.").assertExists()
        startOverEntry().assertExists()
    }

    @Test
    fun theLyricsLineIsInTheErrorColourOnlyWhereTheLyricsWentWrong() {
        var state by mutableStateOf(songState(teardrop()))
        var error = Color.Unspecified
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                error = MaterialTheme.colorScheme.error
                SongScreen(state, null, onBack = {}, onStartOver = {})
            }
        }
        fun isError(text: String): Boolean {
            val results = mutableListOf<TextLayoutResult>()
            val node = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            val _ = node.config[SemanticsActions.GetTextLayoutResult].action!!(results)
            return results.single().layoutInput.style.color == error
        }
        assertFalse(isError("38 lines, 37 timed"))
        // A clean-up taken back: the lyrics are in the file, and Start over is there for the rest.
        state = songState(teardrop(), Memory.Failed, takenBack = true)
        startOverEntry().assertExists()
        assertFalse(isError("38 lines, 37 timed"))
        state = songState(missingLyrics(), Memory.Failed, takenBack = true)
        assertFalse(isError("Undone. The app leaves this song alone."))
        state = songState(missingLyrics(), Memory.Failed)
        assertTrue(
            isError(RuntimeEnvironment.getApplication().getString(R.string.song_lyrics_failed)),
        )
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theUndoIsInGermanToo() {
        show(
            songState(
                missingLyrics(),
                Memory.Failed,
                takenBack = true,
                undoWrittenAt = 1_796_299_200_000,
            ),
            undoResult = TakeBackResult.CHANGED_OUTSIDE,
        )
        compose.onNodeWithText("Die App hat diese Datei am 3. Dez. 2026 geändert.").assertExists()
        compose.onNodeWithText("Änderung rückgängig machen").assertExists()
        compose
            .onNodeWithText("Rückgängig gemacht. Die App lässt diesen Song in Ruhe.")
            .assertExists()
        compose
            .onNodeWithText(
                "Die Datei wurde außerhalb der App geändert und lässt sich nicht rückgängig machen.",
            )
            .assertExists()
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theTakenBackStepIsNamedInGerman() {
        show(
            songState(teardrop(), undoWrittenAt = 1_796_385_600_000),
            undoResult = TakeBackResult.TAKEN_BACK,
            undoneStepAt = 1_796_299_200_000,
        )
        compose.onNodeWithText("Rückgängig gemacht: die Änderung vom 3. Dez. 2026.").assertExists()
    }

    private fun sizesOf(text: String): List<TextUnit> =
        compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().map {
            val results = mutableListOf<TextLayoutResult>()
            val _ = it.config[SemanticsActions.GetTextLayoutResult].action!!(results)
            results.single().layoutInput.style.fontSize
        }

    @Test
    fun theTitleIsHeroTypeAndTheArtistLarge() {
        show(songState(teardrop()))
        assertTrue(52.sp in sizesOf("Teardrop"))
        assertTrue(22.sp in sizesOf("Massive Attack"))
    }

    @Test
    fun aSongWithoutACoverSaysSoAndOneWithACoverDoesNot() {
        show(songState(TestRows.bare(3).copy(cover = null)))
        compose.onNodeWithText("No cover yet").assertExists()
    }

    @Test
    fun aSongWithACoverDoesNotSayNoCoverEvenWhileItLoads() {
        show(songState(teardrop()))
        compose.onAllNodesWithText("No cover yet").assertCountEquals(0)
        compose.onNodeWithContentDescription("Back").assertHeightIsAtLeast(56.dp)
    }

    @Test
    fun aMissingItemOfTheBarIsAGapAndOneOffTheBarIsNot() {
        show(songState(teardrop()))
        // Mood and BPM; the album artist is missing too, but is not on the bar.
        compose.onAllNodesWithText("Gap").assertCountEquals(2)
        compose.onAllNodesWithText("Missing").assertCountEquals(3)
    }

    @Test
    fun theFirstLyricLineIsTheLargestAndTheMainButtonsAre56dp() {
        show(songState(teardrop(), undoWrittenAt = 1_796_300_000_000L))
        assertEquals(listOf(26.sp), sizesOf("Line 0"))
        assertEquals(listOf(22.sp), sizesOf("Line 1"))
        assertEquals(listOf(22.sp), sizesOf("Line 2"))
        compose.onNodeWithText("Show all 38 lines").assertHeightIsAtLeast(56.dp)
        compose.onNodeWithText("Undo change").assertHeightIsAtLeast(56.dp)
    }

    @Test
    fun startOverIsAMenuEntryOfAtLeast48dp() {
        show(songState(missingLyrics(), Memory.Failed))
        startOverEntry().assertHeightIsAtLeast(48.dp)
    }

    @Test
    @Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
    fun theNewWordsAreInGermanToo() {
        show(songState(teardrop().copy(cover = null)))
        compose.onNodeWithText("Noch kein Cover").assertExists()
        compose.onAllNodesWithText("Lücke").assertCountEquals(3)
    }

    private fun stripFill() =
        compose
            .onAllNodes(SemanticsMatcher.keyIsDefined(StripFill))
            .fetchSemanticsNodes()
            .single()
            .config[StripFill]

    @Test
    fun onOpeningTheMetSegmentsFillOneAfterTheOther() {
        compose.mainClock.autoAdvance = false
        show(songState(teardrop()))
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        assertTrue("fill ${stripFill()}", stripFill() < 1f)
        compose.mainClock.advanceTimeBy(3_000)
        assertEquals(1f, stripFill())
    }

    @Test
    fun withAnimationsRemovedTheStripIsFullAtOnce() {
        Settings.Global.putFloat(
            RuntimeEnvironment.getApplication().contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f,
        )
        compose.mainClock.autoAdvance = false
        show(songState(teardrop()))
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        assertEquals(1f, stripFill())
    }

    @Test
    fun theCoverReachesUnderTheStatusBarAndBackStaysBelowIt() {
        // Owner, 2026-12-03: the bar above the cover was plain and did not show the cover.
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SongScreen(songState(teardrop()), null, onBack = {}, topInset = 30.dp)
            }
        }
        compose.onNodeWithTag("cover").assertTopPositionInRootIsEqualTo(0.dp)
        compose.onNodeWithContentDescription("Back").assertTopPositionInRootIsEqualTo(38.dp)
        compose.onNodeWithTag("status-scrim").assertHeightIsEqualTo(30.dp)
    }

    @Test
    fun theScrollingPartEndsAboveTheNavigationBarAndTheGroundGoesOn() {
        // Seen on the phone, 2026-12-04: in a cover's colours the shell's ground showed behind
        // the navigation bar. The screen now deals with the bottom inset itself.
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SongScreen(
                    songState(teardrop()),
                    null,
                    onBack = {},
                    modifier = Modifier.testTag("screen"),
                    bottomInset = 40.dp,
                )
            }
        }
        val screen = compose.onNodeWithTag("screen").fetchSemanticsNode().boundsInRoot
        val scrolling = compose.onNodeWithTag(SONG_SCROLL).fetchSemanticsNode().boundsInRoot
        val inset = with(compose.density) { 40.dp.toPx() }
        assertEquals(screen.bottom - inset, scrolling.bottom, 0.5f)
    }

    @Test
    fun theMenuLeavesTheSongOutAndOnlyAFileTheAppWritesCanBeAssigned() {
        var leftOut = 0
        var state by
            mutableStateOf(
                songState(teardrop()).copy(facts = listOf(SongFact.NotRecognised), writable = true),
            )
        compose.setContent {
            TiggidyTheme(darkTheme = false) {
                SongScreen(state, null, onBack = {}, onLeaveOut = { leftOut++ }, onAssign = {})
            }
        }
        compose.onNodeWithText("Assign song").assertExists()
        state = state.copy(writable = false)
        compose.onNodeWithText("Assign song").assertDoesNotExist()
        compose.onNodeWithTag(SONG_MORE).performClick()
        compose
            .onNodeWithText("No longer show it, no longer touch it. The file stays.", true)
            .assertExists()
        compose.onNodeWithTag(SONG_LEAVE_OUT).performClick()
        assertEquals(1, leftOut)
        compose.onNodeWithTag(SONG_LEAVE_OUT).assertDoesNotExist()
    }
}
