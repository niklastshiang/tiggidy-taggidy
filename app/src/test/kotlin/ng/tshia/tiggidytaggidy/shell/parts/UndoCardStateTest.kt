package ng.tshia.tiggidytaggidy.shell.parts

import android.net.Uri
import ng.tshia.tiggidytaggidy.R
import ng.tshia.tiggidytaggidy.library.ChangeItem
import ng.tshia.tiggidytaggidy.library.ChangeRecord
import ng.tshia.tiggidytaggidy.library.ChangeValue
import ng.tshia.tiggidytaggidy.library.ChangedItem
import ng.tshia.tiggidytaggidy.library.EarlierSteps
import ng.tshia.tiggidytaggidy.library.FileVsStep
import ng.tshia.tiggidytaggidy.library.LrcChange
import ng.tshia.tiggidytaggidy.library.LyricsKind
import ng.tshia.tiggidytaggidy.library.SongUndo
import ng.tshia.tiggidytaggidy.library.UndoStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The state of the song view's undo card, without Compose (SPEC-changes-shown 3, 4, 5, 7, 8, 9):
 * what each answer of the read side becomes. Records here are parsed from their JSON, as the read
 * side hands them over.
 */
@RunWith(RobolectricTestRunner::class)
class UndoCardStateTest {
    private fun step(changes: String?, lrc: LrcChange = LrcChange.NONE) =
        UndoStep(
            id = 1,
            uri = Uri.parse("content://media/external/audio/media/1"),
            part = "p",
            prefix = 0,
            sizeBefore = 10,
            sizeAfter = 12,
            shaBefore = "a",
            shaAfter = "b",
            lrc = lrc,
            lrcText = null,
            run = 3,
            createdAt = 1_700_000_000_000,
            changes = changes,
        )

    private fun card(
        record: ChangeRecord?,
        earlier: EarlierSteps? = null,
        file: FileVsStep = FileVsStep.AS_LEFT,
        json: String? = record?.toJson(),
    ) = UndoCardState.of(SongUndo(step(json), ChangeRecord.parse(json), earlier, file))

    private fun items(state: UndoCardState) = (state.body as CardBody.Items).items

    private fun changed(
        item: ChangeItem,
        before: ChangeValue?,
        after: ChangeValue?,
        beforeRead: Boolean = true,
    ) = ChangedItem(item, before, after, beforeRead)

    private val text = { s: String -> ChangeValue.Text(s) }

    @Test
    fun theItemsComeInTheOrderOfTheSuggestionsWhateverOrderTheRecordHas() {
        val record =
            ChangeRecord(
                listOf(
                    changed(ChangeItem.EXPLICIT, null, ChangeValue.Mark(true)),
                    changed(ChangeItem.GENRE, text("Pop"), text("Synth-pop")),
                    changed(ChangeItem.LYRICS, null, ChangeValue.Lyrics(LyricsKind.SYNCED, 23, 23)),
                    changed(ChangeItem.TITLE, text("a"), text("b")),
                    changed(ChangeItem.ARTIST, text("c"), text("d")),
                ),
            )
        val order = items(card(record)).map { it.item }
        assertEquals(
            listOf(
                ChangeItem.TITLE,
                ChangeItem.ARTIST,
                ChangeItem.LYRICS,
                ChangeItem.GENRE,
                ChangeItem.EXPLICIT,
            ),
            order,
        )
    }

    @Test
    fun anEmptySideIsEmptyAndASideThatWasNotReadIsNotRead() {
        val record =
            ChangeRecord(
                listOf(
                    changed(ChangeItem.YEAR, null, ChangeValue.Number(1999)),
                    changed(ChangeItem.ALBUM, null, text("Album"), beforeRead = false),
                ),
            )
        val (album, year) = items(card(record)).sortedBy { it.item != ChangeItem.ALBUM }
        assertEquals(CardSide.NotRead, album.before)
        assertEquals(CardSide.Value(text("Album")), album.after)
        assertEquals(CardSide.Empty, year.before)
        assertEquals(CardSide.Value(ChangeValue.Number(1999)), year.after)
    }

    @Test
    fun eachKindOfValueReachesTheCardAsItIs() {
        val values =
            listOf(
                ChangeValue.Text("x", cut = true),
                ChangeValue.Number(4),
                ChangeValue.Mark(false),
                ChangeValue.Lyrics(LyricsKind.PLAIN, 12, 0),
                ChangeValue.Lyrics(LyricsKind.INSTRUMENTAL, 0, 0),
                ChangeValue.Picture(500, 500, "image/jpeg", "dGh1bWI="),
                ChangeValue.Picture(null, null, "image/webp", null),
                ChangeValue.Lines(23),
            )
        val item = ChangeItem.COVER
        for (v in values) {
            val state = card(ChangeRecord(listOf(changed(item, null, v))))
            assertEquals(CardSide.Value(v), items(state).single().after)
        }
    }

    @Test
    fun theAlbumArtistIsShownNextToTheAlbum() {
        val record =
            ChangeRecord(
                listOf(
                    changed(ChangeItem.YEAR, null, ChangeValue.Number(1999)),
                    changed(ChangeItem.ALBUM_ARTIST, text("a"), text("b")),
                    changed(ChangeItem.ALBUM, null, text("LP")),
                ),
            )
        assertEquals(
            listOf(ChangeItem.ALBUM, ChangeItem.ALBUM_ARTIST, ChangeItem.YEAR),
            items(card(record)).map { it.item },
        )
    }

