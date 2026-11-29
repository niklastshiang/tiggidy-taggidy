package ng.tshia.tiggidytaggidy.library

import android.net.Uri

/** One song row from the media index, as the pipeline receives it (SPEC-library). */
data class Song(
    val uri: Uri,
    val relativePath: String,
    val displayName: String,
    val mimeType: String,
    val durationMs: Long,
    val generationAdded: Long,
)
