package ng.tshia.tiggidytaggidy.shell.assign

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import ng.tshia.tiggidytaggidy.core.AssignMatch
import ng.tshia.tiggidytaggidy.core.Identity
import ng.tshia.tiggidytaggidy.core.Release
import ng.tshia.tiggidytaggidy.core.Via
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong

/** The song of the drawing: a file name for a title, and nothing else but a track number. */
internal fun unnamed(): IndexedSong =
    TestRows.bare(1)
        .copy(
            displayName = "track07_final.mp3",
            title = "track07_final",
            trackNumber = 7u,
            durationMs = 222_000uL,
        )

/** A picture of any kind; one made through Compose is null in Robolectric's legacy graphics. */
internal fun picture(): ImageBitmap =
    Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).asImageBitmap()

/** A match of [title] on the release [album] of the group [group]; no album: no release. */
internal fun match(
    title: String = "Papierboote",
    artist: String = "Lina Falter",
    album: String? = "Randnotizen",
    group: String = "g1",
    lengthMs: ULong? = 222_300uL,
    year: UShort? = 2019u,
): AssignMatch =
    AssignMatch(
        Identity(
            "rec-$title",
            title,
            artist,
            album?.let { Release("rel-$group", group, it, year, 3u) },
            Via.TEXT,
            emptyList(),
        ),
        lengthMs,
    )
