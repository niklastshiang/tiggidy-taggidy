package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.duplicates.SoundPrintMemory
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LibraryRun
import ng.tshia.tiggidytaggidy.library.MediaLibrary
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.writeGuard
import ng.tshia.tiggidytaggidy.loudness.LoudnessMemory
import ng.tshia.tiggidytaggidy.lyrics.HttpLrclibHttp
import ng.tshia.tiggidytaggidy.lyrics.LrclibClient
import ng.tshia.tiggidytaggidy.shell.index.IndexingLibrary
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.index.songIndexer
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.tempo.TempoMemory

/**
 * The claim of the owner's lookup (SPEC-suggestions 17): [work] runs in the place of a run of the
 * job ([LibraryRun.inPlaceOfARun], released on every ending), never while the alignment service is
 * at work ([aligning]) or "Accept all" is ([acceptAllAtWork]); null, and nothing done, otherwise.
 */
suspend fun <T : Any> lookupClaim(
    aligning: () -> Boolean,
    acceptAllAtWork: () -> Boolean,
    work: suspend () -> T,
): T? = if (aligning() || acceptAllAtWork()) null else LibraryRun.inPlaceOfARun(work)

/**
 * The owner's "Look for suggestions" on the real files, services and memories (SPEC-suggestions
 * 17): the job's [Pipeline] behind the gate of the app's own writes, with the genre step and the
 * cover step but no tempo, no quality check and no model; every lookup gets a breaker, a lyrics
 * note and clients of its own. [exclusively] is the claim.
 */
fun songLookup(
    context: Context,
    database: QueueDatabase,
    queue: SongQueue,
    exclusively: suspend (suspend () -> LookedUp) -> LookedUp?,
): SongLookup {
    val index = SongIndex(database)
    return SongLookup(
        parts = { lookupParts(context, database, queue) },
        pipeline = PipelineMemory(database),
        identities = IdentityMemory(database),
        covers = CoverMemory(database),
        genres = GenreMoodMemory(database),
        suggestions = suggestionStore(context, database),
        indexed = index::get,
        genreWanted = { BarItem.SUBGENRE in settingsStore(context).barItems },
        judge = answeredSyncsOfUri(differs(context, database)),
        exclusively = exclusively,
    )
}

private fun answeredSyncsOfUri(differs: Differs): (Uri) -> Unit = { differs.sync(it) }

/**
 * What the steps at the charger remember of a file and the chain of the lookup has no step for: the
 * tempo, the loudness (SPEC-more-tags 11) and the fingerprint (SPEC-duplicates 11).
 */
internal fun measuredFollow(database: QueueDatabase): (Uri, FileStamp, FileStamp) -> Unit =
    { uri, before, after ->
        TempoMemory(database).follow(uri, before, after)
        LoudnessMemory(database).follow(uri, before, after)
        SoundPrintMemory(database).follow(uri, before, after)
    }

private fun lookupParts(
    context: Context,
    database: QueueDatabase,
    queue: SongQueue,
): LookupParts {
    val breaker = ServiceBreaker()
    val genres = breaker.guardingGenres(genreClient(breaker)::lookUp)
    val steps =
        GenreMoodStep(
            tagsAndCover(context, database, queue, breaker),
            { emptyList() },
            genreMoodDue(context, database, listening = false),
            GenreMoodMemory(database),
            IdentityMemory(database)::recall,
            genres,
            breaker = breaker,
        )
    val extras = FollowingExtras(steps, measuredFollow(database))
    val lyricsLater = LyricsLater()
    val lrclib = LrclibClient(HttpLrclibHttp())
    val pipeline =
        Pipeline(
            selfLibrary(
                context,
                database,
                IndexingLibrary(
                    MediaLibrary(
                        MediaStoreFiles(context),
                        queue,
                        writeGuard(context),
                        atTheTap = true,
                    ),
                    songIndexer(context),
                ),
            ),
            breaker.guardingLyrics(lrclib::lookup),
            PipelineMemory(database),
            lyricsWanted = { settingsStore(context).lyricsWanted },
            checkWanted = { settingsStore(context).checkLyrics },
            extras = extras,
            cleaning = nameCleaning(context),
            there = itemsThere(context, database),
            ownText = OwnersLyrics(database)::has,
            lyricsLater = lyricsLater,
        )
    return LookupParts(pipeline, breaker, lyricsLater, genres)
}