    @Test
    fun aRecordWithNoItemsSaysTheFileWasRewrittenWithoutAVisibleChange() {
        assertEquals(CardBody.NothingVisible, card(ChangeRecord(emptyList())).body)
    }

    @Test
    fun aSongTheCoreCouldNotReadBeforeHasNoDetails() {
        assertEquals(
            CardBody.NoDetails,
            card(ChangeRecord(emptyList(), beforeRead = false)).body,
        )
    }

    @Test
    fun aLrcItemOfASongTheCoreCouldNotReadBeforeIsStillShown() {
        val lrc = changed(ChangeItem.LRC, null, ChangeValue.Lines(23))
        val state = card(ChangeRecord(listOf(lrc), beforeRead = false))
        assertEquals(listOf(ChangeItem.LRC), items(state).map { it.item })
    }

    @Test
    fun theLrcHasItsOwnNameAfterTheLyrics() {
        val record =
            ChangeRecord(
                listOf(
                    changed(ChangeItem.LRC, null, ChangeValue.Lines(5)),
                    changed(ChangeItem.GENRE, null, text("Pop")),
                    changed(ChangeItem.LYRICS, null, ChangeValue.Lyrics(LyricsKind.SYNCED, 5, 5)),
                ),
            )
        val order = items(card(record))
        assertEquals(
            listOf(ChangeItem.LYRICS, ChangeItem.GENRE, ChangeItem.LRC),
            order.map { it.item },
        )
        assertEquals(R.string.song_undo_item_lrc, order.last().name)
    }

    @Test
    fun everyItemHasTheNameOfTheBarOrOfTheSuggestions() {
        val names =
            mapOf(
                ChangeItem.TITLE to R.string.bar_item_title,
                ChangeItem.ARTIST to R.string.bar_item_artist,
                ChangeItem.ALBUM to R.string.bar_item_album,
                ChangeItem.YEAR to R.string.bar_item_year,
                ChangeItem.TRACK to R.string.bar_item_track_number,
                ChangeItem.COVER to R.string.bar_item_cover,
                ChangeItem.LYRICS to R.string.song_sugg_item_lyrics,
                ChangeItem.GENRE to R.string.song_tag_genre,
                ChangeItem.MOOD to R.string.bar_item_mood,
                ChangeItem.BPM to R.string.bar_item_bpm,
                ChangeItem.EXPLICIT to R.string.song_explicit,
                ChangeItem.LRC to R.string.song_undo_item_lrc,
                ChangeItem.ALBUM_ARTIST to R.string.bar_item_album_artist,
                ChangeItem.DISC to R.string.bar_item_disc_number,
                ChangeItem.LOUDNESS to R.string.bar_item_loudness,
            )
        assertEquals(ChangeItem.entries.toSet(), names.keys)
        for ((item, name) in names) {
            val record = ChangeRecord(listOf(changed(item, null, ChangeValue.Number(1))))
            assertEquals(item.key, name, items(card(record)).single().name)
        }
    }

    @Test
    fun aStepWithoutARecordShowsOnlyTheDateLineAndTheWordsThatDetailsWereNotKept() {
        val state = card(null, json = null)
        assertEquals(CardBody.NoDetails, state.body)
        assertEquals(1_700_000_000_000, state.writtenAt)
    }

    @Test
    fun aRecordThatDoesNotParseOrOfAnUnknownVersionIsNoRecord() {
        assertEquals(CardBody.NoDetails, card(null, json = "{not json").body)
        assertEquals(CardBody.NoDetails, card(null, json = """{"v":2,"items":[]}""").body)
        assertEquals(CardBody.NoDetails, card(null, json = """{"v":1}""").body)
    }

    @Test
    fun aRecordOfTheFutureWithAnItemThisBuildDoesNotKnowKeepsTheOthers() {
        // Built from the real writer's output: a key and an item added by a later build.
        val real = ChangeRecord(listOf(changed(ChangeItem.YEAR, null, ChangeValue.Number(1999))))
        val json =
            real
                .toJson()
                .replace("\"items\":[", "\"extra\":1,\"items\":[{\"k\":\"tempo_feel\",\"b\":null,")
                .replace(
                    "{\"k\":\"tempo_feel\",\"b\":null,{",
                    "{\"k\":\"tempo_feel\",\"b\":null,\"a\":null},{",
                )
        val state = card(null, json = json)
        assertEquals(listOf(ChangeItem.YEAR), items(state).map { it.item })
    }

    @Test
    fun theEarlierStepsAreTheReadSidesWordsOnly() {
        val record = ChangeRecord(listOf(changed(ChangeItem.YEAR, null, ChangeValue.Number(1))))
        assertNull(card(record).earlier)
        assertEquals(EarlierSteps(2, 5), card(record, earlier = EarlierSteps(2, 5)).earlier)
    }

    @Test
    fun onlyAFileThatMayHaveBeenChangedGetsTheExtraLine() {
        val record = ChangeRecord(listOf(changed(ChangeItem.YEAR, null, ChangeValue.Number(1))))
        assertFalse(card(record, file = FileVsStep.AS_LEFT).maybeChanged)
        assertFalse(card(record, file = FileVsStep.UNKNOWN).maybeChanged)
        assertTrue(card(record, file = FileVsStep.MAYBE_CHANGED).maybeChanged)
    }

    @Test
    fun theExtraLineAlsoComesWithAStepWithoutARecord() {
        assertTrue(card(null, json = null, file = FileVsStep.MAYBE_CHANGED).maybeChanged)
    }
}
