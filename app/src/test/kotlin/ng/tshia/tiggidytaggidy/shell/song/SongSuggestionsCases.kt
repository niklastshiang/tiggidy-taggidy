package ng.tshia.tiggidytaggidy.shell.song

import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import ng.tshia.tiggidytaggidy.cover.CoverOrigin
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.shell.owner.Accepted
import ng.tshia.tiggidytaggidy.shell.owner.ChangedPart
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/**
 * The card "Suggestions" of the song view (SPEC-suggestions 8; app-shell-74; drawing
 * `release7/song-manual.html`): what a line says, the ticks, the two taps and what becomes of each
 * result. It replaces the card of the names (SPEC-names 8). Run in both languages, with [words].
 */
abstract class SongSuggestionsCases : SongSuggestionsBase() {
    protected abstract val words: Words

    private fun line(label: String) = compose.onNode(isToggleable() and hasText(label))

    private val accept
        get() = compose.onNodeWithTag(SUGGESTIONS_ACCEPT)

    private val declineAll
        get() = compose.onNodeWithTag(SUGGESTIONS_DECLINE_ALL)

    private fun fiveLines() {
        waiting +=
            listOf(
                name("Nachtschicht"),
                genre("Synthpop", "Italo Disco"),
                cover(),
                lyrics(),
                year(),
            )
    }

    /** [text] stands once in the lines of the card (the tags' card below may say it too). */
    private fun inTheLines(text: String) =
        compose
            .onAllNodes(hasText(text) and hasAnyAncestor(isToggleable()), useUnmergedTree = true)
            .assertCountEquals(1)

    @Test
    fun everyItemIsALineOfBeforeAfterWithItsSourceAndKind() {
        fiveLines()
        show()
        val w = words
        compose.onNodeWithText(w.header).assertExists()
        for (text in
            listOf(
                w.title,
                w.mends,
                "Nachtschicht (Official Video)",
                "Nachtschicht",
                w.sourceCleaning,
                w.genre,
                w.fills,
                w.empty,
                "Synthpop; Italo Disco",
                w.sourceMusicBrainz,
                w.cover,
                "500\u00A0×\u00A0500\u00A0px",
                "1200\u00A0×\u00A01200\u00A0px",
                w.sourceCoverArchive,
                w.lyrics,
                w.none,
                w.synced,
                w.read42,
                w.sourceLrclib,
                w.year,
                w.differs,
                "2019",
                "2016",
                w.sourceSameAlbum,
            )) {}
    }

    @Test
    fun aCoverTheArchiveDoesNotHaveIsNotSaidToBeFromIt() {
        val w = words
        waiting += cover(source = CoverOrigin.OWN.source)
        show()
        inTheLines(w.sourceOwnCover)
        compose.onNodeWithText(w.sourceCoverArchive).assertDoesNotExist()
    }

    @Test
    fun aCoverOfTheAlbumsOtherSongSaysSo() {
        val w = words
        waiting += cover(source = CoverOrigin.ALBUM.source)
        show()
        inTheLines(w.sourceAlbumCover)
    }

    @Test
    fun fillsAndMendsAreTickedADifferenceIsNotAndTheCountSaysSo() {
        fiveLines()
        show()
        val w = words
        for (label in listOf(w.title, w.genre, w.cover, w.lyrics)) line(label).assertIsOn()
        line(w.year).assertIsOff()
        compose.onNodeWithText(w.ticked(4, 5)).assertExists()
        line(w.year).performClick()
        line(w.year).assertIsOn()
        compose.onNodeWithText(w.ticked(5, 5)).assertExists()
        line(w.title).performClick()
        line(w.title).assertIsOff()
        compose.onNodeWithText(w.ticked(4, 5)).assertExists()
    }

