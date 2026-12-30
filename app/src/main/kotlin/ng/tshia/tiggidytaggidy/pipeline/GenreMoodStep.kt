package ng.tshia.tiggidytaggidy.pipeline

import android.net.Uri
import android.util.Log
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.GenreException
import ng.tshia.tiggidytaggidy.core.Mood
import ng.tshia.tiggidytaggidy.core.MoodModels
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.TagsException
import ng.tshia.tiggidytaggidy.core.hearMoods
import ng.tshia.tiggidytaggidy.core.moodName
import ng.tshia.tiggidytaggidy.core.readSongDetails
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.FieldState
import ng.tshia.tiggidytaggidy.genremood.GenreMoodMemory
import ng.tshia.tiggidytaggidy.genremood.GenreSource
import ng.tshia.tiggidytaggidy.identify.GenreLookup
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NewNames
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/**
 * The songs whose genre or mood is still to be worked on (SPEC-genre-mood 1, 3, 8, 10, 11): every
 * row of the index ([allIndexed]) that misses what is on the bar and has not been settled.
 * [identities] says whether a song is recognised: the genre of one that is not is the listening's
 * (pipeline-24), not this. [models] are the mood models' files, null while they are not all ready;
 * a song that is [leftAlone] (failed, or taken back by the owner) is none of them.
 */
class GenreMoodDue(
    private val memory: GenreMoodMemory,
    private val identities: (Uri, FileStamp) -> Recalled,
    private val allIndexed: () -> List<IndexedSong>,
    private val leftAlone: (Uri, FileStamp) -> Boolean,
    private val bar: () -> Set<BarItem>,
    private val pluggedIn: () -> Boolean,
    private val models: () -> MoodModels?,
    /** Whether an item counts as there: it waits as a suggestion or was declined (pipeline-27). */
    private val there: ItemsThere = NOTHING_THERE,
) {
    /** Whether [item] of the file as it is ([stamp]) is settled by a suggestion or a no. */
    fun isThere(uri: Uri, stamp: FileStamp, item: SuggestionItem): Boolean = there(uri, stamp, item)

    /** Whether the app is to fill the genre; read for every song. */
    fun genreWanted(): Boolean = BarItem.SUBGENRE in bar()

    /** Whether the app is to fill the mood. */
    fun moodWanted(): Boolean = BarItem.MOOD in bar()

    /**
     * The models to listen with now: the mood is on the bar, the phone is plugged in, they are
     * ready.
     */
    fun listeningWith(): MoodModels? = if (moodWanted() && pluggedIn()) models() else null

    /** Whether any of the two is to be worked on now. */
    fun wanted(): Boolean = genreWanted() || listeningWith() != null

    /** Whether the phone is plugged in now. */
    fun charging(): Boolean = pluggedIn()

    /**
     * The songs; those that were there before the app only with [includeBacklog]. A mood still to
     * be heard counts whether or not the phone is plugged in (it is work left for a charging run,
     * SPEC-genre-mood 3); with [withoutCharger] only the work that needs none is counted, and with
     * [withoutLookups] only the work that asks no service (SPEC-work-offline 3).
     */
    fun songs(
        includeBacklog: Boolean = true,
        withoutCharger: Boolean = false,
        withoutLookups: Boolean = false,
    ): List<Uri> {
        val genre = genreWanted()
        val mood = moodWanted()
        if (!genre && !mood) return emptyList()
        val listening = !withoutCharger && models() != null
        return allIndexed()
            .filter { includeBacklog || it.origin != Origin.BACKLOG }
            .filter { row ->
                val recalled = memory.recall(row.uri, row.stamp)
                (genre && genreDue(row, recalled.genre, !withoutLookups)) ||
                    (mood && moodDue(row, recalled.mood, listening))
            }
            .filterNot { leftAlone(it.uri, it.stamp) }
            .map { it.uri }
    }

    /**
     * The songs the foreground service hears for their genre (SPEC-genre-mood 1, 3, 9): while
     * "Subgenre" is on the bar, a song whose genre the bar misses, that is not [leftAlone], and
     * whose genre MusicBrainz was asked for without an answer ("asked") or was not asked for
     * because `identify` could not recognise the song or was unsure of it. A song with no identity
     * remembered yet is the job's first: it is searched there. A genre found, written or unhearable
     * is not heard. New songs come before existing ones, which only come with [includeBacklog];
     * each group by the day it was added.
     */
    fun toHear(includeBacklog: Boolean = true): List<IndexedSong> {
        if (!genreWanted()) return emptyList()
        return allIndexed()
            .filter { includeBacklog || it.origin != Origin.BACKLOG }
            .filter(::hearable)
            .sortedWith(
                compareBy({ it.origin != Origin.NEW }, { it.dateAdded }, { it.uri.toString() }),
            )
    }

    /**
     * Whether [row] is a song to hear as [toHear] reads it (the bar's genre, the memory, not left
     * alone); the check the service makes again for one song before it hears it.
     */
    fun hearable(row: IndexedSong): Boolean =
        genreWanted() &&
            missesGenre(row.toDetails()) &&
            !there(row.uri, row.stamp, SuggestionItem.GENRE) &&
            heardFor(row) &&
            !leftAlone(row.uri, row.stamp)

    private fun heardFor(row: IndexedSong): Boolean =
        when (memory.recall(row.uri, row.stamp).genre.state) {
            FieldState.Asked -> true
            FieldState.NotYet ->
                identities(row.uri, row.stamp).let {
                    it is Recalled.NotFound || it is Recalled.Unsure
                }
            else -> false
        }

    /** A genre the bar misses, found and not written, or not asked yet for a recognised song. */
    private fun genreDue(row: IndexedSong, field: Field, lookups: Boolean): Boolean =
        missesGenre(row.toDetails()) &&
            !there(row.uri, row.stamp, SuggestionItem.GENRE) &&
            (field.state == FieldState.Found ||
                (lookups &&
                    field.state == FieldState.NotYet &&
                    identities(row.uri, row.stamp) is Recalled.Found))

    /** An empty mood, found and not written, or still to be heard while that can be done. */
    private fun moodDue(row: IndexedSong, field: Field, listening: Boolean): Boolean =
        row.mood.isNullOrBlank() &&
            !there(row.uri, row.stamp, SuggestionItem.MOOD) &&
            (field.state == FieldState.Found || (listening && !field.settled))
}

