package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.File
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.MoodModels
import ng.tshia.tiggidytaggidy.core.readCoverToReplace
import ng.tshia.tiggidytaggidy.cover.AlbumSongs
import ng.tshia.tiggidytaggidy.cover.BeforeCovers
import ng.tshia.tiggidytaggidy.cover.CoverArchiveClient
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.Coverer
import ng.tshia.tiggidytaggidy.cover.CoversFound
import ng.tshia.tiggidytaggidy.cover.HttpPictureHttp
import ng.tshia.tiggidytaggidy.duplicates.SoundPrintMemory
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.identify.GenreClient
import ng.tshia.tiggidytaggidy.identify.HttpServiceHttp
import ng.tshia.tiggidytaggidy.identify.Identifier
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.MusicBrainzClient
import ng.tshia.tiggidytaggidy.identify.MusicBrainzSender
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.identify.acoustIdLookUp
import ng.tshia.tiggidytaggidy.library.ActiveWrites
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Library
import ng.tshia.tiggidytaggidy.library.MediaStoreFiles
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SafetyRow
import ng.tshia.tiggidytaggidy.library.SafetyRows
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.Suggestions
import ng.tshia.tiggidytaggidy.library.UndoSteps
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.readPluggedIn
import ng.tshia.tiggidytaggidy.loudness.LoudnessMemory
import ng.tshia.tiggidytaggidy.models.genreMoodStore
import ng.tshia.tiggidytaggidy.quality.QualityMemory
import ng.tshia.tiggidytaggidy.shell.index.SongIndex
import ng.tshia.tiggidytaggidy.shell.settings.settingsStore
import ng.tshia.tiggidytaggidy.tempo.TempoMemory

/**
 * The job's real [GenreMoodStep] around the [LoudnessStep] and the [TempoStep] around
 * [tagsAndCover], the plug state read for every song.
 */
fun songExtras(
    context: Context,
    database: QueueDatabase,
    queue: SongQueue,
    breaker: ServiceBreaker = ServiceBreaker(),
    atWork: SongAtWork = SongAtWork(),
): GenreMoodStep {
    val others = tagsAndCover(context, database, queue, breaker, atWork)
    val tempo =
        TempoStep(
            others,
            others::due,
            tempoDue(context, database),
            TempoMemory(database),
            pluggedIn = { readPluggedIn(context) },
            atWork = atWork,
        )
    val loudness =
        LoudnessStep(
            tempo,
            tempo::due,
            loudnessDue(context, database),
            LoudnessMemory(database),
            pluggedIn = { readPluggedIn(context) },
            atWork = atWork,
        )
    val quality =
        QualityStep(
            loudness,
            loudness::due,
            qualityDue(database),
            QualityMemory(database),
            pluggedIn = { readPluggedIn(context) },
            prints = SoundPrintMemory(database),
            atWork = atWork,
        )
    val identities = IdentityMemory(database)
    val genres = genreClient(breaker)
    return GenreMoodStep(
        quality,
        quality::due,
        genreMoodDue(context, database),
        GenreMoodMemory(database),
        identities::recall,
        breaker.guardingGenres(genres::lookUp),
        breaker = breaker,
        atWork = atWork,
    )
}

/**
 * The genre lookups are a door of their own, and a probe of it is one request ([breaker] knows
 * which).
 */
fun genreClient(breaker: ServiceBreaker): GenreClient =
    GenreClient(
        MusicBrainzSender(
            breaker.checking(HttpServiceHttp()),
            gentle = { breaker.isProbing(Service.MUSICBRAINZ_GENRE) },
        ),
    )

/**
 * The songs whose genre or mood is still to be worked on, by the index and the memories; with
 * [listening] false no model is ever to listen (the owner's "Look for suggestions").
 */
fun genreMoodDue(
    context: Context,
    database: QueueDatabase,
    listening: Boolean = true,
): GenreMoodDue {
    val memory = PipelineMemory(database)
    val identities = IdentityMemory(database)
    return GenreMoodDue(
        GenreMoodMemory(database),
        identities::recall,
        SongIndex(database)::all,
        leftAlone = { uri, stamp ->
            memory.recall(uri, stamp) == Memory.Failed || memory.isTakenBack(uri, stamp)
        },
        bar = { settingsStore(context).barItems.toSet() },
        pluggedIn = { readPluggedIn(context) },
        models = { if (listening) moodModels(context) else null },
        there = itemsThere(context, database),
    )
}

/**
 * The files of the mood models (EffNet and the Jamendo head) when both are ready; null while either
 * is missing (SPEC-genre-mood 10).
 */