    @Test
    fun acceptIsOffWithNothingTickedAndDeclineAllStaysOn() {
        waiting += listOf(genre("Synthpop"), year())
        show()
        accept.assertIsEnabled()
        line(words.genre).performClick()
        compose.onNodeWithText(words.nothingTicked).assertExists()
        accept.assertIsNotEnabled()
        declineAll.assertIsEnabled()
        accept.performClick()
        assertEquals(emptyList<Any>(), taps.accepts)
    }

    @Test
    fun theTouchTargetsAreAtLeast48dp() {
        fiveLines()
        show()
        accept.assertHeightIsAtLeast(48.dp)
        declineAll.assertHeightIsAtLeast(48.dp)
        for (label in listOf(words.title, words.genre, words.cover, words.lyrics, words.year)) {
            line(label).assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithText(words.read42).assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun acceptHandsTheDeskWhatTheCardShowedAndHowItWasTicked() {
        fiveLines()
        show()
        val w = words
        line(w.year).performClick()
        line(w.genre).performClick()
        accept.performClick()
        compose.waitForIdle()
        val saw = taps.accepts.single()
        assertEquals(
            mapOf(
                SuggestionItem.NAME to waiting[0].after,
                SuggestionItem.GENRE to waiting[1].after,
                SuggestionItem.COVER to "sha-cover-1",
                SuggestionItem.LYRICS to waiting[3].after,
                SuggestionItem.YEAR to "2016",
            ),
            saw.keys,
        )
        assertEquals(
            setOf(
                SuggestionItem.NAME,
                SuggestionItem.COVER,
                SuggestionItem.LYRICS,
                SuggestionItem.YEAR,
            ),
            saw.ticked,
        )
        assertEquals(setOf(SuggestionItem.GENRE, SuggestionItem.YEAR), saw.touched)
        assertNull(saw.own)
        assertEquals(row.stamp, taps.stamps.single())
    }

    @Test
    fun declineAllHandsEveryLineAndLeavesTheOwnersUnsavedChangesWhereTheyAre() {
        fiveLines()
        waiting +=
            suggestion(
                SuggestionItem.BPM,
                ng.tshia.tiggidytaggidy.library.SuggestionKind.MENDS,
                "100",
                "measured",
            )
        show()
        compose.runOnIdle { controller.setTempo(TempoChoice(120).doubled()!!) }
        compose.waitForIdle()
        taps.answer = Accepted.AllDeclined(setOf(SuggestionItem.NAME), emptySet())
        declineAll.performClick()
        compose.waitForIdle()
        val saw = taps.declines.single()
        assertEquals(6, saw.keys.size)
        assertNull(saw.own)
        assertEquals(emptyList<Any>(), taps.accepts)
        // His own tempo is still his, and is written when he leaves, as before.
        compose.runOnIdle { controller.leave() }
        assertEquals(listOf(OwnersChoice(bpm = 240u)), kept)
    }

    @Test
    fun everyResultIsToldInAShortSentenceAndTheCardIsReadAgain() {
        fiveLines()
        show()
        for ((answer, text) in words.results) {
            val before = reads
            accept.assertIsEnabled()
            taps.answer = answer
            if (answer is Accepted.AllDeclined) declineAll.performClick() else accept.performClick()
            compose.waitForIdle()
            compose.onNodeWithText(text, substring = true).assertExists()
            assertTrue("the card is read again after $answer", reads > before)
        }
    }

    @Test
    fun aWrittenResultOffersTheUndoOnlyWhereTheViewDoes() {
        fiveLines()
        show()
        accept.performClick()
        compose.waitForIdle()
        compose.onNodeWithText(words.written, substring = true).assertExists()
        compose.onAllNodesWithText(words.undo, substring = true).assertCountEquals(0)
        undoWrittenAt = 1L
        taps.answer = Accepted.Written(setOf(SuggestionItem.NAME), emptySet(), emptySet(), null)
        readAgain()
        accept.performClick()
        compose.waitForIdle()
        compose.onNodeWithText(words.undo, substring = true).assertExists()
    }

    @Test
    fun aRefusedWriteOffersTheExistingWayToThePermission() {
        fiveLines()
        show()
        taps.answer = Accepted.Refused
        accept.performClick()
        compose.waitForIdle()
        compose.onNodeWithText(words.allow).performClick()
        val started = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Settings.ACTION_REQUEST_MANAGE_MEDIA, started.action)
    }

    @Test
    fun aTapDuringARunningWriteIsNoSecondWriteAndLeavingDoesNotCancelIt() {
        fiveLines()
        show()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        taps.gate = gate
        accept.performClick()
        compose.waitForIdle()
        compose.onNodeWithText(words.working).assertExists()
        accept.assertIsNotEnabled()
        // Another tap, by hand and on the button, is none.
        compose.runOnIdle {
            controller.accept(1080)
            controller.declineAll(1080)
        }
        compose.runOnIdle { controller.leave() }
        assertEquals(1, taps.accepts.size)
        assertEquals(emptyList<Any>(), taps.declines)
        gate.complete(Unit)
        compose.waitForIdle()
        compose.onNodeWithText(words.written, substring = true).assertExists()
        assertEquals(1, taps.accepts.size)
    }

    @Test
    fun theOwnersChangesAreWrittenWithAnAcceptedWriteAndNeverASecondTime() {
        fiveLines()
        show()
        compose.runOnIdle { controller.setTempo(TempoChoice(120).doubled()!!) }
        compose.waitForIdle()
        taps.answer =
            Accepted.Written(
                setOf(SuggestionItem.NAME),
                emptySet(),
                emptySet(),
                null,
                listOf(ChangedPart.BPM),
            )
        accept.performClick()
        compose.waitForIdle()
        assertEquals(240u, taps.accepts.single().own?.bpm)
        compose.runOnIdle { controller.leave() }
        assertEquals(emptyList<OwnersChoice>(), kept)
    }

    @Test
    fun ownChangesMadeWhileTheWriteRunsAreNotLostAndAreWrittenTheExistingWay() {
        fiveLines()
        show()
        compose.runOnIdle { controller.setTempo(TempoChoice(120).doubled()!!) }
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        taps.gate = gate
        accept.performClick()
        compose.waitForIdle()
        // During the write: another tempo, the mark, and a picture picked and settled on.
        compose.runOnIdle {
            controller.setTempo(TempoChoice(120).halved()!!)
            controller.setExplicit(true)
            controller.picked(android.net.Uri.parse("content://picked/1"), 1080)
        }
        compose.waitForIdle()
        compose.runOnIdle {
            val pages = controller.swipe.value!!.pages
            controller.settle(pages.lastIndex)
        }
        gate.complete(Unit)
        compose.waitForIdle()
        // The write took the tempo it saw, and nothing of what came after.
        assertEquals(OwnersChoice(bpm = 240u), taps.accepts.single().own)
        compose.runOnIdle { controller.leave() }
        val later = kept.single()
        assertEquals(true, later.explicit)
        assertEquals(60u, later.bpm)
        assertTrue(later.cover != null)
        assertEquals(emptyList<Throwable>(), uncaught)
    }

    @Test
    fun ownChangesTheWriteSawAndThatStayTheSameAreNotWrittenAgain() {
        fiveLines()
        show()
        compose.runOnIdle { controller.setTempo(TempoChoice(120).doubled()!!) }
        taps.answer = Accepted.Written(setOf(SuggestionItem.NAME), emptySet(), emptySet(), null)
        accept.performClick()
        compose.waitForIdle()
        compose.runOnIdle { controller.leave() }
        assertEquals(emptyList<OwnersChoice>(), kept)
    }

    @Test
    fun aTapThatEndsInTheWorstKindOfErrorLeavesTheCardNeitherWorkingNorTheNextTapShut() {
        fiveLines()
        show()
        taps.fail = Error("the worst")
        accept.performClick()
        compose.waitForIdle()
        assertEquals(1, uncaught.size)
        accept.assertIsEnabled()
        compose.onNodeWithText(words.working).assertDoesNotExist()
        accept.performClick()
        compose.waitForIdle()
        assertEquals(2, taps.accepts.size)
    }

    @Test
    fun leavingDuringAWriteThatWritesNothingWritesTheOwnersChangesAfterwards() {
        fiveLines()
        show()
        compose.runOnIdle { controller.setTempo(TempoChoice(120).doubled()!!) }
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        taps.gate = gate
        taps.answer = Accepted.Busy
        accept.performClick()
        compose.waitForIdle()
        compose.runOnIdle { controller.leave() }
        // Not now: the write may be taking them along.
        assertEquals(emptyList<OwnersChoice>(), kept)
        gate.complete(Unit)
        compose.waitForIdle()
        assertEquals(listOf(OwnersChoice(bpm = 240u)), kept)
    }

    @Test
    fun anOwnChoiceForAnItemThatIsAlsoSuggestedIsSeenAsSuch() {
        waiting +=
            listOf(
                genre("Synthpop"),
                suggestion(
                    SuggestionItem.BPM,
                    ng.tshia.tiggidytaggidy.library.SuggestionKind.MENDS,
                    "100",
                    "measured",
                ),
            )
        show()
        val w = words
        line("BPM").assertIsOn()
        compose.runOnIdle { controller.setTempo(TempoChoice(120).doubled()!!) }
        compose.waitForIdle()
        line("BPM").assertIsOff().assertIsNotEnabled()
        compose.onNodeWithText(w.ownChoice).assertExists()
        compose.onNodeWithText(w.ticked(1, 2)).assertExists()
        accept.performClick()
        compose.waitForIdle()
        val saw = taps.accepts.single()
        assertEquals(setOf(SuggestionItem.GENRE), saw.ticked)
        assertEquals(240u, saw.own?.bpm)
        assertEquals(emptySet<SuggestionItem>(), saw.touched)
    }

    @Test
    fun suggestionsThatArriveWhileTheViewIsOpenJoinAtTheEndAndTickNothingAnew() {
        waiting += listOf(name("Nachtschicht"), genre("Synthpop"))
        show()
        val w = words
        line(w.genre).performClick()
        line(w.genre).assertIsOff()
        // One arrives, one is replaced by another value, one is gone.
        waiting.clear()
        waiting += listOf(genre("Synthpop"), lyrics(), name("Nachtschicht"))
        readAgain()
        val lines = controller.suggestions.value!!.lines.map { it.item }
        assertEquals(
            listOf(SuggestionItem.NAME, SuggestionItem.GENRE, SuggestionItem.LYRICS),
            lines,
        )
        line(w.genre).assertIsOff()
        line(w.lyrics).assertIsOn()
        compose.onNodeWithText(w.ticked(2, 3)).assertExists()
        // The same item with another value is another line: its tick is the default again.
        waiting.removeAll { it.item == SuggestionItem.GENRE }
        waiting += genre("Trip Hop")
        readAgain()
        line(w.genre).assertIsOn()
        // A row that was gone goes from the card.
        waiting.removeAll { it.item == SuggestionItem.NAME }
        readAgain()
        assertEquals(
            listOf(SuggestionItem.GENRE, SuggestionItem.LYRICS),
            controller.suggestions.value!!.lines.map { it.item },
        )
    }

    @Test
    fun whatWasNotShownIsNotInWhatTheTapSaw() {
        waiting += listOf(name("Nachtschicht"))
        show()
        // Found after the last reading: not on the card, so not in the tap.
        waiting += genre("Synthpop")
        accept.performClick()
        compose.waitForIdle()
        assertEquals(setOf(SuggestionItem.NAME), taps.accepts.single().keys.keys)
    }

    @Test
    fun aSongWithOnlyADifferenceHasTheSameCardAndNothingTicked() {
        waiting += year()
        show()
        compose.onNodeWithText(words.header).assertExists()
        compose.onNodeWithText(words.differs).assertExists()
        line(words.year).assertIsOff()
        accept.assertIsNotEnabled()
        declineAll.assertIsEnabled()
    }

    @Test
    fun aGenreThatDiffersShowsItsNamesAsWordsNotAsAList() {
        waiting +=
            suggestion(
                SuggestionItem.GENRE,
                SuggestionKind.DIFFERS,
                """["Dream Pop","Noise Pop"]""",
                "musicbrainz",
            )
        show()
        compose.onNodeWithText(words.differs).assertExists()
        inTheLines("Dream Pop; Noise Pop")
        compose
            .onAllNodesWithText("[", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)
        line(words.genre).assertIsOff()
        accept.assertIsNotEnabled()
    }

    @Test
    fun whatIsRememberedIsBroughtUpToDateBeforeTheRowsAreRead() {
        waiting += name("Nachtschicht")
        show()
        assertEquals("sync", synced.first())
        assertEquals("rows", synced[1])
    }

    private fun nameThatDiffers(title: String, artist: String, source: String) =
        suggestion(
            SuggestionItem.NAME,
            SuggestionKind.DIFFERS,
            """{"names":["$title","$artist"]}""",
            source,
        )

    private fun theReasonOfTheLine(label: String) =
        compose.onAllNodes(
            hasContentDescription(label, substring = true) and hasAnyAncestor(isToggleable()),
            useUnmergedTree = true,
        )

    @Test
    fun aNameThatDiffersTellsWhyInTheLineOfItsSource() {
        val w = words
        // Swapped: this artist as the title and this title as the artist.
        waiting +=
            nameThatDiffers("Die Platzhalter", "Nachtschicht (Official Video)", "musicbrainz")
        show()
        inTheLines("MusicBrainz · " + w.reasonSwapped)
        theReasonOfTheLine("MusicBrainz · " + w.reasonSwapped).assertCountEquals(1)
        compose.onNodeWithText(w.differs).assertExists()
    }

    @Test
    fun aMisspeltNameTellsSo() {
        waiting +=
            nameThatDiffers("Nachtschicht (Official Vidoe)", "Die Platzhalter", "musicbrainz")
        show()
        inTheLines("MusicBrainz · " + words.reasonMisspelt)
        theReasonOfTheLine("MusicBrainz · " + words.reasonMisspelt).assertCountEquals(1)
    }

    @Test
    fun aNameHeardByItsSoundTellsSo() {
        waiting += nameThatDiffers("Nachtschicht", "Die Platzhalter", "heard")
        show()
        inTheLines(words.reasonHeard)
        theReasonOfTheLine(words.reasonHeard).assertCountEquals(1)
    }

    @Test
    fun aNameThatIsOnlyTidiedUpTellsNoReason() {
        waiting += name("Nachtschicht")
        show()
        for (reason in listOf(words.reasonSwapped, words.reasonMisspelt, words.reasonHeard)) {
            compose
                .onAllNodesWithText(reason, substring = true, useUnmergedTree = true)
                .assertCountEquals(0)
        }
    }

    @Test
    fun theSizesOfTheCoversDoNotBreakAtASpaceAndTheCaptionsStandCentredUnderThePictures() {
        waiting += cover()
        show(fontScale = 2f)
        val sizes = listOf("500\u00A0×\u00A0500\u00A0px", "1200\u00A0×\u00A01200\u00A0px")
        for (size in sizes) {
            val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            compose.runOnIdle {
                compose
                    .onNode(hasText(size), useUnmergedTree = true)
                    .fetchSemanticsNode()
                    .config[SemanticsActions.GetTextLayoutResult]
                    .action
                    ?.invoke(layout)
            }
            assertEquals(
                size,
                androidx.compose.ui.text.style.TextAlign.Center,
                layout.single().layoutInput.style.textAlign,
            )
        }
        // Each picture and its caption share their centre.
        val pictures =
            listOf(words.coverNow, words.coverNew).map { description ->
                compose
                    .onNode(
                        hasContentDescription(description, substring = true),
                        useUnmergedTree = true,
                    )
                    .getBoundsInRoot()
                    .let { (it.left + it.right).value / 2 }
            }
        val captions = sizes.map {
            compose.onNode(hasText(it), useUnmergedTree = true).getBoundsInRoot().let {
                (it.left + it.right).value / 2
            }
        }
        assertEquals(pictures[0], captions[0], 1f)
        assertEquals(pictures[1], captions[1], 1f)
    }

    @Test
    fun theTextsSpeakAsTheAppAndNeverAsI() {
        val first = Regex(words.firstPerson)
        val fields =
            ng.tshia.tiggidytaggidy.R.string::class.java.fields.filter {
                it.name.startsWith("song_sugg_")
            }
        assertTrue(fields.size > 20)
        val resources = compose.activity.resources
        for (field in fields) {
            val text = resources.getString(field.getInt(null))
            assertTrue("${field.name}: §text", !first.containsMatchIn(text))
        }
        // The button that stays while any tap runs says nothing about writing.
        assertTrue(!Regex(words.writingWord).containsMatchIn(words.working))
    }

    @Test
    fun aSongWithoutSuggestionsHasNoCard() {
        show()
        compose.onAllNodesWithText(words.header).assertCountEquals(0)
    }

    @Test
    fun theLastLineWrittenLeavesTheCardWithItsSentenceAndNoButtons() {
        waiting += name("Nachtschicht")
        show()
        taps.onAnswer = { waiting.clear() }
        accept.performClick()
        compose.waitForIdle()
        compose.onNodeWithText(words.written, substring = true).assertExists()
        compose.onAllNodesWithText(words.accept).assertCountEquals(0)
        assertNull(controller.suggestions.value?.lines?.firstOrNull())
    }

    @Test
    fun theBarSaysHowManyPointsWaitAndCountsThemAsNotMet() {
        fiveLines()
        show()
        val state = controller.state.value!!
        val waitingMarks = controller.suggestions.value.waitingMarks(state.marks)
        assertTrue(waitingMarks.isNotEmpty())
        compose.onNodeWithText(words.barWaiting(waitingMarks.size), substring = true).assertExists()
        // A difference alone does not make anything wait.
        waiting.clear()
        waiting += year()
        readAgain()
        assertEquals(emptyList<Any>(), controller.suggestions.value.waitingMarks(state.marks))
    }

    @Test
    fun aLineThatCannotBeReadIsNotShown() {
        waiting +=
            listOf(
                suggestion(
                    SuggestionItem.LYRICS,
                    ng.tshia.tiggidytaggidy.library.SuggestionKind.FILLS,
                    "no json",
                    "lrclib",
                ),
                genre("Synthpop"),
            )
        show()
        assertEquals(
            listOf(SuggestionItem.GENRE),
            controller.suggestions.value!!.lines.map { it.item },
        )
    }
}

/** What the screen says, in the language of the run. */
class Words(
    val header: String,
    val title: String,
    val genre: String,
    val cover: String,
    val lyrics: String,
    val year: String,
    val fills: String,
    val mends: String,
    val differs: String,
    val empty: String,
    val none: String,
    val sourceCleaning: String,
    val sourceMusicBrainz: String,
    val sourceCoverArchive: String,
    val sourceOwnCover: String,
    val sourceAlbumCover: String,
    val sourceLrclib: String,
    val sourceSameAlbum: String,
    val read42: String,
    val synced: String,
    val ownChoice: String,
    val accept: String,
    val working: String,
    val allow: String,
    val nothingTicked: String,
    val ticked: (Int, Int) -> String,
    val barWaiting: (Int) -> String,
    val undo: String,
    val results: List<Pair<Accepted, String>>,
    val written: String,
    val reasonSwapped: String,
    val reasonMisspelt: String,
    val reasonHeard: String,
    val coverNow: String,
    val coverNew: String,
    /** A regular expression for the app speaking as "I", and for the word "writing". */
    val firstPerson: String,
    val writingWord: String,
)
