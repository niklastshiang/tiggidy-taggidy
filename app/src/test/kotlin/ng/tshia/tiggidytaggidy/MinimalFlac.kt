package ng.tshia.tiggidytaggidy

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * A FLAC stream of one second of mono 16-bit 44.1 kHz silence: the `fLaC` marker, a STREAMINFO
 * block (the last metadata block) and one audio frame with a CONSTANT subframe, the same bytes as
 * `core/tests/support/mod.rs` `flac()`. The frame matters: `lofty` 0.25.5 cuts a FLAC without any
 * audio to 12 bytes when its metadata shrinks (found 2026-11-29).
 */
fun minimalFlacBytes(): ByteArray {
    val rate = 44_100L
    val packed = (rate shl 44) or (15L shl 36) or rate
    val streamInfo =
        ByteBuffer.allocate(34)
            .putShort(rate.toShort()) // minimum block size
            .putShort(rate.toShort()) // maximum block size
            .put(ByteArray(6)) // frame sizes: unknown
            .putLong(packed)
            .put(ByteArray(16)) // MD5 of the audio: not recorded
            .array()
    return ByteArrayOutputStream()
        .apply {
            write("fLaC".toByteArray())
            write(byteArrayOf(0x80.toByte(), 0, 0, streamInfo.size.toByte()))
            write(streamInfo)
            write(AUDIO_FRAME)
        }
        .toByteArray()
}

/** One frame of 44 100 silent samples: header with CRC-8, a CONSTANT subframe of 0, CRC-16. */
private val AUDIO_FRAME =
    byteArrayOf(
        0xFF.toByte(),
        0xF8.toByte(),
        0x79,
        0x08,
        0x00,
        0xAC.toByte(),
        0x43,
        0x4B,
        0x00,
        0x00,
        0x00,
        0x65,
        0x2B,
    )