/**
 * `genre-mood` in the job (SPEC-genre-mood 1 to 3, 5 to 8, 11 to 15), around the [others] of a
 * song's one write. While the song is open the mood is heard, when it is empty, "Mood" is on the
 * bar, the phone is plugged in and the models are ready; what was heard is remembered at once. The
 * genre is looked up at MusicBrainz after the others have found their part (they recognise the
 * song, which is what the lookup needs), for a song that is recognised and whose genre is empty or
 * only a top category; what was found is remembered at once, and a run that could not write it
 * leaves it to the next, which does not ask or listen again. A field that has a value is never
 * written. A model that fails ends the listening of the run, not the lookups ([newRun] begins
 * another). After the app's own write the memory goes along with the file ([written]).
 */
class GenreMoodStep(
    private val others: SongExtras,
    private val othersDue: () -> List<Uri>,
    private val due: GenreMoodDue,
    private val memory: GenreMoodMemory,
    private val identities: (Uri, FileStamp) -> Recalled,
    private val lookUp: (recordingId: String, groupId: String?) -> GenreLookup,
    private val readDetails: (Int) -> SongDetails = ::readSongDetails,
    private val hear: (Int, MoodModels) -> List<Mood> = ::hearMoods,
    /**
     * The doors of the outside services: [newRun] lets every closed door probe again (a
     * continuation does not call it, so a door stays closed through a run's continuations).
     */
    private val breaker: ServiceBreaker? = null,
    /** Is told which step the song is at (SPEC-studio-view 3). */
    private val atWork: SongAtWork = SongAtWork(),
) : SongExtras {
    /** A model failed in this run: no more listening until [newRun]. */
    private var listeningStopped = false

    /** A new run begins (not its continuation): the listening may be tried again. */
    fun newRun() {
        listeningStopped = false
        breaker?.reset()
    }

    override fun wanted(): Boolean = others.wanted() || due.wanted()

    /**
     * The songs with work that is due, the others' first; while unplugged only the work that needs
     * no charger: the genre's lookups and what is found and not written yet.
     */
    fun due(): List<Uri> = (othersDue() + due.songs(withoutCharger = !due.charging())).distinct()

    override fun checkOnly(song: Song, stamp: FileStamp, fd: Int) =
        others.checkOnly(song, stamp, fd)

    override fun read(song: Song, stamp: FileStamp, fd: Int, names: NewNames?): PendingExtras? {
        val pending = others.read(song, stamp, fd, names)
        if (!due.genreWanted() && !due.moodWanted()) return pending
        val details = detailsOf(song, fd) ?: return pending
        val genreOpen =
            due.genreWanted() &&
                missesGenre(details) &&
                !due.isThere(song.uri, stamp, SuggestionItem.GENRE)
        val moodOpen =
            due.moodWanted() &&
                details.mood.isNullOrBlank() &&
                !due.isThere(song.uri, stamp, SuggestionItem.MOOD)
        if (!genreOpen && !moodOpen) return pending
        val recalled = memory.recall(song.uri, stamp)
        val moods = if (moodOpen) moodsToWrite(song, stamp, fd, recalled.mood) else null
        val remembered = recalled.genre.takeIf { genreOpen && it.state == FieldState.Found }?.values
        val lookup = genreOpen && recalled.genre.state == FieldState.NotYet
        if (moods == null && remembered == null && !lookup) return pending
        if (lookup) atWork.plan(WorkStep.GENRE)
        return PendingExtras {
            val inner = pending?.find() ?: ExtrasFound.Nothing
            // A service that did not answer costs the song its part of the write, not the moods
            // and the genres it has: the lookups still go on for a song identify recognised.
            var genreLater: String? = null
            val genres =
                remembered
                    ?: if (lookup) {
                        when (val looked = lookedUp(song, stamp)) {
                            is Looked.Names -> looked.names
                            Looked.None -> null
                            is Looked.Later -> {
                                genreLater = looked.later.reason
                                null
                            }
                        }
                    } else {
                        null
                    }
            val found =
                if (genres == null && moods == null) {
                    inner
                } else {
                    inner.carrying { it.withGenreMood(genres, moods) }
                }
            when {
                genreLater == null || found.dueLater != null -> found
                found is ExtrasFound.Write -> found.withLater(genreLater)
                else -> ExtrasFound.TryLater(genreLater)
            }
        }
    }

    /**
     * The details of the file; null when its tag cannot be walked: the write would refuse it, and
     * the song is not to lose its other work for it.
     */
    private fun detailsOf(song: Song, fd: Int): SongDetails? =
        try {
            readDetails(fd)
        } catch (e: TagsException) {
            if (e is TagsException.Io) throw e
            Log.i("TiggidyPipeline", "${song.displayName}: genre and mood cannot be read: $e")
            null
        }

    /** The moods to write for the open file: from the memory, or heard now; null: none. */
    private fun moodsToWrite(song: Song, stamp: FileStamp, fd: Int, field: Field): List<String>? {
        if (field.state == FieldState.Found) return field.values
        if (field.settled) return null
        val models = due.listeningWith()
        if (models == null || listeningStopped) return null
        atWork.begin(WorkStep.MOOD)
        val moods = heard(song, stamp, fd, models)
        atWork.end(WorkStep.MOOD, StepState.of(moods != null, later = null))
        return moods
    }

    private fun heard(song: Song, stamp: FileStamp, fd: Int, models: MoodModels): List<String>? {
        val moods =
            try {
                hear(fd, models)
            } catch (e: GenreException) {
                Log.i("TiggidyPipeline", "${song.displayName}: no mood heard: $e")
                when (e) {
                    is GenreException.Unsupported -> remember(song, stamp, Field.cannotBeHeard())
                    is GenreException.Damaged,
                    is GenreException.TooShort -> remember(song, stamp, Field.nothingHeard())
                    // The model, not the song: nothing is remembered and no song is heard more.
                    is GenreException.Model,
                    is GenreException.BadAnswer -> listeningStopped = true
                }
                return null
            }
        if (moods.isEmpty()) {
            remember(song, stamp, Field.nothingHeard())
            return null
        }
        val names = moods.map(::moodName)
        remember(song, stamp, Field.found(names))
        return names
    }

    private fun remember(song: Song, stamp: FileStamp, mood: Field) =
        memory.remember(song.uri, stamp, mood = mood)

    /** What the lookup of a song's genre came to. */
    private sealed interface Looked {
        data class Names(val names: List<String>) : Looked

        data object None : Looked

        data class Later(val later: ExtrasFound.TryLater) : Looked
    }

    /**
     * The genres MusicBrainz knows for [song], remembered at once. A song that is not recognised is
     * not asked about and nothing is remembered: the listening goes on, and should `identify`
     * recognise it later the next run asks (SPEC-genre-mood 3). "Asked" is only an answer without a
     * genre.
     */
    private fun lookedUp(song: Song, stamp: FileStamp): Looked {
        val identity =
            (identities(song.uri, stamp) as? Recalled.Found)?.identity
                ?: return Looked.None.also { atWork.drop(WorkStep.GENRE) }
        atWork.begin(WorkStep.GENRE)
        return when (val answer = lookUp(identity.recordingId, identity.release?.groupId)) {
            is GenreLookup.TryLater -> {
                atWork.end(WorkStep.GENRE, StepState.of(found = false, answer.reason))
                Looked.Later(ExtrasFound.TryLater(answer.reason))
            }
            is GenreLookup.Answer -> {
                if (answer.names.isEmpty()) {
                    atWork.end(WorkStep.GENRE, StepState.NOTHING)
                    memory.remember(song.uri, stamp, genre = Field.asked())
                    Looked.None
                } else {
                    atWork.end(WorkStep.GENRE, StepState.FOUND)
                    memory.remember(
                        song.uri,
                        stamp,
                        genre = Field.found(answer.names, GenreSource.MUSICBRAINZ),
                    )
                    Looked.Names(answer.names)
                }
            }
        }
    }

    override fun written(
        song: Song,
        before: FileStamp,
        after: FileStamp?,
        found: ExtrasFound.Write?,
    ) {
        others.written(song, before, after, found)
        if (after == null) return
        memory.follow(song.uri, before, after)
        // Only what this write carried is in the file now; a found field it did not carry is
        // written by a later run.
        memory.markWritten(
            song.uri,
            after,
            genre = found?.genres != null,
            mood = found?.moods != null,
        )
    }
}