fun moodModels(context: Context): MoodModels? {
    val store = genreMoodStore(context)
    val effnet = store.readyPath(EFFNET) ?: return null
    val head = store.readyPath(MOOD_HEAD) ?: return null
    return MoodModels(effnet.path, head.path)
}

/** The MAEST file (SPEC-genre-mood 4) when it is ready; null while it is not. */
fun maestPath(context: Context): String? = genreMoodStore(context).readyPath(MAEST)?.path

/**
 * The service's hearing of genres (pipeline-24): the songs [GenreMoodDue.toHear] names, with the
 * file's MAEST model, over the memory of [database].
 */
fun genreHearing(context: Context, database: QueueDatabase): GenreHearing {
    val due = genreMoodDue(context, database)
    val queue = SongQueue(database)
    val index = SongIndex(database)
    return GenreHearing(
        { includeBacklog ->
            val rows = due.toHear(includeBacklog)
            if (rows.isEmpty()) {
                emptyList()
            } else {
                val songs = queue.all().associateBy { it.uri }
                rows.mapNotNull { row ->
                    songs[row.uri]?.let { SongToHear(it, row.stamp, row.origin) }
                }
            }
        },
        { next ->
            index.get(next.song.uri)?.let { it.stamp == next.stamp && due.hearable(it) } ?: false
        },
        GenreMoodMemory(database),
        { maestPath(context) },
    )
}

private const val MAEST = "discogs-maest-30s-pw-73e-ts-quantized.onnx"
private const val EFFNET = "discogs-effnet-bsdynamic-1.onnx"
private const val MOOD_HEAD = "mtg_jamendo_moodtheme-discogs-effnet-1.onnx"

/** The songs whose tempo is still to be measured, by the index and the memories of [database]. */
fun tempoDue(context: Context, database: QueueDatabase): TempoDue {
    val memory = PipelineMemory(database)
    return TempoDue(
        TempoMemory(database),
        SongIndex(database)::all,
        leftAlone = { uri, stamp ->
            memory.recall(uri, stamp) == Memory.Failed || memory.isTakenBack(uri, stamp)
        },
        bar = { settingsStore(context).barItems.toSet() },
        there = itemsThere(context, database),
    )
}

/** The songs whose loudness is still to be measured, by the index and the memories (rule 9). */
fun loudnessDue(context: Context, database: QueueDatabase): LoudnessDue {
    val memory = PipelineMemory(database)
    return LoudnessDue(
        LoudnessMemory(database),
        SongIndex(database)::all,
        leftAlone = { uri, stamp ->
            memory.recall(uri, stamp) == Memory.Failed || memory.isTakenBack(uri, stamp)
        },
        bar = { settingsStore(context).barItems.toSet() },
        there = itemsThere(context, database),
    )
}

/**
 * The songs whose file is still to be checked for damage and fake quality (rule 6), or to be
 * listened to for its fingerprint (SPEC-duplicates 9).
 */
fun qualityDue(database: QueueDatabase): QualityDue {
    return QualityDue(
        QualityMemory(database),
        SongIndex(database)::all,
        SoundPrintMemory(database),
    )
}

/** The names to suggest, from what identify remembers (SPEC-names 6, 8). */
fun nameDiffers(context: Context, database: QueueDatabase): NameDiffers {
    val index = SongIndex(database)
    return NameDiffers(
        IdentityMemory(database),
        suggestionStore(context, database),
        Declined(database),
        index::get,
        index::all,
    )
}

/**
 * The album, year, track number and genre to suggest, from what identify and genre-mood remember
 * (SPEC-suggestions 3).
 */
fun tagDiffers(context: Context, database: QueueDatabase): TagDiffers {
    val index = SongIndex(database)
    return TagDiffers(
        IdentityMemory(database),
        suggestionStore(context, database),
        Declined(database),
        GenreMoodMemory(database),
        index::get,
        index::all,
    )
}

/** Everything that differs from what the services know: names, album, year, track number. */
fun differs(context: Context, database: QueueDatabase): Differs =
    Differs(nameDiffers(context, database), tagDiffers(context, database))

/**
 * What the job's identify step does for a song it got an answer for (SPEC-suggestions 3): the
 * differences of that song are judged, and of no other.
 */
fun answeredSyncs(differs: Differs): (Song) -> Unit = { song -> differs.sync(song.uri) }

/** The suggestions of the app, with the covers that wait in `filesDir/suggestions/`. */
fun suggestionStore(context: Context, database: QueueDatabase): Suggestions =
    Suggestions(database, File(context.filesDir, "suggestions"))

/**
 * Whether an item of a song counts as there (a waiting suggestion, or a no that holds), read from
 * the stores of [database] at the moment of each question; every list of due songs and the job ask
 * it.
 */
