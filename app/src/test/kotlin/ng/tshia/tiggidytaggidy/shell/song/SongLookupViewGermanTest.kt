package ng.tshia.tiggidytaggidy.shell.song

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Look for suggestions" and the quiet sign in German. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "de-w412dp-h2400dp-xhdpi")
class SongLookupViewGermanTest : SongLookupCases() {
    override val look =
        LookWords(
            more = "Mehr",
            entry = "Nach Vorschlägen suchen",
            running = "Sucht …",
            runningNote = "Die App sucht Vorschläge für diesen Song.",
            found = { if (it == 1) "1 Vorschlag gefunden." else "$it Vorschläge gefunden." },
            written = "Die App hat geschrieben, was sie gefunden hat.",
            unanswered = { "$it hat nicht geantwortet, vielleicht fehlt also noch etwas." },
            nothing = "Keine Zugabe: nichts Neues vorzuschlagen.",
            noNetwork = "Es gibt kein Netz, also wurde nichts gesucht.",
            genreService = "MusicBrainz-Genres",
            noAnswer = { "$it hat nicht geantwortet. Versuche es später noch einmal." },
            busy =
                "Die App arbeitet gerade an anderen Songs. Versuche es gleich noch einmal. Geändert wurde nichts.",
            leftAlone =
                "Die App lässt diesen Song vorerst in Ruhe. Mit „Neu beginnen“ im Menü kommt er zurück.",
            notAllowed = "Die App darf Musikdateien noch nicht ändern. Geändert wurde nichts.",
            gone = "Dieser Song ist nicht mehr auf dem Handy.",
            failed = "Die Suche hat nicht geklappt. Versuche es später noch einmal.",
            sign = { if (it == 1) "1 Vorschlag" else "$it Vorschläge" },
        )
}
