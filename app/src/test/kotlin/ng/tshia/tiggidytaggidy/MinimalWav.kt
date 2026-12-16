package ng.tshia.tiggidytaggidy

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A tiny, valid PCM WAV file (8 kHz, mono, 16 bit, 0.1 s of silence): a kind of file the core reads
 * but does not write tags into (`TagsError::Unsupported`).
 */
fun minimalWavBytes(): ByteArray {
    val data = ByteArray(1_600)
    val buffer = ByteBuffer.allocate(44 + data.size).order(ByteOrder.LITTLE_ENDIAN)
    buffer.put("RIFF".toByteArray())
    buffer.putInt(36 + data.size)
    buffer.put("WAVE".toByteArray())
    buffer.put("fmt ".toByteArray())
    buffer.putInt(16)
    buffer.putShort(1)
    buffer.putShort(1)
    buffer.putInt(8_000)
    buffer.putInt(16_000)
    buffer.putShort(2)
    buffer.putShort(16)
    buffer.put("data".toByteArray())
    buffer.putInt(data.size)
    buffer.put(data)
    return buffer.array()
}
