package ng.tshia.tiggidytaggidy.library

/** The audio MIME types the app handles (SPEC-library, scope rules). */
val SUPPORTED_MIME_TYPES: Set<String> =
    setOf(
        "audio/mpeg",
        "audio/flac",
        "audio/ogg",
        "audio/opus",
        "audio/mp4",
        "audio/x-m4a",
        "audio/aac",
    )

/** Whether a media-index row belongs to the songs the app may touch (SPEC-library, scope rules). */
fun inScope(relativePath: String, mimeType: String, isPending: Boolean): Boolean =
    !isPending &&
        (relativePath.startsWith("Music/") || relativePath.startsWith("Download/")) &&
        mimeType.lowercase() in SUPPORTED_MIME_TYPES