fun itemsThere(context: Context, database: QueueDatabase): ItemsThere {
    val settled =
        SettledItems(
            suggestionStore(context, database),
            Declined(database),
            SongIndex(database)::get,
        )
    return settled::isThere
}

/**
 * The gate in front of every write the app makes by itself (SPEC-suggestions 5): [inner] is written
 * to as release 6 did in the automatic mode, and in the manual mode the plan is kept as
 * suggestions. The mode is read from the settings at the moment of each write. The one place that
 * turns a library into a [SelfLibrary]; `LibraryCallersTest` knows it.
 */
fun selfLibrary(context: Context, database: QueueDatabase, inner: Library): SelfLibrary =
    GatedLibrary(
        inner,
        { settingsStore(context).writeMode },
        SuggestionPlans(
            suggestionStore(context, database),
            Declined(database),
            SongIndex(database)::get,
        ),
        // The manual mode's look at a song and its store or drop happen while no write or undo of
        // the song can begin (the same claim every write of this process takes).
        ActiveWrites.PROCESS::whileIdle,
        { uri, stamp -> SafetyRows(database).following(uri).any { it.stamp == stamp } },
        // The system's answer, asked for each song (SPEC-write-grants 2); never a request.
        { song -> song.uri in MediaStoreFiles(context).hasWriteGrant(listOf(song.uri)) },
    )

/**
 * Whether the app may write to a song now, by the same rule as the gate of [selfLibrary] (the
 * system's answer in the automatic mode, nothing needed in the manual mode, where nothing is
 * written): for the counts that decide whether the service has work (SPEC-write-grants, second
 * slice). Never requests anything.
 */
fun canWriteNow(context: Context): (Song) -> Boolean {
    val files = MediaStoreFiles(context)
    return { song ->
        settingsStore(context).writeMode == WriteMode.MANUAL ||
            song.uri in files.hasWriteGrant(listOf(song.uri))
    }
}

/** The job's cleaning of names, the bar read from the settings for every song. */
fun nameCleaning(context: Context) = NameCleaning({ settingsStore(context).barItems.toSet() })

/** The songs whose name the job would clean, by the index and the memory of [database]. */
fun namesDue(context: Context, database: QueueDatabase): NamesDue {
    val memory = PipelineMemory(database)
    return NamesDue(
        nameCleaning(context),
        SongIndex(database)::all,
        leftAlone = { uri, stamp ->
            memory.recall(uri, stamp) == Memory.Failed || memory.isTakenBack(uri, stamp)
        },
        there = itemsThere(context, database),
    )
}

/**
 * A write of the app that is not the job's changed a file from one stamp to another: what
 * `identify`, `cover`, `tempo`, `loudness`, `quality` and `genre-mood` remember of the song goes
 * along, and the covers the swipe found (SPEC-identify 8, SPEC-cover 11 and 13, SPEC-tempo 14,
 * SPEC-genre-mood 11 and 15, SPEC-quality-check 5, SPEC-more-tags 11), and the fingerprint
 * (SPEC-duplicates 11).
 */
fun extrasFollow(database: QueueDatabase): (Uri, FileStamp, FileStamp) -> Unit =
    { song, before, after ->
        IdentityMemory(database).follow(song, before, after)
        OwnersWords.PROCESS.follow(song, before, after)
        CoverMemory(database).follow(song, before, after)
        TempoMemory(database).follow(song, before, after)
        LoudnessMemory(database).follow(song, before, after)
        QualityMemory(database).follow(song, before, after)
        SoundPrintMemory(database).follow(song, before, after)
        GenreMoodMemory(database).follow(song, before, after)
        CoversFound.follow(database, song, before, after)
        Suggestions.moveRows(database, song, before, after)
    }

/**
 * The owner changed [items] of a song himself (a swipe, half or double BPM, a name, the lyrics
 * clean-up): what waits for those items in the file as it is now ends; other rows stay.
 */
fun ownersItemsEnd(database: QueueDatabase): (Uri, FileStamp, Set<SuggestionItem>) -> Unit =
    { song, stamp, items ->
        Suggestions.endItems(database, song, stamp, items)
    }

/**
 * An undo changed a file from one stamp to another: what `identify`, `tempo`, `loudness`, `quality`
 * and `genre-mood` remember goes along, and the covers the swipe found (the file's cover is then
 * one of them, or the one before the app). The cover's memory is of the cover that was taken back
 * and stays behind on purpose (SPEC-cover 11).
 */
