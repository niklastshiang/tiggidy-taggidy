package ng.tshia.tiggidytaggidy.shell.song

import ng.tshia.tiggidytaggidy.library.LrcResult
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.shell.owner.Accepted
import ng.tshia.tiggidytaggidy.shell.owner.ChangedPart
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The card "Suggestions" in German (the drawing is German). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
class SongSuggestionsGermanTest : SongSuggestionsCases() {
    override val words =
        Words(
            header = "Vorschläge",
            title = "Titel",
            genre = "Genre",
            cover = "Cover",
            lyrics = "Songtext",
            year = "Jahr",
            fills = "· füllt",
            mends = "· bessert aus",
            differs = "ändert, was da ist",
            empty = "leer",
            none = "keiner",
            sourceCleaning = "Aufgeräumt von der App",
            sourceMusicBrainz = "MusicBrainz",
            sourceCoverArchive = "Cover Art Archive",
            sourceOwnCover = "Dein eigenes Cover, verkleinert",
            sourceAlbumCover = "Ein anderer Song des Albums",
            sourceLrclib = "LRCLIB",
            sourceSameAlbum = "MusicBrainz · gleiches Album „Neonreste“",
            read42 = "42 Zeilen lesen",
            synced = "synchronisiert",
            ownChoice = "Deine eigene Wahl auf dieser Seite ersetzt diesen Vorschlag.",
            accept = "Übernehmen",
            working = "Einen Moment …",
            allow = "Erlauben",
            nothingTicked = "Nichts ist angehakt, also kommt nichts in deine Datei.",
            ticked = { n, of ->
                "$n von $of " +
                    (if (n == 1) "ist" else "sind") +
                    " angehakt. In deine Datei kommt nur, was angehakt ist."
            },
            barWaiting = { n ->
                if (n == 1) "1 Punkt wartet auf deine Antwort"
                else "$n Punkte warten auf deine Antwort"
            },
            undo =
                "„Änderung rückgängig machen“ weiter unten macht es in einem Schritt rückgängig.",
            written = "Erledigt: Was du angehakt hast, steht jetzt in der Datei.",
            reasonSwapped = "Titel und Interpret vertauscht",
            reasonMisspelt = "anders geschrieben",
            reasonHeard = "Am Klang erkannt · die Tags nennen einen anderen Namen",
            coverNow = "Aktuelles Cover",
            coverNew = "Vorgeschlagenes Cover",
            firstPerson = "\\b(ich|mir|mich|Ich)\\b",
            writingWord = "(?i)schreib",
            results =
                listOf(
                    Accepted.Written(setOf(SuggestionItem.NAME), emptySet(), emptySet(), null) to
                        "Erledigt: Was du angehakt hast, steht jetzt in der Datei.",
                    Accepted.Written(
                        setOf(SuggestionItem.NAME),
                        setOf(SuggestionItem.GENRE),
                        setOf(SuggestionItem.YEAR),
                        null,
                        listOf(ChangedPart.BPM),
                    ) to
                        "Was du auf dieser Seite geändert hast, ist dabei. Was du abgewählt hast, schlägt die App nicht noch einmal vor. Weitere Vorschläge warten noch auf deine Antwort.",
                    Accepted.LrcOnly(LrcResult.CREATED, emptySet(), setOf(SuggestionItem.GENRE)) to
                        "Nur der Songtext ist gespeichert, als .lrc-Datei neben dem Song: In diese Art Datei kann die App sonst nichts schreiben, der Rest bleibt als Vorschlag stehen.",
                    Accepted.LrcOnly(
                        LrcResult.UPDATED,
                        emptySet(),
                        emptySet(),
                        listOf(ChangedPart.COVER),
                    ) to "Was du auf dieser Seite geändert hast, ließ sich auch nicht schreiben.",
                    Accepted.AllDeclined(setOf(SuggestionItem.NAME), emptySet()) to
                        "Abgelehnt. Die App schlägt das nicht noch einmal vor, solange die Datei sagt, was sie jetzt sagt.",
                    Accepted.CardChanged to
                        "Die Vorschläge haben sich geändert, während du geschaut hast. Die App hat sie neu gelesen und deine Haken behalten, wo die Zeile gleich ist. Geschrieben wurde nichts.",
                    Accepted.Behind to
                        "Diese Seite war einen Schritt hinter der Datei. Die App hat den Song neu gelesen",
                    Accepted.Changed to
                        "Eine andere App oder du hast die Datei verändert, seit diese Vorschläge gefunden wurden. Sie sind verworfen, und der Song ist für die App wieder neu.",
                    Accepted.Gone to "Die Datei ist weg oder lässt sich gerade nicht öffnen.",
                    Accepted.Refused to "Die App darf Musikdateien noch nicht ändern.",
                    Accepted.Busy to "Die App arbeitet gerade an diesem Song.",
                    Accepted.NoRoom to
                        "Auf dem Handy ist nicht genug Platz für die Sicherheitskopie.",
                    Accepted.Failed to
                        "Das Schreiben hat nicht geklappt, die Datei ist wie vorher.",
                    Accepted.Unclear to
                        "Das Schreiben endete mit einem Fehler, und die App weiß nicht, was jetzt in der Datei steht.",
                    Accepted.NothingWaiting to "Für diesen Song wartet nichts mehr.",
                    Accepted.NothingTicked to "Nichts war angehakt. Geschrieben wurde nichts.",
                    Accepted.OwnersPictureMissing to
                        "Das Cover, das du gewählt hast, lässt sich nicht mehr lesen.",
                    Accepted.Unsupported to "Diese Art Datei kann die App nicht beschreiben",
                ),
        )
}
