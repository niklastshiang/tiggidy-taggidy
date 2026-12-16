package ng.tshia.tiggidytaggidy.shell

import android.net.Uri
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/**
 * The songs of [songs] that have a suggestion of any kind waiting at the stamp the index holds: the
 * songs the list's filter "With suggestions" shows (the standings' own count, read for all at
 * once).
 */
internal fun songsWithSuggestions(songs: List<IndexedSong>, suggestions: Suggestions): Set<Uri> =
    barStandings(
            songs.map { it to BarView(emptyList(), true) },
            Answers(suggestions.waitingKinds(), emptyList()),
        )
        .filter { it.suggestions > 0 }
        .map { it.uri }
        .toSet()
