package ng.tshia.tiggidytaggidy

import android.os.ParcelFileDescriptor
import java.io.File
import java.nio.file.Files
import ng.tshia.tiggidytaggidy.core.AudioException
import ng.tshia.tiggidytaggidy.core.probeAudio
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** `probeAudio` of the Rust core, called through UniFFI on a real descriptor of a real file. */
@RunWith(RobolectricTestRunner::class)
class AudioCoreTest {
    private val files = mutableListOf<File>()

    @After
    fun deleteFiles() {
        files.forEach { it.delete() }
    }

    private fun file(bytes: ByteArray): File {
        val file = Files.createTempFile("tiggidy-audio", ".bin").toFile()
        files += file
        file.writeBytes(bytes)
        return file
    }

    @Test
    fun probeAudioDecodesAFlacThroughItsDescriptor() {
        val probe =
            ParcelFileDescriptor.open(file(minimalFlacBytes()), ParcelFileDescriptor.MODE_READ_ONLY)
                .use { probeAudio(it.fd) }
        assertEquals(44_100u, probe.sourceRate)
        assertEquals(1.toUShort(), probe.sourceChannels)
        assertEquals(1000uL, probe.durationMs)
        assertEquals(16_000uL, probe.speechSamples)
        assertEquals(88_200uL, probe.separationSamples)
        assertEquals(0u, probe.skippedPackets)
        assertTrue(probe.speechMs < 60_000uL)
    }

    @Test
    fun probeAudioOnJunkIsUnreadable() {
        assertThrows(AudioException.Unreadable::class.java) {
            ParcelFileDescriptor.open(
                    file("not a song at all, just text".toByteArray()),
                    ParcelFileDescriptor.MODE_READ_ONLY,
                )
                .use { probeAudio(it.fd) }
        }
    }

    @Test
    fun probeAudioOnABadDescriptorIsAnIoError() {
        assertThrows(AudioException.Io::class.java) { probeAudio(-1) }
    }
}
