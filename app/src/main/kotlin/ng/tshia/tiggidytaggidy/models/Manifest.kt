package ng.tshia.tiggidytaggidy.models

/** One model file: its name in the store and the size and SHA-256 it must have. */
data class ModelFile(val name: String, val size: Long, val sha256: String)

/** The files to download and where they come from; each file is at `<baseUrl>/<name>`. */
data class Manifest(val baseUrl: String, val files: List<ModelFile>) {
    /** Sum of all file sizes. */
    val totalSize: Long
        get() = files.sumOf { it.size }

    /** The download URL of [file]. */
    fun url(file: ModelFile) = "$baseUrl/${file.name}"

    companion object {
        /** The pinned files of SPEC-models: Hugging Face `Mes51/potlyrics-align` at one commit. */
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
                            "htdemucs.onnx",
                            85_126_406L,
                            "bcb958a7d78ee82a393cc7de7c97e2a48788c0366905a8094ec335101130216e",
                        ),
                    ),
            )

        /**
         * The files of SPEC-genre-mood: the release `genre-mood-1` of `niklastshiang/models`, whose
         * files are never changed (a new version goes into a new release).
         */
        val GENRE_MOOD =
            Manifest(
                baseUrl = "https://github.com/niklastshiang/models/releases/download/genre-mood-1",
                files =
                    listOf(
                        ModelFile(
                            "discogs-effnet-bsdynamic-1.onnx",
                            18_027_718L,
                            "a280825b334797cf677939db8cd5762c0392aedd0ca6415dbc1cd083f045e43c",
                        ),
                        ModelFile(
                            "mood_aggressive-discogs-effnet-1.onnx",
                            514_107L,
                            "de36550b5d1660791ad732ed6de6ebfdc3e65dcf50b928b2578ddf103dbfb400",
                        ),
                        ModelFile(
                            "mood_happy-discogs-effnet-1.onnx",
                            514_097L,
                            "0ca322819ef137b4b87e9866bffe7370a630e6f1165184ec106326cef6f81e06",
                        ),
                        ModelFile(
                            "mood_party-discogs-effnet-1.onnx",
                            514_097L,
                            "c50ac2106ec2f209dd04ad48756582df0e3f3512235310d1a4a3fcc453745f04",
                        ),
                        ModelFile(
                            "mood_relaxed-discogs-effnet-1.onnx",
                            514_101L,
                            "8ba6515a1e5943a72b3b475e3a25fc7a2ff04142c3eaa6aa0716fca371efdfff",
                        ),
                        ModelFile(
                            "mood_sad-discogs-effnet-1.onnx",
                            514_093L,
                            "1a50d11c23181bdfdeabc7d6032a2dad829dfc19c3776d2ee57ef1724cb08805",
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
