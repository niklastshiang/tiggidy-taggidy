package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.SuggestionItem

/**
 * The one-item "ask again" of the owner's way back (SPEC-standings 11): what a remembered miss of
 * ONE item would hold back from the next run's suggestion, forgotten for the file as the view was
 * shown it ([stamp]) and nothing else. It is the narrow side of [SongLookup]'s own "ask again" and
 * of [forgetNameMisses]: the same misses, but only the ones that belong to the item. A memory of
 * another stamp, of another item, a found value, a failure and a song taken back stay; Start over
 * is the tool for those. Every store is a table of one database, so the caller runs this inside the
 * transaction that deletes the no.
 *
 * Per item (the table of SPEC-standings 11, read from the code):
 * - name, album, year, track number, album artist, disc: an identity that was not found or is
 *   unsure; for all but the name also one from before release 7 (it holds neither the song's own
 *   album nor editions, so nothing could differ). A found identity stays, and the step offers its
 *   fill.
 * - cover: "no cover found". The other cover memories mean a cover that is there or the owner's.
 * - lyrics: "not found". A failure or a taken-back song is Start over's.
 * - genre: a genre MusicBrainz was asked for in vain. A found genre stays and is offered again.
 * - mood, BPM, loudness: nothing. A heard mood, a measured tempo and loudness stay and are what the
 *   step offers again; what cannot be heard or measured gives no suggestion, so no no.
 */
class AskAgain(
    private val pipeline: PipelineMemory,
    private val identities: IdentityMemory,
    private val covers: CoverMemory,
    private val genres: GenreMoodMemory,
) {
    /** Forgets what holds [item] of [uri] back at [stamp]; says whether something was forgotten. */
    fun forItem(uri: Uri, stamp: FileStamp, item: SuggestionItem): Boolean =
        when (item) {
            SuggestionItem.NAME -> forgetIdentity(uri, stamp, withOld = false)
            SuggestionItem.ALBUM,
            SuggestionItem.YEAR,
            SuggestionItem.TRACK,
            SuggestionItem.ALBUM_ARTIST,
            SuggestionItem.DISC -> forgetIdentity(uri, stamp, withOld = true)
            SuggestionItem.COVER -> forgetNoCover(uri, stamp)
            SuggestionItem.LYRICS -> forgetNoLyrics(uri, stamp)
            SuggestionItem.GENRE -> genres.forgetAskedGenre(uri, stamp)
            SuggestionItem.MOOD,
            SuggestionItem.BPM,
            SuggestionItem.LOUDNESS -> false
        }

    private fun forgetIdentity(uri: Uri, stamp: FileStamp, withOld: Boolean): Boolean {
        val recalled = identities.recall(uri, stamp)
        val missed = recalled is Recalled.NotFound || recalled is Recalled.Unsure
        val old = withOld && recalled is Recalled.Found && recalled.identity.hasNoEditions()
        if (!missed && !old) return false
        identities.forget(uri)
        return true
    }

    private fun forgetNoCover(uri: Uri, stamp: FileStamp): Boolean {
        if (covers.recall(uri, stamp) !is CoverRecalled.NoneFound) return false
        covers.forget(uri)
        return true
    }

    private fun forgetNoLyrics(uri: Uri, stamp: FileStamp): Boolean {
        if (pipeline.recall(uri, stamp) !is Memory.NoLyrics) return false
        pipeline.remember(uri, stamp, Memory.New)
        return true
    }
}

/**
 * An identity remembered before release 7: no own album and no editions to judge a difference by.
 */
internal fun Identity.hasNoEditions() = ownAlbum == null && editions.isEmpty()
