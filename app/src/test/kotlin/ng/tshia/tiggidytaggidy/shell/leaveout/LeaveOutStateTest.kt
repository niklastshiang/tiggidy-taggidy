package ng.tshia.tiggidytaggidy.shell.leaveout

import ng.tshia.tiggidytaggidy.library.FolderChoices
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the page "Folders" and its sheets show (SPEC-folders 3 and 8 to 11). */
class LeaveOutStateTest {
    private val counts =
        mapOf(
            "Download/x/" to 1,
            "Music/" to 2,
            "Music/b/" to 1,
            "Music/A/" to 3,
            "Music/A/z/" to 4,
        )

    private fun state(out: Set<String> = emptySet(), taken: Set<String> = emptySet()) =
        leaveOutState(counts, FolderChoices(out, taken))

    private fun List<FolderChoice>.paths() = map { it.path }

    @Test
    fun withoutADecisionThereAreTwoSwitchesAndEveryFolderCanBeLeftOut() {
        val state = state()
        assertEquals(
            listOf(TopFolder("Music/", true, 10), TopFolder("Download/", true, 1)),
            state.top,
        )
        assertEquals(emptyList<FolderException>(), state.exceptions)
        assertEquals(
            listOf(
                FolderChoice("Music/A/", 7),
                FolderChoice("Music/A/z/", 4),
                FolderChoice("Music/b/", 1),
                FolderChoice("Download/x/", 1),
            ),
            state.toLeaveOut,
        )
        assertEquals(emptyList<FolderChoice>(), state.toTakeIn)
    }

    @Test
    fun aLeftOutFolderIsAnExceptionAndWhatLiesInItCanBeTakenIn() {
        val state = state(out = setOf("Music/A/", "Music/A/z/", "Music/gone/"))
        assertEquals(TopFolder("Music/", true, 3, exceptions = 2), state.top.first())
        // The one in the left-out folder says nothing else; the one without songs is listed.
        assertEquals(
            listOf(
                FolderException("Music/A/", true, 7),
                FolderException("Music/gone/", true, 0),
            ),
            state.exceptions,
        )
        assertEquals(listOf("Music/A/z/"), state.toTakeIn.paths())
        assertEquals(listOf("Music/b/", "Download/x/"), state.toLeaveOut.paths())
    }

    @Test
    fun aFolderAtTheTopThatIsOffShowsWhatItTakesFromIt() {
        val out = setOf("Music/", "Music/b/")
        val off = state(out)
        assertEquals(TopFolder("Music/", false, 10), off.top.first())
        assertEquals(emptyList<FolderException>(), off.exceptions)
        assertEquals(listOf("Music/A/", "Music/A/z/", "Music/b/"), off.toTakeIn.paths())
        val some = state(out, taken = setOf("Music/A/"))
        assertEquals(TopFolder("Music/", false, 7, exceptions = 1), some.top.first())
        assertEquals(listOf(FolderException("Music/A/", false, 7)), some.exceptions)
        assertEquals(listOf("Music/b/"), some.toTakeIn.paths())
        assertEquals(
            listOf("Music/A/", "Music/A/z/", "Download/x/"),
            some.toLeaveOut.paths(),
        )
    }

    @Test
    fun withoutAnAnswerNothingIsCountedOrOffered() {
        val state = leaveOutState(null, FolderChoices(setOf("Music/A/")))
        assertEquals(true, state.unreadable)
        assertEquals(listOf(null, null), state.top.map { it.songs })
        assertEquals(listOf(FolderException("Music/A/", true, null)), state.exceptions)
        assertEquals(emptyList<FolderChoice>(), state.toLeaveOut + state.toTakeIn)
    }

    @Test
    fun theSheetShowsAFolderInAnOpenOneAndNotInATickedOne() {
        val folders = state().toLeaveOut
        fun shown(open: Set<String>, picked: Set<String>) =
            pickRows(folders, open, picked).map { it.folder.path }
        val closed = listOf("Music/A/", "Music/b/", "Download/x/")
        assertEquals(closed, shown(emptySet(), emptySet()))
        assertEquals(
            listOf("Music/A/", "Music/A/z/", "Music/b/", "Download/x/"),
            shown(setOf("Music/A/"), emptySet()),
        )
        assertEquals(closed, shown(setOf("Music/A/"), setOf("Music/A/")))
        assertEquals(
            listOf(true, false, false),
            pickRows(folders, emptySet(), emptySet()).map { it.opens },
        )
        assertEquals(false, pickRows(folders, emptySet(), setOf("Music/A/")).first().opens)
    }

    @Test
    fun onlyATickedFolderThatHoldsOthersSaysThatTheyGoWithIt() {
        val folders = state().toLeaveOut
        fun withAll(picked: Set<String>) = pickRows(folders, emptySet(), picked).map { it.withAll }
        assertEquals(listOf(false, false, false), withAll(emptySet()))
        assertEquals(listOf(true, false, false), withAll(setOf("Music/A/", "Music/b/")))
    }

    @Test
    fun aTickTakesTheTicksInItAway() {
        assertEquals(
            setOf("Music/A/", "Music/b/"),
            pick("Music/A/", setOf("Music/A/z/", "Music/b/")),
        )
        assertEquals(setOf("Music/b/"), pick("Music/A/", setOf("Music/A/", "Music/b/")))
    }
}
