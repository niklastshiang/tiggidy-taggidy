package ng.tshia.tiggidytaggidy

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * An M4A, an Ogg Vorbis and an Opus file built in code, small and valid enough for the core to read
 * and write tags into, as `core/tests/support/mod.rs` (`mp4`, `ogg_vorbis`, `opus`) builds them:
 * one second of mono 44.1 kHz, no tags. The sibling of [minimalFlacBytes] and [silentMp3Bytes] for
 * the formats the Kotlin fixtures did not have.
 */
fun minimalM4aBytes(): ByteArray {
    val ftyp = box("ftyp", cat("M4A ".toByteArray(), be32(0), "M4A mp42isom".toByteArray()))
    val moov = box("moov", cat(movieHeader(), track(sampleTable())))
    return cat(ftyp, moov, box("mdat", ByteArray(16)))
}

/** One second of mono 44.1 kHz Ogg Vorbis with an empty comment header. */
fun minimalOggVorbisBytes(): ByteArray {
    val identification =
        cat(
            byteArrayOf(1) + "vorbis".toByteArray(),
            le32(0),
            byteArrayOf(1),
            le32(44_100),
            ByteArray(12),
            byteArrayOf(0xB8.toByte(), 1),
        )
    val comment = cat(byteArrayOf(3) + "vorbis".toByteArray(), comments(), byteArrayOf(1))
    val setup = byteArrayOf(5) + "vorbis".toByteArray() + byteArrayOf(0, 1)
    return cat(
        oggPage(0x02, 0, 0, identification),
        oggPage(0x00, 0, 1, comment, setup),
        oggPage(0x04, 44_100, 2, ByteArray(8)),
    )
}

/** One second of mono Opus (`OpusHead`, `OpusTags`, one audio page) with no tags. */
fun minimalOpusBytes(): ByteArray {
    val head =
        cat(
            "OpusHead".toByteArray(),
            byteArrayOf(1, 1),
            le16(0),
            le32(44_100),
            le16(0),
            byteArrayOf(0),
        )
    val tags = cat("OpusTags".toByteArray(), comments())
    return cat(
        oggPage(0x02, 0, 0, head),
        oggPage(0x00, 0, 1, tags),
        oggPage(0x04, 48_000, 2, byteArrayOf(0xF8.toByte(), 0xFF.toByte(), 0xFE.toByte())),
    )
}

private fun cat(vararg parts: ByteArray): ByteArray =
    ByteArrayOutputStream().also { out -> parts.forEach { out.write(it) } }.toByteArray()

private fun be32(n: Int): ByteArray = ByteBuffer.allocate(4).putInt(n).array()

private fun le32(n: Int): ByteArray =
    ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array()

private fun le16(n: Int): ByteArray =
    ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(n.toShort()).array()

/** A Vorbis comment block with an empty vendor and no entries. */
private fun comments(): ByteArray = cat(le32(0), le32(0))

private fun oggCrc(data: ByteArray): Int {
    var crc = 0
    for (byte in data) {
        crc = crc xor ((byte.toInt() and 0xFF) shl 24)
        repeat(8) {
            crc = if (crc and Int.MIN_VALUE == 0) crc shl 1 else (crc shl 1) xor 0x04C11DB7
        }
    }
    return crc
}

private fun oggPage(kind: Int, granule: Long, sequence: Int, vararg packets: ByteArray): ByteArray {
    val lacing = ByteArrayOutputStream()
    for (packet in packets) {
        repeat(packet.size / 255) { lacing.write(255) }
        lacing.write(packet.size % 255)
    }
    val page =
        cat(
            "OggS".toByteArray(),
            byteArrayOf(0, kind.toByte()),
            ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(granule).array(),
            le32(1),
            le32(sequence),
            ByteArray(4),
            byteArrayOf(lacing.size().toByte()),
            lacing.toByteArray(),
            *packets,
        )
    oggCrc(page).let { le32(it).copyInto(page, 22) }
    return page
}

private fun box(kind: String, body: ByteArray): ByteArray =
    cat(be32(body.size + 8), kind.toByteArray(), body)

private fun fullBox(kind: String, flags: Int, body: ByteArray): ByteArray =
    box(kind, cat(be32(flags), body))

private fun descriptor(tag: Int, body: ByteArray): ByteArray =
    cat(byteArrayOf(tag.toByte(), body.size.toByte()), body)

private const val RATE = 44_100

private val identity =
    intArrayOf(0x0001_0000, 0, 0, 0, 0x0001_0000, 0, 0, 0, 0x4000_0000)
        .map { be32(it) }
        .reduce { a, b -> a + b }

private fun movieHeader(): ByteArray =
    fullBox(
        "mvhd",
        0,
        cat(
            ByteArray(8),
            be32(RATE),
            be32(RATE),
            be32(0x0001_0000),
            byteArrayOf(1, 0),
            ByteArray(10),
            identity,
            ByteArray(24),
            be32(2),
        ),
    )

private fun trackHeader(): ByteArray =
    fullBox(
        "tkhd",
        3,
        cat(
            ByteArray(8),
            be32(1),
            ByteArray(4),
            be32(RATE),
            ByteArray(12),
            byteArrayOf(1, 0),
            ByteArray(2),
            identity,
            ByteArray(8),
        ),
    )

private fun mediaHeader(): ByteArray =
    fullBox(
        "mdhd",
        0,
        cat(ByteArray(8), be32(RATE), be32(RATE), byteArrayOf(0x55, 0xC4.toByte()), ByteArray(2)),
    )

private fun sampleEntry(): ByteArray {
    val specific = descriptor(0x05, byteArrayOf(0x12, 0x08))
    val decoder = descriptor(0x04, cat(byteArrayOf(0x40, 0x15), ByteArray(11), specific))
    val es =
        descriptor(
            0x03,
            cat(byteArrayOf(0, 1, 0), decoder, descriptor(0x06, byteArrayOf(0x02))),
        )
    return box(
        "mp4a",
        cat(
            ByteArray(6),
            byteArrayOf(0, 1),
            ByteArray(8),
            byteArrayOf(0, 1),
            byteArrayOf(0, 16),
            ByteArray(4),
            be32(RATE shl 16),
            fullBox("esds", 0, es),
        ),
    )
}

private fun sampleTable(): ByteArray {
    val description = fullBox("stsd", 0, cat(be32(1), sampleEntry()))
    fun empty(kind: String) = fullBox(kind, 0, be32(0))
    return box(
        "stbl",
        cat(
            description,
            empty("stts"),
            empty("stsc"),
            fullBox("stsz", 0, ByteArray(8)),
            empty("stco"),
        ),
    )
}

private fun track(table: ByteArray): ByteArray {
    val handler =
        fullBox("hdlr", 0, cat(ByteArray(4), "soun".toByteArray(), ByteArray(12), byteArrayOf(0)))
    val url = fullBox("url ", 1, ByteArray(0))
    val refs = fullBox("dref", 0, cat(be32(1), url))
    val mediaInfo = box("minf", cat(fullBox("smhd", 0, ByteArray(4)), box("dinf", refs), table))
    val media = box("mdia", cat(mediaHeader(), handler, mediaInfo))
    return box("trak", cat(trackHeader(), media))
}
