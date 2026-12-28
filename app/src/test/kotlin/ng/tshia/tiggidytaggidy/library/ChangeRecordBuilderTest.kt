package ng.tshia.tiggidytaggidy.library

import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.LyricsState
import ng.tshia.tiggidytaggidy.core.SongDetails
import ng.tshia.tiggidytaggidy.core.TimedLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The change record from the two reads of a song (SPEC-changes-shown 1, 2, 4, 13). */
@RunWith(RobolectricTestRunner::class)
class ChangeRecordBuilderTest {
    private val none = CoverSides({ null }, { null })
    private val noThumb = Thumbnails { null }

    private fun build(
        before: SongDetails?,
        after: SongDetails,
        covers: CoverSides = none,
        thumbnails: Thumbnails = noThumb,
    ) = ChangeRecords.build(before, after, covers, thumbnails)

    private fun SongDetails.titled(title: String?) = copy(tags = tags.copy(title = title))

    private fun SongDetails.lyrics(state: LyricsState) = copy(tags = tags.copy(lyrics = state))

    private fun items(record: ChangeRecord) = record.items.map { it.item }

    @Test
    fun twoReadsThatAreTheSameGiveAnEmptyListNotAnEmptyBefore() {
        val record = build(fixedDetails, fixedDetails)
        assertEquals(emptyList<ChangedItem>(), record.items)
        assertTrue(record.beforeRead)
    }

    @Test
    fun aSongThatCouldNotBeReadBeforeGivesAnEmptyRecordThatSaysSo() {
        val record = build(null, fixedDetails.titled("New"))
        assertEquals(emptyList<ChangedItem>(), record.items)
        assertEquals(false, record.beforeRead)
    }

    @Test
    fun everyTextItemIsRecordedWithBothSidesAndAnEmptySideIsNull() {
        val before = fixedDetails.titled(null)
        val after =
            fixedDetails.copy(
                tags = fixedDetails.tags.copy(title = "T", artist = "A", album = "L"),
                genre = "Rock; Pop",
                mood = "calm",
                albumArtist = "AA",
                discNumber = 2u,
                trackGain = -650,
            )
        val record = build(before, after)
        assertEquals(
            listOf(
                ChangeItem.TITLE,
                ChangeItem.ARTIST,
                ChangeItem.ALBUM,
                ChangeItem.ALBUM_ARTIST,
                ChangeItem.DISC,
                ChangeItem.GENRE,
                ChangeItem.MOOD,
                ChangeItem.LOUDNESS,
            ),
            items(record),
        )
        val title = record.items.first()
        assertNull(title.before)
        assertEquals(ChangeValue.Text("T"), title.after)
        // Genre as the core reads it, joined with "; ", not split.
        assertEquals(ChangeValue.Text("Rock; Pop"), record.items[5].after)
        assertEquals(ChangeValue.Text("AA"), record.items[3].after)
        assertEquals(ChangeValue.Number(2), record.items[4].after)
        assertEquals(ChangeValue.Number(-650), record.items[7].after)
    }

    @Test
    fun aTextIsCutAt200CharactersWithAFlag() {
        val long = "x".repeat(250)
        val record = build(fixedDetails, fixedDetails.titled(long))
        assertEquals(ChangeValue.Text("x".repeat(200), cut = true), record.items.single().after)
        val exact = build(fixedDetails, fixedDetails.titled("y".repeat(200)))
        assertEquals(ChangeValue.Text("y".repeat(200)), exact.items.single().after)
    }

    @Test
    fun numbersAndTheExplicitMarkAreRecordedOnlyWhenTheyDiffer() {
        val after = fixedDetails.copy(year = 2005u, trackNumber = 3u, bpm = 120u, explicit = true)
        val record = build(fixedDetails.copy(year = 2005u, bpm = 100u), after)
        assertEquals(listOf(ChangeItem.TRACK, ChangeItem.BPM, ChangeItem.EXPLICIT), items(record))
        assertNull(record.items[0].before)
        assertEquals(ChangeValue.Number(3), record.items[0].after)
        assertEquals(ChangeValue.Number(100), record.items[1].before)
        assertEquals(ChangeValue.Mark(false), record.items[2].before)
        assertEquals(ChangeValue.Mark(true), record.items[2].after)
        assertEquals(
            ChangeValue.Number(2005),
            build(fixedDetails, after).items.first { it.item == ChangeItem.YEAR }.after,
        )
    }

