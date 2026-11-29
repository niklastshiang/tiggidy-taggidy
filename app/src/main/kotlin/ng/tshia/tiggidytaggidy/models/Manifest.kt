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
    }
}
