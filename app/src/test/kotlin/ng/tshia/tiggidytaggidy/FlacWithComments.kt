package ng.tshia.tiggidytaggidy

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** [minimalFlacBytes] with a Vorbis comment block that holds [comments] ("KEY" to "value"). */
fun flacWithComments(vararg comments: Pair<String, String>): ByteArray {
    val flac = minimalFlacBytes()
    val audio = 4 + 4 + 34
    val block = ByteArrayOutputStream()
    fun text(value: String) {
        val bytes = value.toByteArray()
        block.write(number(bytes.size))
        block.write(bytes)
    }
    text("test")
    block.write(number(comments.size))
    comments.forEach { (key, value) -> text("$key=$value") }
    val size = block.size()
    val header = byteArrayOf(0x84.toByte(), (size shr 16).toByte(), (size shr 8).toByte())
    // The STREAMINFO block is no longer the last one.
    flac[4] = 0
    return flac.copyOf(audio) +
        header +
        size.toByte() +
        block.toByteArray() +
        flac.copyOfRange(audio, flac.size)
}

private fun number(value: Int): ByteArray =
    ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()