    @Test
    fun lyricsAreRecordedByKindAndCountsNeverByText() {
        val synced =
            LyricsState(
                listOf(TimedLine(1_000u, "secret one"), TimedLine(2_000u, "two")),
                null,
                false,
            )
        val plain = LyricsState(null, "line one\nline two\n\nline three", false)
        val instrumental = LyricsState(null, null, true)
        val none = LyricsState(null, null, false)
        fun of(a: LyricsState, b: LyricsState) =
            build(fixedDetails.lyrics(a), fixedDetails.lyrics(b)).items.single()
        assertEquals(
            ChangedItem(
                ChangeItem.LYRICS,
                null,
                ChangeValue.Lyrics(LyricsKind.SYNCED, 2, 2),
            ),
            of(none, synced),
        )
        assertEquals(ChangeValue.Lyrics(LyricsKind.PLAIN, 3, 0), of(none, plain).after)
        assertEquals(
            ChangeValue.Lyrics(LyricsKind.INSTRUMENTAL, 0, 0),
            of(none, instrumental).after,
        )
        // A line without a start is a line, not a timed one.
        assertEquals(
            ChangeValue.Lyrics(LyricsKind.SYNCED, 2, 1),
            of(none, LyricsState(listOf(TimedLine(1u, "a"), TimedLine(null, "b")), null, false))
                .after,
        )
        assertEquals(ChangeValue.Lyrics(LyricsKind.PLAIN, 3, 0), of(synced, plain).after)
        assertNull(of(synced, none).after)
        // Nothing in the record holds a word of the lyrics.
        assertTrue(!build(fixedDetails, fixedDetails.lyrics(synced)).toJson().contains("secret"))
        // Zero lines is no lyrics.
        assertEquals(
            emptyList<ChangedItem>(),
            build(fixedDetails, fixedDetails.lyrics(LyricsState(emptyList(), "  ", false))).items,
        )
    }

    private val jpeg = byteArrayOf(1, 2, 3)
    private val info = CoverInfo(500u, 500u, "image/jpeg")

    @Test
    fun aCoverThatChangedHasBothSidesWithSizesAndAThumbnail() {
        val record =
            build(
                fixedDetails,
                fixedDetails.copy(cover = info),
                CoverSides({ null }, { jpeg }),
                Thumbnails { byteArrayOf(9, 9) },
            )
        val cover = record.items.single()
        assertEquals(ChangeItem.COVER, cover.item)
        assertNull(cover.before)
        val after = cover.after as ChangeValue.Picture
        assertEquals(500, after.width)
        assertEquals("image/jpeg", after.mime)
        assertEquals("CQk=", after.thumb)
    }

    @Test
    fun theSameCoverIsNoItemAndTheReadersAreNotAsked() {
        var asked = 0
        val covers =
            CoverSides(
                {
                    asked++
                    jpeg
                },
                {
                    asked++
                    jpeg
                },
            )
        val same = fixedDetails.copy(cover = info)
        assertEquals(emptyList<ChangedItem>(), build(same, same, covers).items)
        assertEquals(0, asked)
    }

    @Test
    fun aPictureGivenByTheWriteThatIsTheOneThereIsNoChangeAndAnotherIs() {
        val same = fixedDetails.copy(cover = info)
        assertEquals(
            emptyList<ChangedItem>(),
            build(same, same, CoverSides({ jpeg }, { jpeg }, given = jpeg.copyOf())).items,
        )
        val other =
            build(same, same, CoverSides({ jpeg }, { byteArrayOf(7) }, given = byteArrayOf(7)))
        assertEquals(ChangeItem.COVER, other.items.single().item)
    }

