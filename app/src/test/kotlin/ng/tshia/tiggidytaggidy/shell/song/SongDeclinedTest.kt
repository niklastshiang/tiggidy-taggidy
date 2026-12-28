package ng.tshia.tiggidytaggidy.shell.song

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The card "Declined by you" in English. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SongDeclinedTest : SongDeclinedCases() {
    override val words =
        DeclinedWords(
            title = "Declined by you",
            text = "The app does not suggest these again while the file says what it says now.",
            back = "Suggest it after all",
            backFor = { "Suggest $it after all" },
            done = { "The app will look at $it again at its next run." },
            doneCharger = { "The app will look at $it again the next time the phone charges." },
            alreadyGone = "This answer was already gone.",
            changed = "The file changed meanwhile. Nothing was changed here.",
            gone = "The file is gone or cannot be opened right now. Nothing was written.",
            busy =
                "The app is working on this song right now. Try again in a moment. Nothing was changed.",
            noRoom =
                "There is not enough room on the phone for the safety copy. Nothing was written.",
            failed = "That did not work. Nothing was changed.",
            lineYear = "Year",
            lineGenre = "Genre",
            lineNames = "Title and artist",
            lineCover = "Cover",
            sentenceYear = "the year",
            sentenceNames = "the title and artist",
        )
}
