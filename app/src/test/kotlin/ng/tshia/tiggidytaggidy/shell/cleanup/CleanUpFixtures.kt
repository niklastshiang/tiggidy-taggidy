package ng.tshia.tiggidytaggidy.shell.cleanup

import ng.tshia.tiggidytaggidy.core.LineChange
import ng.tshia.tiggidytaggidy.library.ReplacedLyrics
import ng.tshia.tiggidytaggidy.shell.TestRows

/** "Song [id]" with one line that goes and one that changes. */
internal fun songToCleanUp(id: Int, artist: String? = "Artist $id") =
    SongToClean(
        TestRows.uri(id),
        TestRows.stamp,
        "Song $id",
        "Song $id",
        artist,
        listOf(LineChange("Written by Jane Doe", null), LineChange("again12Embed", "again")),
        ReplacedLyrics.Plain("again"),
    )
