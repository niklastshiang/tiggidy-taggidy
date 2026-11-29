package ng.tshia.tiggidytaggidy.debug

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.AudioException
import ng.tshia.tiggidytaggidy.core.AudioProbe
import ng.tshia.tiggidytaggidy.library.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProbeAudioTest {
    private fun song(name: String) =
        Song(
            Uri.parse("content://media/external/audio/media/1"),
            "Music/",
            name,
            "audio/mpeg",
            1,
            1,
        )

    private val probe =
        AudioProbe(
            sourceRate = 44_100u,
            sourceChannels = 2u,
            durationMs = 361_234uL,
            skippedPackets = 3u,
            leadingOffsetMs = 48u,
            speechMs = 900uL,
            separationMs = 1_500uL,
            speechSamples = 1uL,
            separationSamples = 2uL,
        )

    @Test
    fun aProbeIsOneLine() {
        assertEquals(
            "tiggidy-test-a.mp3: 44100 Hz 2 ch, 361.2 s, speech 900 ms, separation 1500 ms, " +
                "skipped 3, offset 48 ms",
            formatProbe("tiggidy-test-a.mp3", probe),
        )
    }

    @Test
    fun onlyTestFilesAreProbed() {
        val probed = mutableListOf<String>()
        val lines =
            probeTestSongs(listOf(song("tiggidy-test-a.mp3"), song("real.mp3"))) {
                probed += it.displayName
                probe
            }
        assertEquals(listOf("tiggidy-test-a.mp3"), probed)
        assertEquals(1, lines.size)
    }

    @Test
    fun errorsAreShownPerSong() {
        val lines =
            probeTestSongs(listOf(song("tiggidy-test-a.opus"), song("tiggidy-test-b.mp3"))) {
                if (it.displayName.endsWith("opus")) throw AudioException.Unsupported("Opus")
                if (it.displayName.endsWith("mp3")) error("gone")
                probe
            }
        assertEquals(
            listOf(
                "tiggidy-test-a.opus: error (${AudioException.Unsupported("Opus").message})",
                "tiggidy-test-b.mp3: error (gone)",
            ),
            lines,
        )
    }

    @Test
    fun withoutTestSongsItSaysSo() {
        assertEquals(
            listOf("no tiggidy-test songs queued"),
            probeTestSongs(listOf(song("real.mp3"))) { probe },
        )
    }

    @Test
    fun peakMemoryIsReadFromVmHwm() {
        val status =
            "Name:\ttiggidy\nVmPeak:\t  900000 kB\nVmHWM:\t  524288 kB\nVmRSS:\t  400000 kB\n"
        assertEquals(512L, parsePeakMemoryMb(status))
        assertEquals("peak memory: 512 MB", peakMemoryLine(status))
    }

    @Test
    fun peakMemoryWithoutVmHwmIsUnknown() {
        assertNull(parsePeakMemoryMb("Name:\ttiggidy\nVmHWM:\tmany\n"))
        assertNull(parsePeakMemoryMb(""))
        assertEquals("peak memory: unknown", peakMemoryLine(null))
    }
}
