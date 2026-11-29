package ng.tshia.tiggidytaggidy.debug

import java.util.Locale
import ng.tshia.tiggidytaggidy.core.AudioProbe
import ng.tshia.tiggidytaggidy.library.Song

/** Only songs whose display name starts with this are probed (the debug safety rule). */
const val TEST_FILE_PREFIX = "tiggidy-test"

private const val MS_PER_SECOND = 1000.0
private const val KB_PER_MB = 1024

/** One line for [probe] of the song called [name]. */
fun formatProbe(name: String, probe: AudioProbe): String {
    val seconds = String.format(Locale.ROOT, "%.1f", probe.durationMs.toDouble() / MS_PER_SECOND)
    return "$name: ${probe.sourceRate} Hz ${probe.sourceChannels} ch, $seconds s, " +
        "speech ${probe.speechMs} ms, separation ${probe.separationMs} ms, " +
        "skipped ${probe.skippedPackets}, offset ${probe.leadingOffsetMs} ms"
}

/**
 * Probes every song of [songs] whose name starts with [TEST_FILE_PREFIX] and returns one line per
 * song: the result, or the error. Other songs are not touched.
 */
fun probeTestSongs(songs: List<Song>, probe: (Song) -> AudioProbe): List<String> {
    val tests = songs.filter { it.displayName.startsWith(TEST_FILE_PREFIX) }
    if (tests.isEmpty()) return listOf("no $TEST_FILE_PREFIX songs queued")
    return tests.map { song ->
        try {
            formatProbe(song.displayName, probe(song))
        } catch (e: Exception) {
            "${song.displayName}: error (${e.message})"
        }
    }
}

/** The value of the `/proc/self/status` line [key] (such as `VmHWM`) in MB, or null. */
fun parseStatusMb(status: String, key: String): Long? {
    val kb =
        status
            .lineSequence()
            .firstOrNull { it.startsWith("$key:") }
            ?.removePrefix("$key:")
            ?.trim()
            ?.removeSuffix("kB")
            ?.trim()
            ?.toLongOrNull()
    return kb?.div(KB_PER_MB)
}

/** The peak resident memory in MB from the text of `/proc/self/status` (`VmHWM`), or null. */
fun parsePeakMemoryMb(status: String): Long? = parseStatusMb(status, "VmHWM")

/** The line that reports the peak memory of the process. */
fun peakMemoryLine(status: String?): String {
    val mb = status?.let(::parsePeakMemoryMb)
    return "peak memory: ${mb ?: "unknown"}${if (mb != null) " MB" else ""}"
}
