package ng.tshia.tiggidytaggidy.pipeline

import ng.tshia.tiggidytaggidy.core.Found
import ng.tshia.tiggidytaggidy.core.SongClues
import ng.tshia.tiggidytaggidy.cover.CoverArchive
import ng.tshia.tiggidytaggidy.cover.FrontResult
import ng.tshia.tiggidytaggidy.cover.PictureHttp
import ng.tshia.tiggidytaggidy.identify.AcoustIdResult
import ng.tshia.tiggidytaggidy.identify.GenreLookup
import ng.tshia.tiggidytaggidy.identify.SearchResult
import ng.tshia.tiggidytaggidy.identify.ServiceHttp
import ng.tshia.tiggidytaggidy.identify.SuggestResult
import ng.tshia.tiggidytaggidy.lyrics.LookupResult
import ng.tshia.tiggidytaggidy.lyrics.LrclibHttp

/*
 * The job's requests to the outside services, each behind its [ServiceBreaker] door: a failure of
 * a service names it in its reason and, by the rules of the breaker, closes the door, so the songs
 * behind the first are not made to wait for a service that does not answer (SPEC-pipeline, "A
 * service that does not answer"). Only the job's own requests go through them; what the owner
 * asks for in the song view does not.
 */

/*
 * One lookup can make several requests (redirects, repeats after a wait): the network rule is asked
 * before each of them, so a lookup under way does not go on over mobile data when the Wi-Fi goes.
 */

/** [http], asked only while the network rule allows it. */
fun ServiceBreaker.checking(http: ServiceHttp) = ServiceHttp { request ->
    checkNetwork()
    http.send(request)
}

/** [http], asked only while the network rule allows it. */
fun ServiceBreaker.checking(http: LrclibHttp) = LrclibHttp { url, userAgent ->
    checkNetwork()
    http.get(url, userAgent)
}

/** [http], asked only while the network rule allows it. */
fun ServiceBreaker.checking(http: PictureHttp) = PictureHttp { url, headers, maxBytes ->
    checkNetwork()
    http.get(url, headers, maxBytes)
}

/** MusicBrainz's recording search, behind the door. */
fun ServiceBreaker.guardingSearch(
    search: (SongClues, String?) -> SearchResult,
): (SongClues, String?) -> SearchResult = { clues, heard ->
    guard(
        Service.MUSICBRAINZ,
        { (it as? SearchResult.TryLater)?.reason },
        { SearchResult.TryLater(it) },
    ) {
        search(clues, heard)
    }
}

/** MusicBrainz's one more search for a suggestion, behind the door. */
fun ServiceBreaker.guardingSuggestions(
    suggest: (SongClues) -> SuggestResult,
): (SongClues) -> SuggestResult = { clues ->
    guard(
        Service.MUSICBRAINZ,
        { (it as? SuggestResult.TryLater)?.reason },
        { SuggestResult.TryLater(it) },
    ) {
        suggest(clues)
    }
}

/**
 * MusicBrainz's genre lookups, behind a door of their own: the group's lookup tries once, and a
 * refusal of it says nothing about the recording search `identify` makes.
 */
fun ServiceBreaker.guardingGenres(
    lookUp: (recordingId: String, groupId: String?) -> GenreLookup,
): (String, String?) -> GenreLookup = { recording, group ->
    guard(
        Service.MUSICBRAINZ_GENRE,
        { (it as? GenreLookup.TryLater)?.reason },
        { GenreLookup.TryLater(it) },
    ) {
        lookUp(recording, group)
    }
}

/** AcoustID's lookup of a fingerprint, behind the door; null stays null (no lookup at all). */
fun ServiceBreaker.guardingFingerprints(
    lookUp: ((String, Long) -> AcoustIdResult)?,
): ((String, Long) -> AcoustIdResult)? = lookUp?.let { ask ->
    { fingerprint, seconds ->
        guard(
            Service.ACOUSTID,
            { (it as? AcoustIdResult.TryLater)?.reason },
            { AcoustIdResult.TryLater(it) },
        ) {
            ask(fingerprint, seconds)
        }
    }
}

/** LRCLIB's lookup, behind the door. */
fun ServiceBreaker.guardingLyrics(
    lookup: (String?, String?, String?, Long, String?) -> LookupResult,
): Lookup = Lookup { title, artist, album, durationMs, albumArtist ->
    // The door makes its own "try later" out of a failure; what the whole artist tag found goes
    // along (SPEC-lyrics-artist-fallback 9), and a closed door has none.
    var whole: Found? = null
    guard(
        Service.LRCLIB,
        {
            whole = (it as? LookupResult.TryLater)?.whole
            (it as? LookupResult.TryLater)?.reason
        },
        // A lookup the network cut short is asked again whole, and is no failed further request.
        { LookupResult.TryLater(it, whole.takeUnless { _ -> ServiceBreaker.isNetworkWait(it) }) },
    ) {
        lookup(title, artist, album, durationMs, albumArtist)
    }
}

/** The Cover Art Archive, behind the door. */
class GuardedCoverArchive(private val inner: CoverArchive, private val breaker: ServiceBreaker) :
    CoverArchive {
    override fun front(groupId: String, releaseId: String) = guard {
        inner.front(groupId, releaseId)
    }

    override fun small(groupId: String) = guard { inner.small(groupId) }

    override fun groupPreview(groupId: String) = guard { inner.groupPreview(groupId) }

    override fun releasePreview(releaseId: String) = guard { inner.releasePreview(releaseId) }

    override fun full(path: String) = guard { inner.full(path) }

    private fun guard(ask: () -> FrontResult): FrontResult =
        breaker.guard(
            Service.COVER_ARCHIVE,
            { (it as? FrontResult.TryLater)?.reason },
            { FrontResult.TryLater(it) },
            ask,
        )
}
