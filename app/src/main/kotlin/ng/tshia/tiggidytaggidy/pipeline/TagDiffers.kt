package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.differing
import ng.tshia.tiggidytaggidy.core.differingGenres
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import org.json.JSONArray

/**
 * The album, year and track number MusicBrainz knows otherwise than the file (SPEC-suggestions 3),
 * kept as suggestions of the kind *differs*: not ticked, in both modes, never written by itself and
 * never taken by "Accept all" or the sweep. The core's `differing` judges, over what `identify`
 * remembers for the file as the index holds it, so it costs no request: [sync] after an answer was
 * remembered, [syncAll] for what is remembered already and at the start of the app. What the owner
 * declined is not kept again; a row of another kind (a fill or a mend of the item) stays where it
 * is, and only a row of this kind is ever taken away. Song by song, in one transaction.
 */
class TagDiffers(
    private val identities: IdentityMemory,
    private val suggestions: Suggestions,
    private val declined: Declined,
    /** What `genre-mood` remembers (the genre MusicBrainz gave); null: the genre is not judged. */
    private val genres: GenreMoodMemory?,
    private val indexed: (Uri) -> IndexedSong?,
    private val all: () -> List<IndexedSong>,
) {
    /**
     * Makes the rows of [uri] agree with what is remembered for it now; true when a row changed.
     */
    fun sync(uri: Uri): Boolean {
        val row = indexed(uri) ?: return false
        return sync(row, identities.recall(uri, row.stamp))
    }

    /**
     * [sync] for [row] with what is remembered for its stamp ([recalled]). Nothing remembered is no
     * word to delete on: the index can name the new stamp of a written file before the memories
     * followed it (SPEC-suggestions 13), and rows that were moved on would go for want of an
     * identity that is only a moment behind. Only what is remembered, and says nothing differs (not
     * found, unsure, or an answer with no difference), takes a row away.
     */
    private fun sync(row: IndexedSong, recalled: Recalled): Boolean =
        when (recalled) {
            is Recalled.Found -> sync(row, recalled.identity, true)
            // Not even the identity is known: only the genre, which rests on its own memory.
            Recalled.New -> sync(row, null, false)
            is Recalled.NotFound,
            is Recalled.Unsure -> sync(row, null, true)
        }

    /**
     * [sync] for [row] with the identity remembered for it ([identity], null: none). The album,
     * year and track number are judged only with [judgeTags] (the identity is known, or known to be
     * none); the genre only when the genre memory says something for this stamp.
     */
    private fun sync(row: IndexedSong, identity: Identity?, judgeTags: Boolean = true): Boolean {
        val uri = row.uri
        val stamp = row.stamp
        val genre = genres?.recall(uri, stamp)?.genre
        val judged =
            (if (judgeTags) TAG_ITEMS else emptyList()) +
                listOfNotNull(
                    SuggestionItem.GENRE.takeIf {
                        genre != null && genre.state != FieldState.NotYet
                    },
                )
        val wanted = wanted(row, identity, genre)
        val current = suggestions.of(uri, stamp).filter { it.item in ITEMS }.associateBy { it.item }
        var changed = false
        val put = mutableListOf<Pair<Suggestion, ByteArray?>>()
        for (item in judged) {
            val now = current[item]
            val own = now?.takeIf { it.kind == SuggestionKind.DIFFERS }
            val after = wanted[item]
            val fileSays = SuggestionPlans.said(row, item).orEmpty()
            if (after == null || declined.isDeclined(uri, item, after, fileSays)) {
                if (own != null && suggestions.remove(uri, stamp, item, SuggestionKind.DIFFERS)) {
                    changed = true
                }
                continue
            }
            // A fill or a mend of the item stands in its place; the same difference already waits.
            if (now != null && (own == null || own.after == after)) continue
            put +=
                Suggestion(
                    uri,
                    stamp,
                    item,
                    SuggestionKind.DIFFERS,
                    fileSays,
                    after,
                    SOURCE,
                    false,
                ) to null
        }
        if (put.isEmpty()) return changed
        val before = current
        return suggestions.putAll(put) {
            // Inside the transaction, as late as can be: the file, the noes and the rows of the
            // items are what they were when this was decided, or nothing is written.
            indexed(uri)?.stamp == stamp &&
                put.none { (kept, _) ->
                    declined.isDeclined(uri, kept.item, kept.after, kept.before.orEmpty())
                } &&
                suggestions.of(uri, stamp).filter { it.item in ITEMS }.associateBy { it.item } ==
                    before
        } || changed
    }

    /**
     * [sync] for every song that is remembered with something that differs, or has a row of this
     * kind; calls [changed] once, after the last, when any row changed (so the list can read
     * again).
     */
    fun syncAll(changed: () -> Unit = {}): Int {
        val remembered = identities.found()
        val songs = all()
        val withGenre = genres?.foundFromMusicBrainz().orEmpty()
        val withRows =
            suggestions
                .waitingInTheIndex()
                .filter { it.item in ITEMS && it.kind == SuggestionKind.DIFFERS }
                .map { it.uri }
                .toSet()
        // The core judges each song once: the identity is the one remembered for the song's stamp.
        val count = songs.count { song ->
            val identity = remembered[song.uri]?.takeIf { it.first == song.stamp }?.second
            when {
                identity != null -> sync(song, identity)
                song.uri in withRows || withGenre[song.uri] == song.stamp ->
                    sync(song, identities.recall(song.uri, song.stamp))
                else -> false
            }
        }
        if (count > 0) changed()
        return count
    }

    /**
     * What differs, by item, for [row] and what is remembered ([identity]); nothing for a file the
     * app cannot write.
     */
    private fun wanted(
        row: IndexedSong,
        identity: Identity?,
        genre: Field?,
    ): Map<SuggestionItem, String> {
        if (row.file.codec == Codec.OTHER) return emptyMap()
        return buildMap {
            if (identity != null) {
                val differing = differing(row.album, row.year, row.trackNumber, identity)
                differing.album?.let { put(SuggestionItem.ALBUM, it) }
                differing.year?.let { put(SuggestionItem.YEAR, it.toString()) }
                differing.trackNumber?.let { put(SuggestionItem.TRACK, it.toString()) }
            }
            genreDiffers(row, genre)?.let { put(SuggestionItem.GENRE, it) }
        }
    }

    /**
     * The genres of MusicBrainz as the rows keep them (a JSON list, as a fill's), when they are
     * found and kept for the file, are not a model's guess, and differ from the file's precise
     * genre. What the app wrote itself (written) never differs.
     */
    private fun genreDiffers(row: IndexedSong, genre: Field?): String? {
        if (genre == null || genre.state != FieldState.Found) return null
        if (genre.source != GenreSource.MUSICBRAINZ) return null
        val names = differingGenres(row.genre, genre.values)
        return names.takeIf { it.isNotEmpty() }?.let { JSONArray(it).toString() }
    }

    private companion object {
        val TAG_ITEMS = listOf(SuggestionItem.ALBUM, SuggestionItem.YEAR, SuggestionItem.TRACK)
        val ITEMS = TAG_ITEMS + SuggestionItem.GENRE
        const val SOURCE = "musicbrainz"
    }
}
