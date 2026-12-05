package ng.tshia.tiggidytaggidy

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * A mono 16-bit FLAC of a sine, [seconds] long at [rate]: frames of 4096 samples (the last
 * shorter), each a VERBATIM subframe with both checksums, as `core/tests/support/mod.rs`
 * `flac_sine` builds them. Unlike [minimalFlacBytes] its audio is most of the file, so a file cut
 * short still has its STREAMINFO and opens with the length of the whole one.
 */
fun sineFlacBytes(seconds: Int = 3, rate: Int = 44_100): ByteArray {
    val total = seconds * rate
    val samples =
        ShortArray(total) { (20_000 * sin(2 * PI * 440 * it / rate)).roundToInt().toShort() }
    val out = ByteArrayOutputStream()
    out.write("fLaC".toByteArray())
    out.write(byteArrayOf(0x80.toByte(), 0, 0, 34))
    val packed = (rate.toLong() shl 44) or (15L shl 36) or total.toLong()
    out.write(
        ByteBuffer.allocate(34)
            .putShort(BLOCK.toShort())
            .putShort(BLOCK.toShort())
            .put(ByteArray(6))
            .putLong(packed)
            .put(ByteArray(16))
            .array(),
    )
    var index = 0
    var start = 0
    while (start < total) {
        val length = minOf(BLOCK, total - start)
        out.write(frame(index, samples.copyOfRange(start, start + length)))
        index++
        start += length
    }
    return out.toByteArray()
}

private const val BLOCK = 4096

/** One frame: header (block size from the code or 16 bits, rate from STREAMINFO), CRC-8, data. */
private fun frame(index: Int, block: ShortArray): ByteArray {
    require(index < 2048) { "frame numbers of one or two bytes only" }
    val sizeCode = if (block.size == BLOCK) 0xC0 else 0x70
    val header = ByteArrayOutputStream()
    header.write(byteArrayOf(0xFF.toByte(), 0xF8.toByte(), sizeCode.toByte(), 0x08))
    if (index < 0x80) {
        header.write(index)
    } else {
        header.write(0xC0 or (index shr 6))
        header.write(0x80 or (index and 0x3F))
    }
    if (sizeCode == 0x70) {
        header.write((block.size - 1) shr 8)
        header.write((block.size - 1) and 0xFF)
    }
    header.write(crc8(header.toByteArray()))
    header.write(0x02) // subframe: VERBATIM, no wasted bits
    for (sample in block) {
        header.write(sample.toInt() shr 8)
        header.write(sample.toInt() and 0xFF)
    }
    val crc = crc16(header.toByteArray())
    header.write(crc shr 8)
    header.write(crc and 0xFF)
    return header.toByteArray()
}

private fun crc8(data: ByteArray): Int {
    var crc = 0
    for (byte in data) {
        crc = crc xor (byte.toInt() and 0xFF)
        repeat(8) {
            crc = if (crc and 0x80 != 0) ((crc shl 1) xor 0x07) and 0xFF else (crc shl 1) and 0xFF
        }
    }
    return crc
}

private fun crc16(data: ByteArray): Int {
    var crc = 0
    for (byte in data) {
        crc = crc xor ((byte.toInt() and 0xFF) shl 8)
        repeat(8) {
            crc =
                if (crc and 0x8000 != 0) ((crc shl 1) xor 0x8005) and 0xFFFF
                else (crc shl 1) and 0xFFFF
        }
    }
    return crc
}
