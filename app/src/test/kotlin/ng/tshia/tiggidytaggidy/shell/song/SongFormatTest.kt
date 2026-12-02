package ng.tshia.tiggidytaggidy.shell.song

import java.util.Locale
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.library.SUPPORTED_MIME_TYPES
import org.junit.Assert.assertEquals
import org.junit.Test

class SongFormatTest {
    @Test
    fun syncedLinesKeepTheirTimesAndUntimedOnesHaveNone() {
        val lines = lyricLines(listOf(TimedLine(39_200u, "a"), TimedLine(null, "b")), "ignored")
        assertEquals(listOf(LyricLine(39_200L, "a"), LyricLine(null, "b")), lines)
    }

    @Test
    fun plainLyricsBecomeUntimedLinesWithoutBlankOnes() {
        assertEquals(
            listOf(LyricLine(null, "one"), LyricLine(null, "two")),
            lyricLines(null, "one\n\n  \ntwo"),
        )
    }

    @Test
    fun noLyricsGiveNoLines() {
        assertEquals(emptyList<LyricLine>(), lyricLines(null, null))
    }

    @Test
    fun aLinesTimeHasMinutesSecondsAndTenths() {
        assertEquals("0:39.2", formatLineTime(39_250))
        assertEquals("1:01.6", formatLineTime(61_650))
        assertEquals("0:00.0", formatLineTime(0))
        assertEquals("12:05.9", formatLineTime(725_999))
    }

    @Test
    fun aDurationIsRoundedToTheSecond() {
        assertEquals("5:31", formatDuration(331_000))
        assertEquals("5:32", formatDuration(331_500))
        assertEquals("0:00", formatDuration(0))
    }

    @Test
    fun kilohertzHaveAtMostOneDecimalInTheLocalesWriting() {
        assertEquals("44.1", formatKilohertz(44_100, Locale.ENGLISH))
        assertEquals("48", formatKilohertz(48_000, Locale.ENGLISH))
        assertEquals("44,1", formatKilohertz(44_100, Locale.GERMAN))
    }

    @Test
    fun everySupportedMimeTypeHasAFormatName() {
        val names = SUPPORTED_MIME_TYPES.associateWith { formatName(it) }
        assertEquals(
            mapOf(
                "audio/mpeg" to "MP3",
                "audio/flac" to "FLAC",
                "audio/ogg" to "Ogg",
                "audio/opus" to "Opus",
                "audio/mp4" to "MP4",
                "audio/x-m4a" to "M4A",
                "audio/aac" to "AAC",
            ),
            names,
        )
        assertEquals("FLAC", formatName("Audio/FLAC"))
    }

    @Test
    fun anyOtherMimeTypeIsShownAsItIs() {
        assertEquals("audio/x-wav", formatName("audio/x-wav"))
    }
}
