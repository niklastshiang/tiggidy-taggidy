package ng.tshia.tiggidytaggidy.shell.song

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Look for suggestions" and the quiet sign in English. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SongLookupViewTest : SongLookupCases() {
    override val look =
        LookWords(
            more = "More",
            entry = "Look for suggestions",
            running = "Looking…",
            runningNote = "The app is looking for suggestions for this song.",
            found = { if (it == 1) "Found 1 suggestion." else "Found $it suggestions." },
            written = "The app wrote what it found into the file.",
            unanswered = { "$it did not answer, so the rest may be missing." },
            nothing = "No encore: nothing new to suggest.",
            noNetwork = "There is no network, so nothing was looked up.",
            genreService = "MusicBrainz genres",
            noAnswer = { "$it did not answer. Try again later." },
            busy =
                "The app is working on other songs right now. Try again in a moment. Nothing was changed.",
            leftAlone =
                "The app leaves this song alone for now. “Start over” in the menu brings it back.",
            notAllowed = "The app is not allowed to change music files yet. Nothing was changed.",
            gone = "This song is not on the phone any more.",
            failed = "The lookup did not work. Try again later.",
            sign = { if (it == 1) "1 suggestion" else "$it suggestions" },
        )
}
