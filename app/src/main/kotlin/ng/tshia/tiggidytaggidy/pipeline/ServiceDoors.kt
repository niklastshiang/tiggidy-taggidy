package ng.tshia.tiggidytaggidy.pipeline

/** A service that would not be asked now: [reason] is what `safeReason` built, never more. */
data class ClosedDoor(val service: Service, val reason: String, val remainingMs: Long)

/**
 * The doors of the outside services and the songs whose lyrics wait for LRCLIB, as one holder for
 * the whole process (SPEC-status 7, library-35): the job's factory, the status card and the details
 * view read the same ones. Held in memory only; a new run resets the doors (`ServiceBreaker.reset`)
 * and clears the songs ([LyricsLater.clear]), so a killed process loses nothing that matters.
 */
class ServiceDoors(breaker: ServiceBreaker? = null, val lyricsLater: LyricsLater = LyricsLater()) {
    /** The network rule of the job's requests, told by each run whose it is. */
    val network = RequestNetwork()

    val breaker: ServiceBreaker = breaker ?: ServiceBreaker(network::mayAsk)

    /** The services that would not be asked now, in the order of [Service], with the time left. */
    fun closed(): List<ClosedDoor> =
        Service.entries.mapNotNull { service ->
            val reason = breaker.reasonClosed(service) ?: return@mapNotNull null
            val left = breaker.closedForMs(service) ?: return@mapNotNull null
            ClosedDoor(service, reason, left)
        }

    /** How many songs wait for LRCLIB's answer. */
    fun songsWaitingForLyrics(): Int = lyricsLater.size()

    companion object {
        /** The process's one holder. */
        val shared = ServiceDoors()
    }
}
