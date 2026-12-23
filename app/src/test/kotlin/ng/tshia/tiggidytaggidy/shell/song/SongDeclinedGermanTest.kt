package ng.tshia.tiggidytaggidy.shell.song

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The card "Declined by you" in German. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
class SongDeclinedGermanTest : SongDeclinedCases() {
    override val words =
        DeclinedWords(
            title = "Von dir abgelehnt",
            text =
                "Die App schlägt das nicht noch einmal vor, solange die Datei sagt, was sie jetzt sagt.",
            back = "Doch vorschlagen",
            backFor = { "$it doch vorschlagen" },
            done = { "Die App sieht sich $it beim nächsten Lauf noch einmal an." },
            doneCharger = {
                "Die App sieht sich $it noch einmal an, sobald das Handy das nächste Mal lädt."
            },
            alreadyGone = "Diese Ablehnung gab es schon nicht mehr.",
            changed = "Die Datei hat sich inzwischen geändert. Hier wurde nichts geändert.",
            gone =
                "Die Datei ist weg oder lässt sich gerade nicht öffnen. Geschrieben wurde nichts.",
            busy =
                "Die App arbeitet gerade an diesem Song. Versuche es gleich noch einmal. Geändert wurde nichts.",
            noRoom =
                "Auf dem Handy ist nicht genug Platz für die Sicherheitskopie. Geschrieben wurde nichts.",
            failed = "Das hat nicht geklappt. Geändert wurde nichts.",
            lineYear = "Jahr",
            lineGenre = "Genre",
            lineNames = "Titel und Interpret",
            lineCover = "Cover",
            sentenceYear = "das Jahr",
            sentenceNames = "den Titel und den Interpreten",
        )
}
