package ng.tshia.tiggidytaggidy.library

/** What a [SongSink] did with a song. */
enum class SinkResult {
    /** The song is finished; the run marks it done. */
    DONE,

    /** The song cannot be processed now (for example changed while read); retried next run. */
    SKIPPED,

    /** The sink cannot take songs yet; the song stays queued and the run ends. */
    NOT_READY,

    /**
     * The song's step hit an I/O error (a storage that is not there, a descriptor the core cannot
     * use): the song is skipped and its attempt counted, but three such songs in a row in one run
     * end the run (SPEC-pipeline, "One song never stops the others").
     */
    IO_ERROR,

    /**
     * The app has no write grant for the song (SPEC-write-grants 3): nothing was looked up, heard,
     * aligned or written. The run sets it aside as waiting for the app to be opened, does not count
     * it as skipped, failed or not ready, and goes on with the next song.
     */
    WAITS,

    /**
     * The song was worked on as far as it goes without a lookup that waits for a network
     * (SPEC-work-offline 3). The run keeps it as waiting for one and goes on with the next song.
     */
    WAITS_FOR_NETWORK,
}

/** Where the library hands a song to be processed; `pipeline` implements it. */
fun interface SongSink {
    /** Handles [song] and says what became of it. */
    suspend fun process(song: Song): SinkResult
}