    @Test
    fun aCoverThatCannotBeReadBeforeIsListedWithOnlyItsAfterSideWhenTheFactsDiffer() {
        val boom = CoverSides({ error("no") }, { jpeg })
        val record = build(fixedDetails, fixedDetails.copy(cover = info), boom)
        val cover = record.items.single()
        assertEquals(false, cover.beforeRead)
        assertNull(cover.before)
        assertTrue(cover.after is ChangeValue.Picture)
        // The facts say nothing changed and the old side is unknown: nothing is claimed.
        val same = fixedDetails.copy(cover = info)
        assertEquals(
            emptyList<ChangedItem>(),
            build(same, same, CoverSides({ error("no") }, { jpeg }, given = jpeg)).items,
        )
    }

    @Test
    fun aDecoderThatReturnsNullOrThrowsLeavesTheItemWithoutAThumbnail() {
        val after = fixedDetails.copy(cover = info)
        for (thumbs in listOf(Thumbnails { null }, Thumbnails { error("decoder") })) {
            val record = build(fixedDetails, after, CoverSides({ null }, { jpeg }), thumbs)
            val picture = record.items.single().after as ChangeValue.Picture
            assertNull(picture.thumb)
            assertEquals(500, picture.width)
        }
        // A picture lofty cannot measure: no sizes, the type as declared.
        val unmeasured = fixedDetails.copy(cover = CoverInfo(null, null, "image/webp"))
        val picture =
            build(fixedDetails, unmeasured, CoverSides({ null }, { jpeg }), noThumb)
                .items
                .single()
                .after as ChangeValue.Picture
        assertNull(picture.width)
        assertEquals("image/webp", picture.mime)
    }

    @Test
    fun theLrcItemCountsLinesBeforeAndAfter() {
        assertEquals(
            ChangedItem(ChangeItem.LRC, null, ChangeValue.Lines(2)),
            ChangeRecords.lrcItem(null, "[00:01.00]a\n\n[00:02.00]b\n"),
        )
        assertEquals(
            ChangedItem(ChangeItem.LRC, ChangeValue.Lines(1), ChangeValue.Lines(2)),
            ChangeRecords.lrcItem("[00:09.00]old", "[00:01.00]a\n[00:02.00]b"),
        )
    }

    @Test
    fun theRecordSurvivesItsJsonAndTheJsonIgnoresWhatItDoesNotKnow() {
        val record =
            build(
                    fixedDetails,
                    fixedDetails.copy(
                        year = 2000u,
                        cover = info,
                        tags = fixedDetails.tags.copy(title = "Ä"),
                    ),
                    CoverSides({ null }, { jpeg }),
                    Thumbnails { byteArrayOf(5) },
                )
                .with(ChangeRecords.lrcItem(null, "[00:01.00]a"))
        assertEquals(record, ChangeRecord.parse(record.toJson()))
        val future =
            """{"v":1,"before_read":true,"extra":1,"items":[
               {"k":"year","b":null,"a":{"t":"num","n":5,"source":"x"},"more":2},
               {"k":"hologram","b":null,"a":null}]}"""
        assertEquals(
            ChangeRecord(listOf(ChangedItem(ChangeItem.YEAR, null, ChangeValue.Number(5)))),
            ChangeRecord.parse(future),
        )
    }

    @Test
    fun aRecordThatCannotBeReadIsNoRecord() {
        assertNull(ChangeRecord.parse(null))
        assertNull(ChangeRecord.parse(""))
        assertNull(ChangeRecord.parse("{"))
        assertNull(ChangeRecord.parse("""{"v":2,"items":[]}"""))
        assertNull(ChangeRecord.parse("""{"items":[]}"""))
        assertNull(ChangeRecord.parse("""{"v":1}"""))
        assertNull(ChangeRecord.parse("""{"v":1,"items":[{"k":"year","a":{"t":"nope"}}]}"""))
    }
}
