package ng.tshia.tiggidytaggidy.models

/**
 * One model file: its name in the store and the size and SHA-256 it must have. [baseUrl] is set
 * where the file comes from another place than the rest of its group.
 */
data class ModelFile(
    val name: String,
    val size: Long,
    val sha256: String,
    val baseUrl: String? = null,
)

/**
 * The files to download and where they come from: each file is at `<baseUrl>/<name>`, by its own
 * base URL where it has one.
 */
data class Manifest(val baseUrl: String, val files: List<ModelFile>) {
    /** Sum of all file sizes. */
    val totalSize: Long
        get() = files.sumOf { it.size }

    /** The download URL of [file]. */
    fun url(file: ModelFile) = "${file.baseUrl ?: baseUrl}/${file.name}"

    companion object {
        /**
         * The lyrics' pinned files (SPEC-models): the aligner from Hugging Face
         * `Mes51/potlyrics-align` at one commit, and the vocal separator from the release
         * `lyrics-2` of `niklastshiang/models`, whose files are never changed.
         */
        val PINNED =
            Manifest(
                baseUrl =
                    "https://huggingface.co/Mes51/potlyrics-align/resolve/" +
                        "c30e0817def29f3689809105a268ead3450a17d9",
                files =
                    listOf(
                        ModelFile(
                            "mms.onnx",
                            356_188_094L,
                            "63937a0ba6b7bd1e3145b4b13696491a08855ec8f67b61465a22a8866aaa2421",
                        ),
                        ModelFile(
                            "mms_vocab.json",
                            179L,
                            "237adeefdbf28ffa58e144642b9393cc6db4bb770839a46611b852e19c43d1fa",
                        ),
                        ModelFile(
                            "htd_16k.onnx",
                            26_146_702L,
                            "1a91f51a11743ad07ff2bc1ac1326b1d9a55e624e131f796776b224faf335f49",
                            baseUrl =
                                "https://github.com/niklastshiang/models/releases/download/lyrics-2",
                        ),
                    ),
            )

        /**
         * The files of SPEC-genre-mood: the release `genre-mood-2` of `niklastshiang/models`, whose
         * files are never changed (a new version goes into a new release).
         */
        val GENRE_MOOD =
            Manifest(
                baseUrl = "https://github.com/niklastshiang/models/releases/download/genre-mood-2",
                files =
                    listOf(
                        ModelFile(
                            "discogs-effnet-bsdynamic-1.onnx",
                            18_027_718L,
                            "a280825b334797cf677939db8cd5762c0392aedd0ca6415dbc1cd083f045e43c",
                        ),
                        ModelFile(
                            "mtg_jamendo_moodtheme-discogs-effnet-1.onnx",
                            2_739_322L,
                            "7d6270acaa5f4bba4b115a0d6849aca05ed6bd153dcb6d9da4f6ab9f99ef10ff",
                        ),
                        ModelFile(
                            "discogs-maest-30s-pw-73e-ts-quantized.onnx",
                            92_155_617L,
                            "c8a403cea617539eeb37f4b72ee152816dc17eabfa6491dbf2ca4abdf81e8fac",
                        ),
                    ),
            )
    }
}
