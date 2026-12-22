package ng.tshia.tiggidytaggidy.shell.song

import android.graphics.Bitmap
import android.net.Uri
import java.io.ByteArrayOutputStream
import ng.tshia.tiggidytaggidy.library.ChangeItem
import ng.tshia.tiggidytaggidy.library.ChangeRecord
import ng.tshia.tiggidytaggidy.library.ChangeValue
import ng.tshia.tiggidytaggidy.library.ChangedItem
import ng.tshia.tiggidytaggidy.library.EarlierSteps
import ng.tshia.tiggidytaggidy.library.FileVsStep
import ng.tshia.tiggidytaggidy.library.LrcChange
import ng.tshia.tiggidytaggidy.library.LyricsKind
import ng.tshia.tiggidytaggidy.library.SongUndo
import ng.tshia.tiggidytaggidy.library.Thumbnails
import ng.tshia.tiggidytaggidy.library.UndoStep
import ng.tshia.tiggidytaggidy.shell.parts.UndoCardState

/** 3 December 2026, noon UTC: the same date in every time zone. */
internal const val STEP_AT = 1_796_299_200_000

/** 1 December 2026, noon UTC. */
internal const val OLDEST_AT = 1_796_126_400_000

/**
 * The card's state as the read side hands it over: the record goes through its JSON as it does in
 * the queue database, so that what the card reads is what a step keeps.
 */
internal fun undoCardOf(
    vararg items: ChangedItem,
    earlier: EarlierSteps? = null,
    file: FileVsStep = FileVsStep.AS_LEFT,
    json: String? = ChangeRecord(items.toList()).toJson(),
    writtenAt: Long = STEP_AT,
): UndoCardState =
    UndoCardState.of(
        SongUndo(
            UndoStep(
                id = 1,
                uri = Uri.parse("content://media/external/audio/media/1"),
                part = "p",
                prefix = 0,
                sizeBefore = 10,
                sizeAfter = 12,
                shaBefore = "a",
                shaAfter = "b",
                lrc = LrcChange.NONE,
                lrcText = null,
                run = 3,
                createdAt = writtenAt,
                changes = json,
            ),
            ChangeRecord.parse(json),
            earlier,
            file,
        ),
    )

internal fun textItem(item: ChangeItem, before: String?, after: String?) =
    ChangedItem(
        item,
        before?.let { ChangeValue.Text(it) },
        after?.let { ChangeValue.Text(it) },
    )

internal fun syncedLyrics(lines: Int) = ChangeValue.Lyrics(LyricsKind.SYNCED, lines, lines)

/** A real small JPEG, made by the platform's own thumbnail code from a picture of [side] px. */
internal fun realThumb(side: Int, color: Int): String {
    // The record's sizes are what the cover had; the thumbnail only needs a real picture to start
    // from, and the legacy shadow of Bitmap runs out of memory at 1200 px (the task tier's heap).
    val bitmap = Bitmap.createBitmap(minOf(side, 200), minOf(side, 200), Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(color)
    val picture =
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    val thumb = Thumbnails.PLATFORM.of(picture.toByteArray())!!
    return android.util.Base64.encodeToString(thumb, android.util.Base64.NO_WRAP)
}

internal fun coverItem(
    before: ChangeValue.Picture?,
    after: ChangeValue.Picture?,
    beforeRead: Boolean = true,
) = ChangedItem(ChangeItem.COVER, before, after, beforeRead)