fun undoFollow(database: QueueDatabase): (Uri, FileStamp, FileStamp) -> Unit =
    { song, before, after ->
        IdentityMemory(database).follow(song, before, after)
        OwnersWords.PROCESS.follow(song, before, after, withCover = false)
        TempoMemory(database).follow(song, before, after)
        LoudnessMemory(database).follow(song, before, after)
        QualityMemory(database).follow(song, before, after)
        SoundPrintMemory(database).follow(song, before, after)
        GenreMoodMemory(database).follow(song, before, after)
        CoversFound.follow(database, song, before, after)
        // What waits goes along, like everything else (SPEC-suggestions 12, as amended): an item
        // the
        // taken-back step wrote has no row (a write consumes its row), and the rows of other items
        // are still true of the file, so none is dropped. The noes are not tied to a stamp.
        Suggestions.moveRows(database, song, before, after)
    }

/**
 * The app settled a write that did not end (the process died in it), which gave the file another
 * stamp: everything remembered of the song goes along, the count of its attempts too. When the row
 * is of an undo (it leads from the newest step's file after back to the one before), what an undo
 * takes along does.
 */
fun settledFollow(database: QueueDatabase): (SafetyRow, FileStamp) -> Unit = { row, after ->
    SongQueue(database).keep(row.uri, after)
    val step = UndoSteps(database).newest(row.uri)
    val undo = step != null && step.shaAfter == row.shaBefore && step.shaBefore == row.shaAfter
    if (undo) {
        undoFollow(database)(row.uri, row.stamp, after)
    } else {
        PipelineMemory(database).follow(row.uri, row.stamp, after)
        extrasFollow(database)(row.uri, row.stamp, after)
    }
}

/**
 * The job's real [TagsAndCover]: MusicBrainz and the Cover Art Archive over HTTP, the memories in
 * the queue's database, the covers before the app in `filesDir/covers/before/`, the album's songs
 * from the index, the bar and the cover step from the settings, read again for every song.
 */
fun tagsAndCover(
    context: Context,
    database: QueueDatabase,
    queue: SongQueue,
    breaker: ServiceBreaker = ServiceBreaker(),
    atWork: SongAtWork = SongAtWork(),
): TagsAndCover {
    val memory = PipelineMemory(database)
    val identities = IdentityMemory(database)
    val covers = CoverMemory(database)
    val index = SongIndex(database)
    val files = MediaStoreFiles(context)
    val differs = differs(context, database)
    val today = { LocalDate.now().toEpochDay() }
    val minSide = { settingsStore(context).coverQuality.minPx.toUInt() }
    val maxSide = { settingsStore(context).coverMaxSide }
    val musicBrainz =
        MusicBrainzClient(
            breaker.checking(HttpServiceHttp()),
            gentle = { breaker.isProbing(Service.MUSICBRAINZ) },
        )
    return TagsAndCover(
        // AcoustID is asked only with the app's and the owner's key (decision 2), read for every
        // song; without them songs are searched by text.
        identifier =
            Identifier(
                breaker.guardingSearch(musicBrainz::search),
                identities,
                today,
                lookUp = { breaker.guardingFingerprints(acoustIdLookUp(context)) },
                suggest = breaker.guardingSuggestions(musicBrainz::suggest),
                acoustIdDown = { breaker.reasonNotAsked(Service.ACOUSTID) },
                answered = answeredSyncs(differs),
            ),
        identities = identities,
        coverer =
            Coverer(
                GuardedCoverArchive(
                    CoverArchiveClient(breaker.checking(HttpPictureHttp())),
                    breaker,
                ),
                covers,
                BeforeCovers(File(context.filesDir, "covers/before")),
                readCover = { uri -> coverOf(files, uri) },
                minSide = minSide,
                maxSide = maxSide,
                today = today,
            ),
        covers = covers,
        coversFound = CoversFound(database, File(context.filesDir, "covers/found")),
        quality = QualityMemory(database),
        genres = GenreMoodMemory(database),
        albumSongs =
            AlbumSongs(index::all) { uri, stamp ->
                (identities.recall(uri, stamp) as? Recalled.Found)?.identity
            },
        indexed = index::get,
        allIndexed = index::all,
        requeue = queue::requeue,
        bar = { settingsStore(context).barItems.toSet() },
        minSide = minSide,
        coverSwitches = { settingsStore(context).coverSwitches },
        there = itemsThere(context, database),
        leftAlone = { uri, stamp ->
            memory.recall(uri, stamp) == Memory.Failed || memory.isTakenBack(uri, stamp)
        },
        atWork = atWork,
    )
}

/**
 * The cover of the song at [uri], a back cover alone not counted; null when it has none or cannot
 * be read.
 */
private fun coverOf(files: MediaStoreFiles, uri: Uri): ByteArray? =
    try {
        files.openRead(uri).use { readCoverToReplace(it.fd) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.i("TiggidyPipeline", "the cover of $uri cannot be read: $e")
        null
    }
