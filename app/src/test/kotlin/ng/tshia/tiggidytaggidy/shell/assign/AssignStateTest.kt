package ng.tshia.tiggidytaggidy.shell.assign

import ng.tshia.tiggidytaggidy.core.AssignNames
import ng.tshia.tiggidytaggidy.core.BasicTags
import ng.tshia.tiggidytaggidy.cover.Candidate
import ng.tshia.tiggidytaggidy.library.DeclinedLine
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.assign.AssignItem.ALBUM
import ng.tshia.tiggidytaggidy.shell.assign.AssignItem.ARTIST
import ng.tshia.tiggidytaggidy.shell.assign.AssignItem.COVER
import ng.tshia.tiggidytaggidy.shell.assign.AssignItem.TITLE
import ng.tshia.tiggidytaggidy.shell.assign.AssignItem.TRACK
import ng.tshia.tiggidytaggidy.shell.assign.AssignItem.YEAR
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.owner.Assigned
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What a picked match lists and writes (SPEC-assign 4 to 6). */
@RunWith(RobolectricTestRunner::class)
class AssignStateTest {
    private val front = AssignCover(byteArrayOf(5), picture())

    private fun picked(
        song: IndexedSong = unnamed(),
        ticks: Map<AssignItem, Boolean> = emptyMap(),
        covers: Map<String, AssignCover> = mapOf("g1" to front),
    ) = AssignState(song, AssignNames("", ""), covers = covers, picked = match(), ticks = ticks)

    @Test
    fun eachChangeSaysBeforeAndAfterAndOnlyGapsAndTheNameAreTicked() {
        assertEquals(
            listOf(
                AssignChange(TITLE, "track07_final", "Papierboote", true),
                AssignChange(ARTIST, null, "Lina Falter", true),
                AssignChange(ALBUM, null, "Randnotizen", true),
                AssignChange(YEAR, null, "2019", true),
                AssignChange(TRACK, "7", "3", false),
                AssignChange(COVER, null, "Randnotizen", true),
            ),
            picked().changes,
        )
    }

    @Test
    fun whatTheFileSaysAlreadyIsNotListedAndACoverItHasIsNotTicked() {
        val song =
            TestRows.complete(1).copy(title = "Papierboote", album = "Randnotizen", artist = " ")
        assertEquals(
            listOf(
                AssignChange(ARTIST, null, "Lina Falter", true),
                AssignChange(YEAR, "1999", "2019", false),
                AssignChange(TRACK, "7", "3", false),
                AssignChange(COVER, "", "Randnotizen", false),
            ),
            picked(song).changes,
        )
    }

    @Test
    fun aCoverThatDidNotArriveIsNotListedAndWithoutAMatchNothingIs() {
        assertEquals(false, picked(covers = emptyMap()).changes.any { it.item == COVER })
        val state = picked().copy(picked = null)
        assertEquals(emptyList<AssignChange>(), state.changes)
        assertNull(choiceOf(state))
    }

    @Test
    fun whatIsTickedIsWritten() {
        val choice = checkNotNull(choiceOf(picked(ticks = mapOf(YEAR to false, TRACK to true))))
        assertEquals(NewNames("Papierboote", "Lina Falter"), choice.names)
        assertEquals(
            Assigned(
                match().identity,
                BasicTags(null, null, "Randnotizen", null, 3u),
                // The year stays empty at the next run, too.
                listOf(DeclinedLine(SuggestionItem.YEAR, "2019", "")),
            ),
            choice.assigned,
        )
        val cover = choice.cover as Candidate.FromArchive
        assertEquals("release-group/g1", cover.path)
        assertEquals("Randnotizen", cover.title)
        assertEquals(2019, cover.year)
    }

    @Test
    fun withOnlyTheTitleTickedNothingElseIsWrittenAndTheMatchIsStillTheOwners() {
        val off = AssignItem.entries.filter { it != TITLE }.associateWith { false }
        assertEquals(
            OwnersChoice(
                names = NewNames("Papierboote", null),
                assigned =
                    Assigned(
                        match().identity,
                        declined =
                            // Not the track number: the file has another, and nobody asked for it.
                            listOf(
                                DeclinedLine(SuggestionItem.ALBUM, "Randnotizen", ""),
                                DeclinedLine(SuggestionItem.YEAR, "2019", ""),
                                // No picture at all, not only not this one.
                                DeclinedLine(SuggestionItem.COVER, null, ""),
                            ),
                    ),
            ),
            choiceOf(picked(ticks = off)),
        )
        val withoutName = mapOf(TITLE to false, ARTIST to false)
        assertNull(checkNotNull(choiceOf(picked(ticks = withoutName))).names)
    }

    @Test
    fun withNothingTickedThereIsNothingToWrite() {
        assertNull(choiceOf(picked(ticks = AssignItem.entries.associateWith { false })))
    }

    @Test
    fun onlyTheNameNeedsBothAndLosesTheSpacesAroundThem() {
        assertEquals(
            OwnersChoice(names = NewNames("A song", "A band"), assigned = Assigned(null)),
            nameOnly("  A song ", "A band "),
        )
        assertNull(nameOnly("A song", " "))
        assertNull(nameOnly("", "A band"))
    }

    @Test
    fun theLengthIsComparedInWholeSeconds() {
        assertEquals(0, match(lengthMs = 222_400uL).secondsLonger(222_000uL))
        assertEquals(33, match(lengthMs = 255_000uL).secondsLonger(222_000uL))
        assertEquals(-4, match(lengthMs = 218_000uL).secondsLonger(222_000uL))
        assertNull(match(lengthMs = null).secondsLonger(222_000uL))
        assertNull(match().secondsLonger(0uL))
    }
}
