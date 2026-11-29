package ng.tshia.tiggidytaggidy

/** About one second of silent MPEG-1 Layer III: 39 frames of 417 bytes, header FF FB 90 00. */
fun silentMp3Bytes(): ByteArray {
    val bytes = ByteArray(417 * 39)
    for (i in 0 until 39) byteArrayOf(-1, -5, -112, 0).copyInto(bytes, i * 417)
    return bytes
}
