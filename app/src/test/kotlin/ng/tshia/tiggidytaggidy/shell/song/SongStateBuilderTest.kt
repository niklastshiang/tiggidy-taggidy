package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Light
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.core.Reason
import ng.tshia.tiggidytaggidy.core.TimedLine
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.genremood.Field
import ng.tshia.tiggidytaggidy.genremood.GenreMoodRecalled
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.DeclinedNo
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans
import ng.tshia.tiggidytaggidy.quality.Examined
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.onlyMeasuringIsLeft
import ng.tshia.tiggidytaggidy.shell.settings.CoverQuality
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoRecalled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SongStateBuilderTest {
    private val memories = mutableMapOf<Uri, Memory>()
    private val builder = SongStateBuilder { uri, _: FileStamp -> memories[uri] ?: Memory.New }

    private fun queueEntry(row: IndexedSong) =
        Song(row.uri, "Music/Rock/", row.displayName, "audio/flac", 215_000L, 1L)

    private fun state(
        row: IndexedSong,
        queued: Boolean = false,
        settings: SettingsSnapshot = SettingsSnapshot(),
    ) = builder.build(row, queueEntry(row), queued, settings)

    @Test
    fun theTagsAndTheLyricsLinesComeFromTheRow() {
        val row = TestRows.complete(1).copy(plainText = "one\ntwo")
        val state = state(row)
        assertEquals("Title 1", state.heading)
        assertEquals(row.uri, state.uri)
        assertTrue(state.hasCover)
        assertEquals(CoverSize(1200, 1200), state.coverSize)
        assertEquals("thumb1.webp", state.thumbnail)
        assertEquals(
            SongTagsView(
                "Title 1",
                "Artist 1",
                "Album",
                "Album Artist",
                1999,
                7,
                "Shoegaze",
                "Calm",
                120,
                discNumber = 1,
                trackGain = -650,
            ),
            state.tags,
        )
        assertEquals(LyricsStatus.SYNCED, state.lyrics.kind)
        assertEquals(listOf(TimedLine(1000u, "one"), TimedLine(4000u, "two")), state.lyrics.synced)
        assertEquals("one\ntwo", state.lyrics.plain)
        assertNull(state.lyrics.line)
        assertFalse(state.rememberedMisses)
    }

    @Test
    fun theExplicitMarkComesFromTheRow() {
        assertFalse(state(TestRows.complete(1)).explicit)
        assertTrue(state(TestRows.complete(1).copy(explicit = true)).explicit)
    }

    @Test
    fun aSongWithoutTagsHasTheFileNameAsHeadingAndEmptyFields() {
        val state = state(TestRows.bare(2))
        assertEquals("file2.flac", state.heading)
        assertFalse(state.hasCover)
        assertNull(state.coverSize)
        assertEquals(SongTagsView(null, null, null, null, null, null, null, null, null), state.tags)
        assertEquals(LyricsStatus.NONE, state.lyrics.kind)
        assertNull(state.lyrics.synced)
    }

    @Test
    fun theBarMarksFollowTheSettings() {
        val row = TestRows.bare(1)
        val all = state(row)
        assertEquals(SettingsSnapshot().barItems, all.marks.map { it.item })
        assertEquals(SettingsSnapshot().barItems, all.gaps)
        assertFalse(all.meetsBar)
        assertEquals(
            MarkState.MISSING_FILLABLE,
            all.marks.single { it.item == BarItem.SYNCED_LYRICS }.state,
        )
        val dropped = state(row, settings = SettingsSnapshot(barItems = listOf(BarItem.TITLE)))
        assertEquals(listOf(BarItem.TITLE), dropped.gaps)
        assertTrue(state(TestRows.complete(3)).meetsBar)
    }

    @Test
    fun aDeclinedItemIsDeclinedInTheSongViewAndNoGapAndTheSongStillMeetsTheBar() {
        // SPEC-standings 1, 2, 7: the song view tells a no as the list does.
        val row = TestRows.complete(1).copy(bpm = null)
        val no =
            DeclinedNo(
                row.uri,
                SuggestionItem.BPM,
                SuggestionPlans.said(row, SuggestionItem.BPM) ?: "",
            )
        val view = songState(row, declined = listOf(no))
        assertEquals(MarkState.DECLINED, view.marks.single { it.item == BarItem.BPM }.state)
        assertEquals(emptyList<BarItem>(), view.gaps)
        assertTrue(view.meetsBar)
        // Without the no, or with a no of another song, or of what the file no longer says, the
        // item is a gap as before.
        val other = DeclinedNo(TestRows.uri(2), SuggestionItem.BPM, no.fileSaid)
        val stale = no.copy(fileSaid = "128")
        for (noes in listOf(emptyList(), listOf(other), listOf(stale))) {
            val plain = songState(row, declined = noes)
            assertEquals(
                MarkState.MISSING_FILLABLE,
                plain.marks.single { it.item == BarItem.BPM }.state,
            )
            assertEquals(listOf(BarItem.BPM), plain.gaps)
            assertFalse(plain.meetsBar)
        }
    }

    private fun noOf(row: IndexedSong, item: SuggestionItem) =
        DeclinedNo(row.uri, item, SuggestionPlans.said(row, item) ?: "")

    @Test
    fun theDeclinedListHasOneEntryPerDeclinedItemInTheBarsOrderAndTitleAndArtistOnce() {
        // SPEC-standings 8: one line for every item whose no holds, the name once.
        val row = TestRows.bare(2)
        val items =
            listOf(
                SuggestionItem.GENRE,
                SuggestionItem.NAME,
                SuggestionItem.YEAR,
                SuggestionItem.LYRICS,
            )
        val view = songState(row, declined = items.map { noOf(row, it) })
        assertEquals(
            listOf(
                SuggestionItem.NAME,
                SuggestionItem.YEAR,
                SuggestionItem.GENRE,
                SuggestionItem.LYRICS,
            ),
            view.declined.map { it.item },
        )
        assertEquals(
            DeclinedItem(SuggestionItem.NAME, SuggestionPlans.said(row, SuggestionItem.NAME) ?: ""),
            view.declined.first(),
        )
        assertEquals(emptyList<DeclinedItem>(), songState(row).declined)
        // A no that does not hold (the file says something else now) or of another song: no line.
        val stale = noOf(row, SuggestionItem.YEAR).copy(fileSaid = "1066")
        val other = noOf(row, SuggestionItem.ALBUM).copy(uri = TestRows.uri(9))
        assertEquals(
            emptyList<DeclinedItem>(),
            songState(row, declined = listOf(stale, other)).declined,
        )
    }

    @Test
    fun noDeclinedLineWhileTheItemIsOffTheBar() {
        // SPEC-standings 12a: a mark exists only for an item the bar has on; no mark, no line.
        val row = TestRows.bare(2)
        for (bar in BarItem.entries) {
            val item = ng.tshia.tiggidytaggidy.shell.suggestionItemOf(bar) ?: continue
            val no = noOf(row, item)
            val on =
                songState(
                    row,
                    declined = listOf(no),
                    settings = SettingsSnapshot(barItems = BarItem.entries),
                )
            assertEquals("$bar on", listOf(item), on.declined.map { it.item })
            val off =
                songState(
                    row,
                    declined = listOf(no),
                    settings = SettingsSnapshot(barItems = BarItem.entries - bar),
                )
            // Title and artist are one item: the line stays while the other of the two is on.
            val expected =
                if (bar == BarItem.TITLE || bar == BarItem.ARTIST) listOf(item) else emptyList()
            assertEquals("$bar off", expected, off.declined.map { it.item })
        }
        val both =
            songState(
                row,
                declined = listOf(noOf(row, SuggestionItem.NAME)),
                settings =
                    SettingsSnapshot(barItems = BarItem.entries - BarItem.TITLE - BarItem.ARTIST),
            )
        assertEquals(emptyList<DeclinedItem>(), both.declined)
    }

    @Test
    fun noDeclinedLineForTheCoverWhileItsSwitchForThisSongIsOff() {
        // SPEC-standings 12a, the four pairs of the two switches, a song with and without a cover.
        for (withCover in listOf(false, true)) {
            for (fill in listOf(false, true)) {
                for (improve in listOf(false, true)) {
                    val row =
                        if (withCover) {
                            TestRows.bare(2).copy(cover = CoverInfo(500u, 500u, "image/jpeg"))
                        } else {
                            TestRows.bare(2)
                        }
                    val settings =
                        SettingsSnapshot(
                            coverFill = fill,
                            coverImprove = improve,
                            coverQuality = CoverQuality.HUGE,
                        )
                    val no = noOf(row, SuggestionItem.COVER)
                    val view = songState(row, declined = listOf(no), settings = settings)
                    val listed = view.declined.any { it.item == SuggestionItem.COVER }
                    assertEquals(
                        "cover=$withCover fill=$fill improve=$improve",
                        if (withCover) improve else fill,
                        listed,
                    )
                }
            }
        }
    }

    @Test
    fun aNoComesBackWhenTheSwitchIsSwitchedOn() {
        // The no is not deleted by a switch (SPEC-says-what-it-does 22): same noes, switch on.
        val row = TestRows.bare(2)
        val noes = listOf(noOf(row, SuggestionItem.COVER), noOf(row, SuggestionItem.BPM))
        val off = songState(row, declined = noes, settings = SettingsSnapshot(coverFill = false))
        assertEquals(listOf(SuggestionItem.BPM), off.declined.map { it.item })
        val on = songState(row, declined = noes, settings = SettingsSnapshot(coverFill = true))
        assertEquals(
            listOf(SuggestionItem.COVER, SuggestionItem.BPM),
            on.declined.map { it.item },
        )
    }

    @Test
    fun theCoverMarkFollowsTheCoverQualityButTheTagRowShowsTheRealSize() {
        val row = TestRows.complete(1).copy(cover = CoverInfo(900u, 900u, "image/jpeg"))
        fun cover(quality: CoverQuality) =
            state(row, settings = SettingsSnapshot(coverQuality = quality))
        assertEquals(
            MarkState.MET,
            cover(CoverQuality.NICE).marks.single { it.item == BarItem.COVER }.state,
        )
        val sharp = cover(CoverQuality.HUGE)
        assertEquals(
            MarkState.MISSING_FILLABLE,
            sharp.marks.single { it.item == BarItem.COVER }.state,
        )
        assertTrue(BarItem.COVER in sharp.gaps)
        assertFalse(sharp.meetsBar)
        assertEquals(CoverSize(900, 900), sharp.coverSize)
    }

    @Test
    fun retryIsOfferedForNothingFoundAndFailedOnly() {
        val row = TestRows.bare(1)
        fun offered(memory: Memory, queued: Boolean = false): Boolean {
            memories[row.uri] = memory
            return state(row, queued).rememberedMisses
        }
        assertTrue(offered(Memory.NoLyrics(1u, 20_000)))
        assertTrue(offered(Memory.NoLyrics(3u, 20_000)))
        assertTrue(offered(Memory.Failed))
        assertFalse(offered(Memory.Waiting("text")))
        assertFalse(offered(Memory.New))
        assertFalse(offered(Memory.New, queued = true))
        assertEquals(LyricsLine.Queued, state(row, queued = true).lyrics.line)
    }

    @Test
    fun theLyricsLineIsLeftOutWhileLyricsAreDroppedOrAQueuedExistingSongIsNotWorkedOn() {
        val row = TestRows.bare(1, origin = Origin.BACKLOG)
        memories[row.uri] = Memory.Failed
        val dropped = SettingsSnapshot(barItems = BarItem.entries - BarItem.SYNCED_LYRICS)
        assertNull(state(row, settings = dropped).lyrics.line)
        assertFalse(state(row, settings = dropped).rememberedMisses)
        memories.clear()
        val off = SettingsSnapshot(workOnExisting = false)
        assertNull(state(row, queued = true, settings = off).lyrics.line)
        assertEquals(LyricsLine.Queued, state(row, queued = true).lyrics.line)
    }

    @Test
    fun aLosslessSongsQualityLineHasBitDepthAndSampleRate() {
        val quality = state(TestRows.complete(1)).quality
        assertEquals(Light.GREEN, quality.light)
        assertEquals(QualityLine(Codec.FLAC, 16, 44_100, null), quality.line)
        assertEquals(emptyList<Reason>(), quality.reasons)
        assertEquals(DeepCheck.NotChecked, quality.deepCheck)
    }

    @Test
    fun aLossySongsQualityLineHasTheBitrateAndTheReasonsComeFromTheStoredFacts() {
        val quality = state(TestRows.bare(1)).quality
        assertEquals(Light.RED, quality.light)
        assertEquals(QualityLine(Codec.MP3, null, null, 128), quality.line)
        assertEquals(listOf<Reason>(Reason.LowBitrate(128u)), quality.reasons)
    }

    @Test
    fun aFileThatReportsNothingHasNullPartsAndAnUnknownReason() {
        val row = TestRows.bare(1).copy(file = FileFacts(Codec.OTHER, null, null, null, null))
        val quality = state(row).quality
        assertEquals(QualityLine(Codec.OTHER, null, null, null), quality.line)
        assertTrue(quality.reasons.single() is Reason.Unknown)
        val lossless =
            state(
                    TestRows.complete(1)
                        .copy(file = FileFacts(Codec.ALAC, null, 48_000u, null, null)),
                )
                .quality
        assertEquals(QualityLine(Codec.ALAC, null, 48_000, null), lossless.line)
    }

    @Test
    fun theDetailsHaveTheFileFactsTheSizeFromTheStampAndThePathFromTheQueue() {
        val row = TestRows.complete(1)
        val details = state(row).quality.details
        assertEquals(
            FileDetails(
                format = "audio/flac",
                codec = Codec.FLAC,
                bitrateKbps = 900,
                sampleRateHz = 44_100,
                bitDepth = 16,
                channels = 2,
                durationMs = 215_000L,
                sizeBytes = TestRows.stamp.size,
                path = "Music/Rock/file1.flac",
            ),
            details,
        )
    }

    @Test
    fun aCoverWithoutASizeHasNoCoverSize() {
        val row = TestRows.complete(1).copy(cover = CoverInfo(null, null, "image/png"))
        val state = state(row)
        assertTrue(state.hasCover)
        assertNull(state.coverSize)
    }

    @Test
    fun aSongTheOwnerTookBackSaysSoAndCanBeRetried() {
        val state = songState(TestRows.bare(1), Memory.Failed, takenBack = true)
        assertEquals(LyricsLine.TakenBack, state.lyrics.line)
        assertEquals(true, state.rememberedMisses)
        // Without the note it is a failed song as before.
        assertEquals(LyricsLine.Failed, songState(TestRows.bare(1), Memory.Failed).lyrics.line)
    }

    @Test
    fun aSongWithAStepCarriesWhenItWasWritten() {
        assertEquals(null, songState(TestRows.complete(1)).undoWrittenAt)
        assertEquals(77L, songState(TestRows.complete(1), undoWrittenAt = 77L).undoWrittenAt)
    }

    @Test
    fun theUndoCardIsTheOneTheSourceGivesAndItsDateIsTheOneOfTheStep() {
        assertEquals(null, songState(TestRows.complete(1)).undoCard)
        val card = undoCardOf(textItem(ng.tshia.tiggidytaggidy.library.ChangeItem.TITLE, "a", "b"))
        val state = songState(TestRows.complete(1), undoCard = card)
        assertEquals(card, state.undoCard)
        assertEquals(card.writtenAt, state.undoWrittenAt)
    }

    @Test
    fun aSongWithItsLyricsCanBeRetriedWhenItWasNotRecognisedOrTakenBack() {
        // The text under "Not recognised" names Retry, and there was no button.
        fun offered(identity: Recalled, takenBack: Boolean = false): Boolean {
            val builder =
                SongStateBuilder({ _, _ -> takenBack }, identity = { _, _ -> identity }) { _, _ ->
                    Memory.New
                }
            val row = TestRows.complete(1)
            return builder.build(row, queueEntry(row), false, SettingsSnapshot()).rememberedMisses
        }
        assertTrue(offered(Recalled.NotFound(1u, 20_000)))
        assertTrue(offered(Recalled.Unsure("why")))
        assertTrue(offered(Recalled.New, takenBack = true))
        assertFalse(offered(Recalled.New))
    }

    @Test
    fun aSongIsOfferedStartOverForTheMissesOfCoverTempoAndGenreMoodToo() {
        fun offered(
            cover: CoverRecalled = CoverRecalled.New,
            tempo: TempoRecalled = TempoRecalled(),
            genreMood: GenreMoodRecalled = GenreMoodRecalled(),
        ): Boolean {
            val builder =
                SongStateBuilder(
                    cover = { _, _ -> cover },
                    tempo = { _, _ -> tempo },
                    genreMood = { _, _ -> genreMood },
                ) { _, _ ->
                    Memory.New
                }
            val row = TestRows.complete(1)
            return builder.build(row, queueEntry(row), false, SettingsSnapshot()).rememberedMisses
        }
        assertFalse(offered())
        assertTrue(offered(cover = CoverRecalled.NoneFound(1u, 20_000)))
        assertTrue(offered(tempo = TempoRecalled(Heard.NoTempo)))
        assertTrue(offered(genreMood = GenreMoodRecalled(mood = Field.nothingHeard())))
        assertTrue(offered(genreMood = GenreMoodRecalled(genre = Field.cannotBeHeard())))
        assertFalse(offered(tempo = TempoRecalled(Heard.Unsupported)))
        assertFalse(offered(genreMood = GenreMoodRecalled(mood = Field.found(listOf("Dark")))))
    }

    @Test
    fun theStripSaysWhatTheAppRemembersItCannotFill() {
        fun marks(tempo: TempoRecalled, genreMood: GenreMoodRecalled) =
            SongStateBuilder(tempo = { _, _ -> tempo }, genreMood = { _, _ -> genreMood }) { _, _ ->
                    Memory.New
                }
                .let {
                    val row = TestRows.complete(1).copy(mood = null, bpm = null)
                    it.build(row, queueEntry(row), false, SettingsSnapshot()).marks
                }
                .associate { it.item to it.state }
        val open = marks(TempoRecalled(), GenreMoodRecalled())
        assertEquals(MarkState.MISSING_FILLABLE, open[BarItem.BPM])
        assertEquals(MarkState.MISSING_FILLABLE, open[BarItem.MOOD])
        val heard =
            marks(TempoRecalled(Heard.NoTempo), GenreMoodRecalled(mood = Field.nothingHeard()))
        assertEquals(MarkState.MISSING_NOT_FILLABLE, heard[BarItem.BPM])
        assertEquals(MarkState.MISSING_NOT_FILLABLE, heard[BarItem.MOOD])
    }

    @Test
    fun theRememberedDeepCheckIsInTheSongsLightAndReasons() {
        // SPEC-quality-check 3: the worst of the metadata's light and the check's.
        fun quality(examined: Examined): QualityView {
            val builder = SongStateBuilder(examined = { _, _ -> examined }) { _, _ -> Memory.New }
            val row = TestRows.complete(1)
            return builder.build(row, queueEntry(row), false, SettingsSnapshot()).quality
        }
        val unchecked = quality(Examined.NotYet)
        assertEquals(Light.GREEN, unchecked.light)
        assertEquals(DeepCheck.NotChecked, unchecked.deepCheck)
        assertFalse(unchecked.cannotBeChecked)
        assertTrue(unchecked.awaitsMeasuring)

        val fake = DeepCheck.Checked(16_100u, 0u, false)
        val red = quality(Examined.Done(fake))
        assertEquals(Light.RED, red.light)
        assertEquals(fake, red.deepCheck)
        assertTrue(red.reasons.any { it is Reason.LowCutoff })
        assertFalse(red.awaitsMeasuring)

        val damaged = quality(Examined.Done(DeepCheck.Checked(null, 3u, false)))
        assertEquals(Light.YELLOW, damaged.light)

        val unsupported = quality(Examined.Unsupported)
        assertEquals(Light.GREEN, unsupported.light)
        assertTrue(unsupported.cannotBeChecked)
        assertFalse(unsupported.awaitsMeasuring)
    }

    @Test
    fun aSongMeetsTheBarOnlyOnceItIsMeasuredAndARedFileIsRedAtOnce() {
        // SPEC-song-status 4 and 5.
        fun built(row: IndexedSong, examined: Examined) =
            SongStateBuilder(examined = { _, _ -> examined }) { _, _ -> Memory.New }
                .build(row, queueEntry(row), false, SettingsSnapshot())
        val row = TestRows.complete(1)
        val open = built(row, Examined.NotYet)
        assertFalse(open.meetsBar)
        assertEquals(emptyList<BarItem>(), open.gaps)
        assertTrue(open.marks.onlyMeasuringIsLeft())
        val clean = built(row, Examined.Done(DeepCheck.Checked(21_000u, 0u, false)))
        assertTrue(clean.meetsBar)
        assertFalse(clean.quality.awaitsMeasuring)

        val low =
            row.copy(
                file = FileFacts(Codec.MP3, 96u, 44_100u, null, 2u.toUByte()),
                light = Light.RED,
            )
        val red = built(low, Examined.NotYet)
        assertFalse(red.quality.awaitsMeasuring)
        assertEquals(listOf(BarItem.QUALITY), red.gaps)
    }

    @Test
    fun aRedCheckMissesTheQualityItemOfTheSongsBar() {
        val builder =
            SongStateBuilder(
                examined = { _, _ -> Examined.Done(DeepCheck.Checked(16_100u, 0u, false)) },
            ) { _, _ ->
                Memory.New
            }
        val row = TestRows.complete(1)
        val state = builder.build(row, queueEntry(row), false, SettingsSnapshot())
        assertFalse(state.marks.single { it.item == BarItem.QUALITY }.state == MarkState.MET)
    }
}
