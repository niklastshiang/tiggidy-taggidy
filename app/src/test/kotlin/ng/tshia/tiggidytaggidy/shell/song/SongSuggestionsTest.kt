package ng.tshia.tiggidytaggidy.shell.song

import ng.tshia.tiggidytaggidy.library.LrcResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.shell.owner.Accepted
import ng.tshia.tiggidytaggidy.shell.owner.ChangedPart
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The card "Suggestions" in English. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w412dp-h2400dp-xhdpi")
class SongSuggestionsTest : SongSuggestionsCases() {
    override val words =
        Words(
            header = "Suggestions",
            title = "Title",
            genre = "Genre",
            cover = "Cover",
            lyrics = "Lyrics",
            year = "Year",
            fills = "· fills",
            mends = "· repairs",
            differs = "changes what is there",
            empty = "empty",
            none = "none",
            sourceCleaning = "Tidied up by the app",
            sourceMusicBrainz = "MusicBrainz",
            sourceCoverArchive = "Cover Art Archive",
            sourceOwnCover = "Your own cover, made smaller",
            sourceAlbumCover = "Another song of the album",
            sourceLrclib = "LRCLIB",
            sourceSameAlbum = "MusicBrainz · same album “Neonreste”",
            read42 = "Read 42 lines",
            synced = "synchronised",
            ownChoice = "Your own choice on this page replaces this suggestion.",
            accept = "Accept",
            working = "One moment…",
            allow = "Allow",
            nothingTicked = "Nothing is ticked, so nothing goes into your file.",
            ticked = { n, of ->
                "$n of $of " +
                    (if (n == 1) "is" else "are") +
                    " ticked. Only what is ticked goes into your file."
            },
            barWaiting = { n ->
                if (n == 1) "1 item waits for your answer" else "$n items wait for your answer"
            },
            undo = "“Undo change” below undoes it in one step.",
            written = "Done: what you ticked is in the file.",
            reasonSwapped = "title and artist look swapped",
            reasonMisspelt = "spelled differently",
            reasonHeard = "Recognised by its sound · its tags name another",
            coverNow = "Current cover",
            coverNew = "Suggested cover",
            firstPerson = "\\b(I|me|my)\\b",
            writingWord = "(?i)writ",
            results =
                listOf(
                    Accepted.Written(setOf(SuggestionItem.NAME), emptySet(), emptySet(), null) to
                        "Done: what you ticked is in the file.",
                    Accepted.Written(
                        setOf(SuggestionItem.NAME),
                        setOf(SuggestionItem.GENRE),
                        setOf(SuggestionItem.YEAR),
                        null,
                        listOf(ChangedPart.BPM),
                    ) to
                        "What you changed on this page is in it too. What you unticked, the app will not suggest again. Other suggestions still wait for your answer.",
                    Accepted.LrcOnly(LrcResult.CREATED, emptySet(), setOf(SuggestionItem.GENRE)) to
                        "Only the lyrics are saved, as an .lrc file next to the song: this kind of file cannot hold the other items, so they stay as suggestions.",
                    Accepted.LrcOnly(
                        LrcResult.UPDATED,
                        emptySet(),
                        emptySet(),
                        listOf(ChangedPart.COVER),
                    ) to "What you changed on this page could not be written either.",
                    Accepted.AllDeclined(setOf(SuggestionItem.NAME), emptySet()) to
                        "Declined. The app will not suggest these again while the file says what it says now.",
                    Accepted.CardChanged to
                        "The suggestions changed while you were looking. The app read them again and kept your ticks where the line is the same. Nothing was written.",
                    Accepted.Behind to
                        "This page was a step behind the file. The app read the song again",
                    Accepted.Changed to
                        "Another app, or you, changed the file since these suggestions were found. They are gone, and the song counts as new to the app.",
                    Accepted.Gone to "The file is gone or cannot be opened right now.",
                    Accepted.Refused to "The app is not allowed to change music files yet.",
                    Accepted.Busy to "The app is working on this song right now.",
                    Accepted.NoRoom to "There is not enough room on the phone for the safety copy.",
                    Accepted.Failed to "Writing did not work, and the file is as it was.",
                    Accepted.Unclear to
                        "The write ended with an error, and the app cannot tell what the file holds now.",
                    Accepted.NothingWaiting to "Nothing waits for this song any more.",
                    Accepted.NothingTicked to "Nothing was ticked. Nothing was written.",
                    Accepted.OwnersPictureMissing to "The cover you chose cannot be read any more.",
                    Accepted.Unsupported to "The app cannot write this kind of file",
                ),
        )
}
