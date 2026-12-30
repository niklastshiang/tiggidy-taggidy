package ng.tshia.tiggidytaggidy.shell.list

import android.net.Uri
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import ng.tshia.tiggidytaggidy.core.BarItem
import ng.tshia.tiggidytaggidy.core.Codec
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.DeepCheck
import ng.tshia.tiggidytaggidy.core.FileFacts
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.DeclinedNo
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.Origin
import ng.tshia.tiggidytaggidy.library.Requirement
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.WaitingKind
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.pipeline.AligningKind
import ng.tshia.tiggidytaggidy.pipeline.AligningNow
import ng.tshia.tiggidytaggidy.pipeline.SuggestionPlans
import ng.tshia.tiggidytaggidy.quality.Examined
import ng.tshia.tiggidytaggidy.shell.Answers
import ng.tshia.tiggidytaggidy.shell.LyricsLine
import ng.tshia.tiggidytaggidy.shell.Mark
import ng.tshia.tiggidytaggidy.shell.MarkState
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.settings.CoverQuality
import ng.tshia.tiggidytaggidy.shell.settings.Grouping
import ng.tshia.tiggidytaggidy.shell.settings.ListOrder
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.setup.Fix
import ng.tshia.tiggidytaggidy.shell.setup.SetupStep
import ng.tshia.tiggidytaggidy.shell.setup.StepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ListStateBuilderTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    /** Wednesday 2026-12-02, noon in Berlin. */
    private val clock =
        Clock.fixed(LocalDateTime.of(2026, 12, 2, 12, 0).atZone(berlin).toInstant(), berlin)

    private val memories = mutableMapOf<Uri, Memory>()
    private val takenBack = mutableSetOf<Uri>()
    private val builder =
        ListStateBuilder({ uri, _: FileStamp -> memories[uri] ?: Memory.New }, clock) { uri, _ ->
            uri in takenBack
        }

    private fun at(date: String, time: String = "12:00") =
        LocalDateTime.parse("${date}T$time").atZone(berlin).toEpochSecond()

    private fun input(
        songs: List<IndexedSong>,
        settings: SettingsSnapshot = SettingsSnapshot(),
        queued: Set<Uri> = emptySet(),
        steps: List<StepStatus> = emptyList(),
        aligning: AligningNow? = null,
        onlyMissing: Boolean = false,
        folded: Boolean = false,
        toCheck: Int = 0,
        storageShort: Boolean = false,
        genreMoodOpen: Boolean = false,
        grantsLeft: Int = 0,
    ) =
        ListInput(
            songs,
            queued,
            settings,
            steps,
            aligning,
            onlyMissing,
            folded,
            toCheck,
            storageShort,
            genreMoodOpen = genreMoodOpen,
            grantsLeft = grantsLeft,
        )

    private fun build(songs: List<IndexedSong>, onlyMissing: Boolean = false) =
        builder.build(input(songs, onlyMissing = onlyMissing))

    @Test
    fun newSongsAreNewestFirstAndGroupedByWeek() {
        val songs =
            listOf(
                TestRows.complete(1, at("2026-11-20")),
                TestRows.complete(2, at("2026-12-02", "09:00")),
                TestRows.complete(3, at("2026-11-26")),
                TestRows.complete(4, at("2026-12-01")),
            )
        val groups = build(songs).newSongs
        assertEquals(
            listOf(GroupLabel.ThisWeek, GroupLabel.LastWeek, GroupLabel.Week(47, 2026)),
            groups.map { it.label },
        )
        assertEquals(listOf(listOf(2, 4), listOf(3), listOf(1)), groups.map { g -> ids(g) })
    }

    private fun ids(group: SongGroup) = group.rows.map { it.uri.lastPathSegment!!.toInt() }

    @Test
    fun theExplicitMarkComesFromTheIndex() {
        val songs = listOf(TestRows.complete(1).copy(explicit = true), TestRows.complete(2))
        val rows = builder.build(input(songs)).songs.associate { it.row.uri to it.row.explicit }
        assertEquals(mapOf(TestRows.uri(1) to true, TestRows.uri(2) to false), rows)
    }

    @Test
    fun aYearEndWeekIsOneGroupInTheSystemTimeZone() {
        val later =
            ListStateBuilder(
                { _, _ -> Memory.New },
                Clock.fixed(LocalDateTime.of(2027, 2, 1, 12, 0).atZone(berlin).toInstant(), berlin),
            )
        val songs =
            listOf(
                TestRows.complete(1, at("2026-12-28", "00:30")),
                TestRows.complete(2, at("2027-01-03", "23:30")),
                // an hour later it is Monday in Berlin, though still Sunday in UTC
                TestRows.complete(3, at("2027-01-03", "23:30") + 3_600),
            )
        val groups = later.build(input(songs)).newSongs
        assertEquals(
            listOf(GroupLabel.Week(1, 2027), GroupLabel.Week(53, 2026)),
            groups.map { it.label },
        )
        assertEquals(listOf(listOf(3), listOf(2, 1)), groups.map { ids(it) })
    }

    @Test
    fun byDayAndByMonth() {
        val songs =
            listOf(
                TestRows.complete(1, at("2026-12-02")),
                TestRows.complete(2, at("2026-12-01")),
                TestRows.complete(3, at("2026-11-30")),
                TestRows.complete(4, at("2026-11-02")),
            )
        val days = builder.build(input(songs, SettingsSnapshot(grouping = Grouping.DAY))).newSongs
        assertEquals(
            listOf(
                GroupLabel.Today,
                GroupLabel.Yesterday,
                GroupLabel.Day(LocalDate.of(2026, 11, 30)),
                GroupLabel.Day(LocalDate.of(2026, 11, 2)),
            ),
            days.map { it.label },
        )
        val months =
            builder.build(input(songs, SettingsSnapshot(grouping = Grouping.MONTH))).newSongs
        assertEquals(
            listOf(
                GroupLabel.Month(YearMonth.of(2026, 12)),
                GroupLabel.Month(YearMonth.of(2026, 11)),
            ),
            months.map { it.label },
        )
        assertEquals(listOf(2, 2), months.map { it.rows.size })
    }

    @Test
    fun existingSongsAreOneGroupBelowAndGroupedTheSameWhenUnfolded() {
        val songs =
            listOf(
                TestRows.complete(1, at("2026-12-02")),
                TestRows.complete(2, at("2026-11-20"), Origin.BACKLOG),
                TestRows.complete(3, at("2026-12-01"), Origin.BACKLOG),
            )
        val unfolded = build(songs)
        assertEquals(listOf(listOf(1)), unfolded.newSongs.map { ids(it) })
        assertFalse(unfolded.existing.folded)
        assertEquals(
            listOf(GroupLabel.ThisWeek, GroupLabel.Week(47, 2026)),
            unfolded.existing.groups.map { it.label },
        )
        val folded = builder.build(input(songs, folded = true)).existing
        assertTrue(folded.folded)
        assertEquals(emptyList<SongGroup>(), folded.groups)
        assertEquals(ExistingSummary(2, 2, null), folded.summary)
    }

    @Test
    fun theFoldedLineCountsSongsMeetingTheBarAndTheMostCommonGap() {
        val existing =
            listOf(
                TestRows.complete(1, origin = Origin.BACKLOG),
                TestRows.bare(2, origin = Origin.BACKLOG),
                TestRows.complete(3, origin = Origin.BACKLOG).copy(mood = null),
                TestRows.complete(4, origin = Origin.BACKLOG).copy(mood = null, bpm = null),
                TestRows.bare(5), // new: not counted,
            )
        val summary = build(existing).existing.summary
        // Mood is missing on 3 songs (2, 3, 4); BPM on 2; title, artist and others on 1 each
        assertEquals(ExistingSummary(4, 1, BarItem.MOOD), summary)
    }

    @Test
    fun tiesInTheMostCommonGapGoToTheEarlierItemOfTheBar() {
        val existing =
            listOf(
                TestRows.complete(1, origin = Origin.BACKLOG).copy(bpm = null),
                TestRows.complete(2, origin = Origin.BACKLOG).copy(album = " "),
            )
        assertEquals(BarItem.ALBUM, build(existing).existing.summary.mostCommonGap)
    }

    @Test
    fun droppedItemsAreLeftOutOfMarksCountsAndTheMostCommonGap() {
        val existing =
            listOf(
                TestRows.complete(1, origin = Origin.BACKLOG).copy(mood = null),
                TestRows.complete(2, origin = Origin.BACKLOG).copy(mood = null, bpm = null),
            )
        val dropped = SettingsSnapshot(barItems = BarItem.entries - BarItem.MOOD)
        val state = builder.build(input(existing, dropped))
        assertEquals(ExistingSummary(2, 1, BarItem.BPM), state.existing.summary)
        val row = state.existing.groups.single().rows[0]
        assertFalse(row.marks.any { it.item == BarItem.MOOD })
        assertEquals(BarItem.entries.size - 1, row.marks.size)
        val allDropped = builder.build(input(existing, SettingsSnapshot(barItems = emptyList())))
        assertEquals(ExistingSummary(2, 2, null), allDropped.existing.summary)
    }

    @Test
    fun theCoverQualityDecidesTheCountsTheGapAndTheMarks() {
        val existing =
            listOf(
                TestRows.complete(1, origin = Origin.BACKLOG)
                    .copy(cover = CoverInfo(800u, 800u, "image/jpeg")),
                TestRows.complete(2, origin = Origin.BACKLOG)
                    .copy(cover = CoverInfo(1000u, 1000u, "image/jpeg")),
            )
        fun state(quality: CoverQuality) =
            builder.build(input(existing, SettingsSnapshot(coverQuality = quality)))
        assertEquals(ExistingSummary(2, 2, null), state(CoverQuality.NICE).existing.summary)
        val sharp = state(CoverQuality.HUGE).existing
        assertEquals(ExistingSummary(2, 1, BarItem.COVER), sharp.summary)
        assertEquals(
            MarkState.MISSING_FILLABLE,
            sharp.groups
                .single()
                .rows
                .single { it.uri == existing[0].uri }
                .marks
                .single { it.item == BarItem.COVER }
                .state,
        )
        assertEquals(ExistingSummary(2, 2, null), state(CoverQuality.OKAY).existing.summary)
        val small = existing.map { it.copy(cover = CoverInfo(799u, 799u, "image/jpeg")) }
        assertEquals(
            ExistingSummary(2, 0, BarItem.COVER),
            builder
                .build(input(small, SettingsSnapshot(coverQuality = CoverQuality.NICE)))
                .existing
                .summary,
        )
    }

    @Test
    fun doneCountFollowsTheSwitches() {
        // SPEC-says-what-it-does 20: a song without a cover, one with a small cover and one with a
        // good cover; how many meet the bar for each pair of switches.
        val existing =
            listOf(
                TestRows.complete(1, origin = Origin.BACKLOG).copy(cover = null),
                TestRows.complete(2, origin = Origin.BACKLOG)
                    .copy(cover = CoverInfo(300u, 300u, "image/jpeg")),
                TestRows.complete(3, origin = Origin.BACKLOG),
            )
        fun summary(fill: Boolean, improve: Boolean): ExistingSummary {
            val items = if (fill || improve) BarItem.entries else BarItem.entries - BarItem.COVER
            return builder
                .build(
                    input(
                        existing,
                        SettingsSnapshot(
                            barItems = items,
                            coverFill = fill,
                            coverImprove = improve,
                        ),
                    ),
                )
                .existing
                .summary
        }
        assertEquals(ExistingSummary(3, 1, BarItem.COVER), summary(fill = true, improve = true))
        assertEquals(ExistingSummary(3, 2, BarItem.COVER), summary(fill = true, improve = false))
        assertEquals(ExistingSummary(3, 2, BarItem.COVER), summary(fill = false, improve = true))
        assertEquals(ExistingSummary(3, 3, null), summary(fill = false, improve = false))
    }

    @Test
    fun theFilterHidesSongsThatMeetTheBarInBothPartsButNotFromTheFoldedLine() {
        val songs =
            listOf(
                TestRows.complete(1),
                TestRows.bare(2),
                TestRows.complete(3, origin = Origin.BACKLOG),
                TestRows.bare(4, origin = Origin.BACKLOG),
            )
        val state = build(songs, onlyMissing = true)
        assertTrue(state.onlyMissing)
        assertEquals(listOf(listOf(2)), state.newSongs.map { ids(it) })
        assertEquals(listOf(listOf(4)), state.existing.groups.map { ids(it) })
        assertEquals(ExistingSummary(2, 1, BarItem.TITLE), state.existing.summary)
        val onlyComplete = build(listOf(TestRows.complete(1)), onlyMissing = true)
        assertEquals(emptyList<SongGroup>(), onlyComplete.newSongs)
    }

    @Test
    fun aRowCarriesTitleArtistThumbnailAndTheMarksInTheBarsOrder() {
        val row = build(listOf(TestRows.bare(1))).newSongs.single().rows.single()
        assertEquals("file1.flac", row.title)
        assertNull(row.artist)
        assertNull(row.thumbnail)
        assertFalse(row.meetsBar)
        assertEquals(SettingsSnapshot().barItems, row.marks.map { it.item })
        assertEquals(
            Mark(BarItem.SYNCED_LYRICS, MarkState.MISSING_FILLABLE),
            row.marks.single { it.item == BarItem.SYNCED_LYRICS },
        )
        assertEquals(
            Mark(BarItem.TITLE, MarkState.MISSING_FILLABLE),
            row.marks.first(),
        )
        assertEquals(
            Mark(BarItem.QUALITY, MarkState.LOW_QUALITY),
            row.marks.last(),
        )
        assertEquals(SettingsSnapshot().barItems, row.gaps)

        val full = build(listOf(TestRows.complete(2))).newSongs.single().rows.single()
        assertEquals("Title 2", full.title)
        assertEquals("Artist 2", full.artist)
        assertEquals("thumb2.webp", full.thumbnail)
        assertTrue(full.meetsBar)
        assertTrue(full.marks.all { it.state == MarkState.MET })
        assertEquals(emptyList<BarItem>(), full.gaps)
        assertNull(full.lyrics)
    }

    @Test
    fun aBlankTitleFallsBackToTheFileNameAndABlankArtistIsDropped() {
        val song = TestRows.complete(1).copy(title = "  ", artist = "")
        val row = build(listOf(song)).newSongs.single().rows.single()
        assertEquals("file1.flac", row.title)
        assertNull(row.artist)
    }

    @Test
    fun theLyricsLineCombinesTheRowWithPipelinesMemory() {
        val songs = (1..5).map { TestRows.bare(it) }
        memories[songs[0].uri] = Memory.Waiting("text")
        memories[songs[1].uri] = Memory.NoLyrics(1u, LocalDate.of(2026, 11, 30).toEpochDay())
        memories[songs[2].uri] = Memory.NoLyrics(3u, LocalDate.of(2026, 11, 30).toEpochDay())
        memories[songs[3].uri] = Memory.Failed
        val rows =
            builder
                .build(input(songs, queued = setOf(songs[4].uri)))
                .newSongs
                .single()
                .rows
                .associateBy { it.uri }
        assertEquals(LyricsLine.WaitingForAlignment, rows[songs[0].uri]!!.lyrics)
        assertEquals(
            LyricsLine.NothingFound(LocalDate.of(2026, 12, 7)),
            rows[songs[1].uri]!!.lyrics,
        )
        assertEquals(LyricsLine.NothingFound(null), rows[songs[2].uri]!!.lyrics)
        assertEquals(LyricsLine.Failed, rows[songs[3].uri]!!.lyrics)
        assertEquals(LyricsLine.Queued, rows[songs[4].uri]!!.lyrics)
    }

    @Test
    fun aQueuedExistingSongReadsQueuedOnlyWhileExistingSongsAreWorkedOn() {
        val song = TestRows.bare(1, origin = Origin.BACKLOG)
        fun lyrics(work: Boolean) =
            builder
                .build(
                    input(
                        listOf(song),
                        SettingsSnapshot(workOnExisting = work),
                        queued = setOf(song.uri),
                    ),
                )
                .existing
                .groups
                .single()
                .rows
                .single()
                .lyrics
        assertEquals(LyricsLine.Queued, lyrics(true))
        assertNull(lyrics(false))
    }

    @Test
    fun aSongWhoseLyricsWaitAsASuggestionOrWereDeclinedIsNotQueuedForLyrics() {
        // The song waits in the queue (for something else, say a lookup that got no answer), but
        // its lyrics are settled: the job asks for nothing and aligns nothing for them
        // (SPEC-suggestions 5, 7), so the row must not say that the lyrics are queued.
        val songs = (1..3).map { TestRows.bare(it) }
        val noes =
            listOf(
                DeclinedNo(
                    songs[1].uri,
                    SuggestionItem.LYRICS,
                    SuggestionPlans.said(songs[1], SuggestionItem.LYRICS) ?: "",
                ),
            )
        val answers = Answers(listOf(waiting(1, SuggestionItem.LYRICS, SuggestionKind.FILLS)), noes)
        val queued = songs.map { it.uri }.toSet()
        val rows =
            builder
                .build(input(songs, queued = queued).copy(answers = answers))
                .newSongs
                .single()
                .rows
                .associateBy { it.uri }
        assertNull("a lyrics suggestion waits", rows[songs[0].uri]!!.lyrics)
        assertNull("the lyrics were declined", rows[songs[1].uri]!!.lyrics)
        // A song whose lyrics nobody answered for is queued for them, as before.
        assertEquals(LyricsLine.Queued, rows[songs[2].uri]!!.lyrics)
    }

    @Test
    fun noLyricsLineWhenLyricsAreDroppedOrAlreadyThere() {
        val bare = TestRows.bare(1)
        memories[bare.uri] = Memory.Failed
        val dropped = SettingsSnapshot(barItems = BarItem.entries - BarItem.SYNCED_LYRICS)
        val droppedRow = builder.build(input(listOf(bare), dropped)).newSongs.single().rows.single()
        assertNull(droppedRow.lyrics)
        val done = TestRows.complete(2)
        memories[done.uri] = Memory.Waiting("stale")
        assertNull(build(listOf(done)).newSongs.single().rows.single().lyrics)
    }

    @Test
    fun theSongsToCheckCountAsWaitingForAlignmentWhileLyricsAreWanted() {
        val waiting = TestRows.bare(1)
        memories[waiting.uri] = Memory.Waiting("text")
        val songs = listOf(waiting, TestRows.complete(2), TestRows.complete(3))
        assertEquals(1, builder.build(input(songs)).waitingForAlignment)
        assertEquals(3, builder.build(input(songs, toCheck = 2)).waitingForAlignment)
        val dropped = SettingsSnapshot(barItems = BarItem.entries - BarItem.SYNCED_LYRICS)
        assertEquals(0, builder.build(input(songs, dropped, toCheck = 2)).waitingForAlignment)
    }

    @Test
    fun theStateCarriesTheNumberOfSongsThatCouldNotBeUnlockedForWriting() {
        val songs = listOf(TestRows.complete(1))
        assertEquals(0, builder.build(input(songs)).grantsLeft)
        assertEquals(3, builder.build(input(songs, grantsLeft = 3)).grantsLeft)
    }

    @Test
    fun theStateSaysWhenTheLastWriteWasRefusedForLackOfRoom() {
        val songs = listOf(TestRows.complete(1))
        assertFalse(builder.build(input(songs)).storageShort)
        assertTrue(builder.build(input(songs, storageShort = true)).storageShort)
    }

    @Test
    fun aSongToCheckHasItsLyricsAndReadsAsDoneWithoutALyricsLine() {
        // A check row reads as `Memory.New` (the job's view), and the song's lyrics are met.
        val checked = TestRows.complete(1)
        val state = builder.build(input(listOf(checked), toCheck = 1))
        val row = state.newSongs.single().rows.single()
        assertNull(row.lyrics)
        assertTrue(row.meetsBar)
    }

    private val mood = BarItem.entries - BarItem.SUBGENRE
    private val subgenre = BarItem.entries - BarItem.MOOD
    private val neither = BarItem.entries - BarItem.SUBGENRE - BarItem.MOOD

    @Test
    fun theGenreMoodOfferIsMadeWhileSubgenreOrMoodIsOnTheBarAndNothingWasDecided() {
        val size = ng.tshia.tiggidytaggidy.models.Manifest.GENRE_MOOD.totalSize
        fun offer(items: List<BarItem>, open: Boolean) =
            builder
                .build(input(emptyList(), SettingsSnapshot(barItems = items), genreMoodOpen = open))
                .genreMoodOffer
        assertEquals(size, offer(BarItem.entries, open = true))
        assertEquals(size, offer(mood, open = true))
        assertEquals(size, offer(subgenre, open = true))
        assertNull(offer(neither, open = true))
        assertNull(offer(BarItem.entries, open = false))
    }

    @Test
    fun theStateCarriesTheSwitchForTheDownloads() {
        assertFalse(builder.build(input(emptyList())).modelsMetered)
        val metered = SettingsSnapshot(modelsMetered = true)
        assertTrue(builder.build(input(emptyList(), metered)).modelsMetered)
    }

    @Test
    fun theGenreMoodStepIsNoNoticeOfItsOwn() {
        val genreMood =
            StepStatus(
                SetupStep.GENRE_MOOD_MODELS,
                false,
                Fix.DownloadModels(
                    1L,
                    true,
                    false,
                    group = ng.tshia.tiggidytaggidy.models.ModelGroup.GENRE_MOOD,
                ),
            )
        val battery = StepStatus(SetupStep.BATTERY, false, Fix.AppSettings)
        val state = builder.build(input(emptyList(), steps = listOf(battery, genreMood)))
        assertEquals(listOf(battery), state.notices)
    }

    @Test
    fun noticesAndTheProgressCardComeFromTheirInputs() {
        val met = StepStatus(SetupStep.READ_MEDIA_AUDIO, true, Fix.AppSettings)
        val missing = StepStatus(SetupStep.BATTERY, false, Fix.AppSettings)
        val state =
            builder.build(
                input(
                    emptyList(),
                    steps = listOf(met, missing),
                    aligning = AligningNow("Song", 2, 5, 3, 10),
                ),
            )
        assertEquals(listOf(missing), state.notices)
        assertEquals(ProgressCard("Song", 2, 5, 3, 10), state.progress)
        val idle = builder.build(input(emptyList()))
        assertEquals(emptyList<StepStatus>(), idle.notices)
        assertNull(idle.progress)
        assertEquals(ExistingSummary(0, 0, null), idle.existing.summary)
    }

    @Test
    fun aSongThatIsHeardGivesTheProgressCardOfTheHearing() {
        val hearing = AligningNow("Song", 2, 5, 0, 0, null, AligningKind.HEARING)
        assertEquals(
            ProgressCard("Song", 2, 5, 0, 0, AligningKind.HEARING),
            builder.build(input(emptyList(), aligning = hearing)).progress,
        )
        val timing = AligningNow("Song", 2, 5, 3, 10)
        assertEquals(
            AligningKind.ALIGNING,
            builder.build(input(emptyList(), aligning = timing)).progress!!.kind,
        )
    }

    @Test
    fun aGroupKeepsItsTotalWhenTheFilterHidesSongs() {
        val songs = listOf(TestRows.complete(1), TestRows.complete(2), TestRows.bare(3))
        val group = build(songs, onlyMissing = true).newSongs.single()
        assertEquals(1, group.rows.size)
        assertEquals(3, group.total)
        assertEquals(3, build(songs).newSongs.single().total)
    }

    @Test
    fun theWaitingCountIsTheSongsPipelineWillAlignWhateverTheFilterShows() {
        val fresh = TestRows.bare(1)
        val old = TestRows.bare(2, origin = Origin.BACKLOG)
        val done = TestRows.complete(3)
        memories[fresh.uri] = Memory.Waiting("a")
        memories[old.uri] = Memory.Waiting("b")
        memories[done.uri] = Memory.Waiting("c")
        val songs = listOf(fresh, old, done)
        assertEquals(2, builder.build(input(songs)).waitingForAlignment)
        val without = SettingsSnapshot(workOnExisting = false)
        assertEquals(1, builder.build(input(songs, settings = without)).waitingForAlignment)
        assertEquals(2, builder.build(input(songs, onlyMissing = true)).waitingForAlignment)
        val noLyrics = SettingsSnapshot(barItems = BarItem.entries - BarItem.SYNCED_LYRICS)
        assertEquals(0, builder.build(input(songs, settings = noLyrics)).waitingForAlignment)
    }

    @Test
    fun theStateSaysWhetherSyncedLyricsAreOnTheBar() {
        val songs = listOf(TestRows.bare(1))
        assertTrue(builder.build(input(songs)).lyricsWanted)
        val noLyrics = SettingsSnapshot(barItems = BarItem.entries - BarItem.SYNCED_LYRICS)
        assertFalse(builder.build(input(songs, settings = noLyrics)).lyricsWanted)
    }

    @Test
    fun theStateSaysWhetherTheBpmIsOnTheBar() {
        val songs = listOf(TestRows.bare(1))
        assertTrue(builder.build(input(songs)).bpmWanted)
        val noBpm = SettingsSnapshot(barItems = BarItem.entries - BarItem.BPM)
        assertFalse(builder.build(input(songs, settings = noBpm)).bpmWanted)
    }

    @Test
    fun theStateSaysWhetherTheManualRunMayUseAMeteredNetwork() {
        val songs = listOf(TestRows.bare(1))
        assertFalse(builder.build(input(songs)).manualMetered)
        val metered = SettingsSnapshot(manualMetered = true)
        assertTrue(builder.build(input(songs, settings = metered)).manualMetered)
        val always = SettingsSnapshot(lookupsMetered = true)
        assertTrue(builder.build(input(songs, settings = always)).manualMetered)
    }

    private fun missing(step: SetupStep) = StepStatus(step, false, Fix.AppSettings)

    @Test
    fun withoutSongsAndAMissingPermissionTheListSaysItWaitsForThem() {
        for (step in
            listOf(
                SetupStep.READ_MEDIA_AUDIO,
                SetupStep.ACCESS_MEDIA_LOCATION,
                SetupStep.MANAGE_MEDIA,
                SetupStep.NETWORK,
            )) {
            val state = builder.build(input(emptyList(), steps = listOf(missing(step))))
            assertEquals(step.name, EmptyReason.WAITING_FOR_PERMISSIONS, state.emptyReason)
        }
    }

    @Test
    fun theEmptySentenceNamesOnlyTheBlockingPermissions() {
        // Battery, models and notifications are missing too: none of them blocks the reading.
        val steps =
            listOf(
                missing(SetupStep.BATTERY),
                missing(SetupStep.POST_NOTIFICATIONS),
                missing(SetupStep.NETWORK),
                missing(SetupStep.MODELS),
                missing(SetupStep.READ_MEDIA_AUDIO),
            )
        val state = builder.build(input(emptyList(), steps = steps))
        assertEquals(EmptyReason.WAITING_FOR_PERMISSIONS, state.emptyReason)
        assertEquals(
            listOf(Requirement.INTERNET, Requirement.READ_MEDIA_AUDIO),
            state.emptyBlockedBy,
        )
    }

    @Test
    fun aMetPermissionIsNotNamedAndAListWithSongsNamesNone() {
        val met = StepStatus(SetupStep.READ_MEDIA_AUDIO, true, Fix.AppSettings)
        val steps = listOf(met, missing(SetupStep.MANAGE_MEDIA))
        assertEquals(
            listOf(Requirement.MANAGE_MEDIA),
            builder.build(input(emptyList(), steps = steps)).emptyBlockedBy,
        )
        val withSong = builder.build(input(listOf(TestRows.bare(1)), steps = steps))
        assertEquals(emptyList<Requirement>(), withSong.emptyBlockedBy)
        assertEquals(
            emptyList<Requirement>(),
            builder
                .build(input(emptyList(), steps = listOf(missing(SetupStep.POST_NOTIFICATIONS))))
                .emptyBlockedBy,
        )
    }

    @Test
    fun withoutNotificationsTheRunsReadSongsSoTheEmptyListIsNotWaiting() {
        val steps = listOf(missing(SetupStep.POST_NOTIFICATIONS))
        assertEquals(
            EmptyReason.NO_SONGS,
            builder.build(input(emptyList(), steps = steps)).emptyReason,
        )
    }

    @Test
    fun theModelsAndTheBatteryDoNotBlockTheReading() {
        val steps = listOf(missing(SetupStep.BATTERY), missing(SetupStep.MODELS))
        assertEquals(
            EmptyReason.NO_SONGS,
            builder.build(input(emptyList(), steps = steps)).emptyReason,
        )
    }

    @Test
    fun withEverythingAllowedAndNoSongTheListSaysThereAreNone() {
        assertEquals(EmptyReason.NO_SONGS, build(emptyList()).emptyReason)
    }

    @Test
    fun whileTheSongsAreReadTheEmptyListSaysSoUnlessAPermissionIsMissing() {
        val reading = input(emptyList()).copy(reading = true)
        assertEquals(EmptyReason.READING, builder.build(reading).emptyReason)
        val blocked = reading.copy(steps = listOf(missing(SetupStep.MANAGE_MEDIA)))
        assertEquals(EmptyReason.WAITING_FOR_PERMISSIONS, builder.build(blocked).emptyReason)
        val withSong = input(listOf(TestRows.bare(1))).copy(reading = true)
        assertNull(builder.build(withSong).emptyReason)
    }

    @Test
    fun withSongsThereIsNoEmptyReasonEvenWhenTheFilterHidesThemAll() {
        val songs = listOf(TestRows.complete(1, at("2026-12-02")))
        val steps = listOf(missing(SetupStep.MANAGE_MEDIA))
        assertNull(builder.build(input(songs, steps = steps)).emptyReason)
        assertNull(build(songs, onlyMissing = true).emptyReason)
    }

    @Test
    fun aSongTheOwnerTookBackReadsTakenBackAndAFailedOneFailed() {
        val songs = listOf(TestRows.bare(1), TestRows.bare(2))
        memories[TestRows.uri(1)] = Memory.Failed
        memories[TestRows.uri(2)] = Memory.Failed
        takenBack += TestRows.uri(1)
        val rows =
            builder.build(input(songs)).let { state ->
                (state.newSongs + state.existing.groups).flatMap { it.rows }
            }
        assertEquals(LyricsLine.TakenBack, rows.single { it.uri == TestRows.uri(1) }.lyrics)
        assertEquals(LyricsLine.Failed, rows.single { it.uri == TestRows.uri(2) }.lyrics)
    }

    @Test
    fun onlyTheCurrentGroupOfTheNewSongsIsLargeWhateverTheGrouping() {
        // The clock: Wednesday 2026-12-02.
        val songs =
            listOf(
                TestRows.complete(1, at("2026-12-02")),
                TestRows.complete(2, at("2026-12-01")),
                TestRows.complete(3, at("2026-11-25")),
                TestRows.complete(4, at("2026-12-02")).copy(origin = Origin.BACKLOG),
            )
        fun large(grouping: Grouping) =
            builder.build(input(songs, SettingsSnapshot(grouping = grouping))).let { state ->
                state.newSongs.map { it.label to it.large } to
                    state.existing.groups.map { it.large }
            }
        assertEquals(
            listOf(GroupLabel.ThisWeek to true, GroupLabel.LastWeek to false) to listOf(false),
            large(Grouping.WEEK),
        )
        assertEquals(
            listOf(
                GroupLabel.Today to true,
                GroupLabel.Yesterday to false,
                GroupLabel.Day(LocalDate.of(2026, 11, 25)) to false,
            ) to listOf(false),
            large(Grouping.DAY),
        )
        assertEquals(
            listOf(
                GroupLabel.Month(YearMonth.of(2026, 12)) to true,
                GroupLabel.Month(YearMonth.of(2026, 11)) to false,
            ) to listOf(false),
            large(Grouping.MONTH),
        )
    }

    @Test
    fun theSearchGetsNewAndExistingSongsTogetherNewestFirst() {
        val songs =
            listOf(
                TestRows.complete(1, at("2026-11-20")),
                TestRows.bare(2, at("2026-12-02"), Origin.BACKLOG),
                TestRows.bare(3, at("2026-11-26")),
            )
        fun ids(state: ListState) = state.songs.map { it.row.uri.lastPathSegment!!.toInt() }
        // Also while the existing songs are folded away.
        val state = builder.build(input(songs, folded = true))
        assertEquals(listOf(2, 3, 1), ids(state))
        assertEquals(state.newSongs.flatMap { it.rows }, state.songs.map { it.row }.drop(1))
        assertEquals(listOf(2, 3), ids(build(songs, onlyMissing = true)))
    }

    @Test
    fun theSearchLooksIntoTitleArtistAlbumAndTheFileNameOfASongWithoutATitle() {
        val state = build(listOf(TestRows.complete(1), TestRows.bare(2)))
        fun hits(typed: String) =
            state.songs.matching(typed)!!.map { it.uri.lastPathSegment!!.toInt() }
        assertEquals(listOf(1), hits("title artist album"))
        assertEquals(listOf(2), hits("file2"))
        assertEquals(emptyList<Int>(), hits("file1"))
    }

    /** The groups as "label: rows, fold", built as the list comes to the front or not. */
    private fun folds(
        songs: List<IndexedSong>,
        front: Boolean = true,
        grouping: Grouping = Grouping.WEEK,
        onlyMissing: Boolean = false,
        existingFolded: Boolean = false,
    ): List<Triple<GroupLabel, Int, Boolean?>> {
        val settings = SettingsSnapshot(grouping = grouping)
        val input = input(songs, settings, onlyMissing = onlyMissing, folded = existingFolded)
        val state = builder.build(input.copy(cameToFront = front))
        return (state.newSongs + state.existing.groups).map {
            Triple(it.label, it.rows.size, (it.fold as? GroupFold.Complete)?.folded)
        }
    }

    @Test
    fun aCompleteWeekFoldsWhenTheListComesToTheFrontAndKeepsItsNumber() {
        val songs =
            listOf(
                TestRows.complete(1, at("2026-11-20")),
                TestRows.complete(2, at("2026-11-21")),
                TestRows.complete(3, at("2026-11-26")),
                TestRows.bare(4, at("2026-11-26")),
            )
        val week47 = GroupLabel.Week(47, 2026)
        assertEquals(
            listOf(Triple(GroupLabel.LastWeek, 2, null), Triple(week47, 2, false)),
            folds(songs, front = false),
        )
        assertEquals(
            listOf(Triple(GroupLabel.LastWeek, 2, null), Triple(week47, 0, true)),
            folds(songs),
        )
        assertEquals(2, build(songs).newSongs.last().total)
    }

    @Test
    fun aSongThatOnlyWaitsToBeMeasuredIsNeitherDoneNorAGapUntilItIsMeasured() {
        // SPEC-song-status 5 and 6: its group does not fold, "Only gaps" does not list it, and the
        // measurement makes it a song that just became done.
        var examined: Examined = Examined.NotYet
        val open =
            ListStateBuilder(
                { _, _ -> Memory.New },
                clock,
                views = BarViews(examined = { _, _ -> examined }),
            )
        val songs = listOf(TestRows.complete(1, at("2026-11-20"), Origin.BACKLOG))
        fun state(onlyMissing: Boolean = false) =
            open.build(input(songs, onlyMissing = onlyMissing).copy(cameToFront = true))

        val before = state()
        val row = before.songs.single().row
        assertTrue(row.awaitsMeasuring)
        assertFalse(row.meetsBar)
        assertEquals(emptyList<BarItem>(), row.gaps)
        assertEquals(GroupFold.Fixed, before.existing.groups.single().fold)
        assertEquals(ExistingSummary(1, 0, null), before.existing.summary)
        assertEquals(emptyList<ListedSong>(), state(onlyMissing = true).songs)

        examined = Examined.Done(DeepCheck.Checked(21_000u, 0u, false))
        val after = state()
        val done = after.songs.single().row
        assertTrue(done.meetsBar)
        assertFalse(done.awaitsMeasuring)
        assertTrue(after.existing.groups.single().fold is GroupFold.Complete)
        val quality = done.marks.indexOfFirst { it.item == BarItem.QUALITY }
        assertEquals(
            mapOf(done.uri to setOf(quality)),
            becameDone(mapOf(row.uri to row), listOf(done)),
        )
    }

    @Test
    fun theCurrentGroupIsNeverFoldedWhateverTheGrouping() {
        for (origin in listOf(Origin.NEW, Origin.BACKLOG)) {
            val songs =
                listOf(
                    TestRows.complete(1, at("2026-12-02"), origin),
                    TestRows.complete(2, at("2026-10-02"), origin),
                )
            for (grouping in Grouping.entries) {
                val (current, old) = folds(songs, grouping = grouping)
                assertEquals("$origin by $grouping", listOf(1, null), current.toList().drop(1))
                assertEquals("$origin by $grouping", listOf(0, true), old.toList().drop(1))
            }
        }
    }

    @Test
    fun existingGroupsAreFoldedWhenTheirCardIsUnfoldedLater() {
        val songs = listOf(TestRows.complete(1, at("2026-11-20"), Origin.BACKLOG))
        assertEquals(emptyList<Any>(), folds(songs, existingFolded = true))
        assertEquals(
            listOf(Triple(GroupLabel.Week(47, 2026), 0, true)),
            folds(songs, front = false),
        )
    }

    @Test
    fun aWeekThatStopsBeingTheCurrentOneIsStillTheOneTheOwnerOpened() {
        val songs = listOf(TestRows.complete(1, at("2026-11-26")))
        folds(songs)
        builder.folds.toggle(groupId(false, Grouping.WEEK, LocalDate.of(2026, 11, 26)))
        assertEquals(listOf(Triple(GroupLabel.LastWeek, 1, false)), folds(songs))
        // A week later it has another name; the week after it, then "last week", is folded.
        val later =
            ListStateBuilder(
                { _, _ -> Memory.New },
                Clock.offset(clock, Duration.ofDays(7)),
                folds = builder.folds,
            )
        val groups =
            later
                .build(
                    input(songs + TestRows.complete(2, at("2026-12-02"))).copy(cameToFront = true),
                )
                .newSongs
        assertEquals(
            listOf(GroupLabel.LastWeek, GroupLabel.Week(48, 2026)),
            groups.map { it.label },
        )
        assertEquals(listOf(0, 1), groups.map { it.rows.size })
    }

    @Test
    fun withTheFilterOnACompleteWeekIsNotListedAndStaysFolded() {
        val songs = listOf(TestRows.complete(1, at("2026-11-20")))
        folds(songs)
        assertEquals(emptyList<Any>(), folds(songs, front = false, onlyMissing = true))
        assertEquals(
            listOf(Triple(GroupLabel.Week(47, 2026), 0, true)),
            folds(songs, front = false),
        )
    }

    private val mixed =
        listOf(
            TestRows.complete(1, at("2026-11-20")).copy(artist = "Muse", title = "Uprising"),
            TestRows.bare(2, at("2026-12-02"), Origin.BACKLOG).copy(artist = "Blur"),
            TestRows.complete(3, at("2026-12-01")).copy(artist = "Beck", title = "Loser"),
            TestRows.bare(4, at("2026-11-26")).copy(displayName = "07.mp3"),
        )

    private fun letters(state: ListState) =
        state.letters!!.associate { group ->
            group.letter to group.rows.map { it.uri.lastPathSegment!!.toInt() }
        }

    @Test
    fun inAtoZNewAndExistingSongsStandTogetherUnderTheirLetters() {
        // Also while the existing songs are folded away by time.
        val byName = input(mixed, folded = true).copy(order = ListOrder.NAME)
        val state = builder.build(byName)
        assertEquals(mapOf('B' to listOf(3, 2), 'M' to listOf(1), '#' to listOf(4)), letters(state))
        assertEquals(listOf('B', 'M', '#'), state.letters!!.map { it.letter })
        assertEquals(ListOrder.NAME, state.order)
        assertEquals(emptyList<SongGroup>(), state.newSongs + state.existing.groups)
        assertEquals(
            emptyList<SongGroup>(),
            builder.build(byName.copy(existingFolded = false)).existing.groups,
        )
        // The search lists its hits in the same order.
        assertEquals(state.letters.flatMap { it.rows }, state.songs.map { it.row })
    }

    @Test
    fun theFilterHoldsInAtoZAndALetterWithoutASongIsNotThere() {
        val state = builder.build(input(mixed, onlyMissing = true).copy(order = ListOrder.NAME))
        assertEquals(mapOf('B' to listOf(2), '#' to listOf(4)), letters(state))
        assertEquals(listOf(2, 4), state.songs.map { it.row.uri.lastPathSegment!!.toInt() })
    }

    @Test
    fun byTimeThereAreNoLetters() {
        val state = build(mixed)
        assertNull(state.letters)
        assertEquals(ListOrder.TIME, state.order)
    }

    @Test
    fun groupsThatBecameCompleteFoldAlsoWhenTheListCameToTheFrontInAtoZ() {
        val songs = listOf(TestRows.complete(1, at("2026-11-20")))
        builder.build(input(songs).copy(order = ListOrder.NAME, cameToFront = true))
        assertEquals(
            listOf(Triple(GroupLabel.Week(47, 2026), 0, true)),
            folds(songs, front = false),
        )
    }

    // ---- suggestions: rows, filter, card (SPEC-suggestions 14 and 15, app-shell-75) ----

    private fun waiting(id: Int, item: SuggestionItem, kind: SuggestionKind) =
        WaitingKind(TestRows.uri(id), TestRows.stamp, item, kind)

    private val withSuggestions =
        listOf(
            TestRows.complete(1, at("2026-12-01")),
            TestRows.bare(2, at("2026-12-02")),
            TestRows.complete(3, at("2026-11-01"), Origin.BACKLOG),
            TestRows.complete(4, at("2026-11-02"), Origin.BACKLOG),
        )

    private val someAnswers =
        Answers(
            listOf(
                waiting(2, SuggestionItem.ALBUM, SuggestionKind.FILLS),
                waiting(2, SuggestionItem.GENRE, SuggestionKind.FILLS),
                waiting(3, SuggestionItem.YEAR, SuggestionKind.DIFFERS),
                // A song the index does not have.
                waiting(99, SuggestionItem.ALBUM, SuggestionKind.FILLS),
            ),
            emptyList(),
        )

    private fun suggested(state: ListState) =
        state.suggested.map { it.uri.lastPathSegment!!.toInt() }

    private fun flat(state: ListState) =
        (state.newSongs + state.existing.groups).flatMap { g ->
            g.rows.map { it.uri.lastPathSegment!!.toInt() }
        }

    @Test
    fun theCardCountsTheSongsWithSuggestionsAndThoseThatFillOrMend() {
        val state = builder.build(input(withSuggestions).copy(answers = someAnswers))
        assertEquals(2, state.suggestionSongs)
        assertEquals(1, state.writableSongs)
        assertFalse(state.onlySuggestions)
        assertEquals(
            listOf(1, 2, 3, 4),
            state.songs.map { it.row.uri.lastPathSegment!!.toInt() }.sorted(),
        )
    }

    @Test
    fun theSuggestedSongsAreNewAndExistingTogetherTheNewestFirst() {
        val state =
            builder.build(input(withSuggestions, folded = false).copy(answers = someAnswers))
        assertEquals(listOf(2, 3), suggested(state))
        // The songs themselves are all of them, whatever has a suggestion.
        assertEquals(setOf(1, 2, 3, 4), flat(state).toSet())
        assertEquals(2, state.suggestionSongs)
    }

    @Test
    fun theSuggestedSongsDoNotDependOnTheGapFilterTheFoldAndTheOrder() {
        // Song 3 has only a difference: it meets the bar (rule 14), so "Only gaps" drops it from
        // the songs; its suggestion waits all the same.
        val gaps =
            builder.build(input(withSuggestions, onlyMissing = true).copy(answers = someAnswers))
        assertEquals(listOf(2), flat(gaps))
        assertEquals(listOf(2, 3), suggested(gaps))
        val folded =
            builder.build(input(withSuggestions, folded = true).copy(answers = someAnswers))
        assertEquals(listOf(2, 3), suggested(folded))
        val az =
            builder.build(
                input(withSuggestions).copy(answers = someAnswers, order = ListOrder.NAME),
            )
        assertEquals(
            setOf(1, 2, 3, 4),
            az.letters!!.flatMap { it.rows }.map { it.uri.lastPathSegment!!.toInt() }.toSet(),
        )
        assertEquals(listOf(2, 3), suggested(az))
    }

    @Test
    fun withoutAnySuggestionNoSongIsSuggested() {
        val state = builder.build(input(withSuggestions))
        assertEquals(0, state.suggestionSongs)
        assertEquals(emptyList<Int>(), suggested(state))
        assertEquals(4, state.songs.size)
    }

    @Test
    fun theRowSaysHowManySuggestionsInTheManualModeAndOnlyHasTheSignInTheAutomaticOne() {
        val rows = { mode: WriteMode ->
            builder
                .build(
                    input(withSuggestions, SettingsSnapshot(writeMode = mode))
                        .copy(answers = someAnswers),
                )
                .songs
                .associate { it.row.uri.lastPathSegment!!.toInt() to it.row }
        }
        val manual = rows(WriteMode.MANUAL)
        assertEquals(listOf(0, 2, 1, 0), listOf(1, 2, 3, 4).map { manual.getValue(it).suggestions })
        assertTrue(manual.values.all { it.countSuggestions })
        val automatic = rows(WriteMode.AUTOMATIC)
        assertEquals(
            listOf(0, 2, 1, 0),
            listOf(1, 2, 3, 4).map { automatic.getValue(it).suggestions },
        )
        assertTrue(automatic.values.none { it.countSuggestions })
    }

    @Test
    fun anItemThatWaitsIsMissingOnTheBarAndAnItemOfOnlyADifferenceIsNot() {
        val answers =
            Answers(
                listOf(
                    // The file has a title and an artist: a mend that waits still counts as
                    // missing.
                    waiting(1, SuggestionItem.NAME, SuggestionKind.MENDS),
                    waiting(3, SuggestionItem.NAME, SuggestionKind.DIFFERS),
                ),
                emptyList(),
            )
        val rows =
            builder.build(input(withSuggestions).copy(answers = answers)).songs.associate {
                it.row.uri.lastPathSegment!!.toInt() to it.row
            }
        assertFalse(rows.getValue(1).meetsBar)
        assertEquals(listOf(BarItem.TITLE, BarItem.ARTIST), rows.getValue(1).gaps)
        assertEquals(
            MarkState.MISSING_FILLABLE,
            rows.getValue(1).marks.first { it.item == BarItem.TITLE }.state,
        )
        assertTrue(rows.getValue(3).meetsBar)
        assertTrue(rows.getValue(4).meetsBar)
    }

    @Test
    fun aSongDoneOnlyBecauseOfANoCountsAsDoneAndIsNoGap() {
        val song = TestRows.complete(1, at("2026-12-01")).copy(bpm = null)
        val answers = Answers(emptyList(), listOf(DeclinedNo(song.uri, SuggestionItem.BPM, "")))
        val before = builder.build(input(listOf(song)))
        assertFalse(before.songs.single().row.meetsBar)
        val after = builder.build(input(listOf(song)).copy(answers = answers))
        val row = after.songs.single().row
        assertTrue(row.meetsBar)
        assertEquals(emptyList<BarItem>(), row.gaps)
        // "Only gaps" does not list it, and the line of the most common gap does not name it.
        assertEquals(
            0,
            flat(builder.build(input(listOf(song), onlyMissing = true).copy(answers = answers)))
                .size,
        )
    }

    @Test
    fun aGroupWithASongThatHasASuggestionWaitingIsNotCompleteAndStaysOpen() {
        val songs =
            listOf(TestRows.complete(1, at("2026-11-20")), TestRows.complete(2, at("2026-11-21")))
        val answers =
            Answers(listOf(waiting(2, SuggestionItem.NAME, SuggestionKind.MENDS)), emptyList())
        val none = builder.build(input(songs))
        assertTrue(none.newSongs.single().fold is GroupFold.Complete)
        val waits = builder.build(input(songs).copy(answers = answers))
        assertTrue(waits.newSongs.single().fold is GroupFold.Fixed)
    }

    // SPEC-standings 26 and 27: what the row's tail is made of is counted here, not by the screen.

    private fun rowOf(
        song: IndexedSong,
        answers: Answers = Answers.NONE,
        settings: SettingsSnapshot = SettingsSnapshot(),
        queued: Boolean = false,
    ): SongRow =
        builder
            .build(
                input(listOf(song), settings, if (queued) setOf(song.uri) else emptySet())
                    .copy(answers = answers),
            )
            .songs
            .single()
            .row

    private val noLyrics =
        TestRows.complete(1, at("2026-12-01"))
            .copy(lyrics = LyricsStatus.NONE, syncedLines = null, plainText = null)

    @Test
    fun theRowCountsTheDeclinedItemsAndTitleAndArtistAreOne() {
        val song =
            TestRows.complete(1, at("2026-12-01")).copy(title = null, artist = null, bpm = null)
        val said = { item: SuggestionItem -> SuggestionPlans.said(song, item) ?: "" }
        val noes =
            listOf(
                DeclinedNo(song.uri, SuggestionItem.NAME, said(SuggestionItem.NAME)),
                DeclinedNo(song.uri, SuggestionItem.BPM, said(SuggestionItem.BPM)),
            )
        val row = rowOf(song, Answers(emptyList(), noes))
        assertEquals(2, row.declined)
        assertTrue(row.meetsBar)
        assertEquals(0, rowOf(song).declined)
        // A no that does not hold any more (the file says something else) is not counted.
        val stale = noes.map { it.copy(fileSaid = "something else") }
        assertEquals(0, rowOf(song, Answers(emptyList(), stale)).declined)
    }

    @Test
    fun moreGapsAreTheGapsTheLyricsLineDoesNotName() {
        val song = noLyrics.copy(cover = null, mood = null)
        val row = rowOf(song, queued = true)
        assertEquals(LyricsLine.Queued, row.lyrics)
        assertEquals(
            listOf(BarItem.COVER, BarItem.MOOD, BarItem.SYNCED_LYRICS).sorted(),
            row.gaps.sorted(),
        )
        assertEquals(2, row.moreGaps)
        assertEquals(0, rowOf(noLyrics, queued = true).moreGaps)
    }

    @Test
    fun theQualityCountsAsAGapTheLeadDoesNotName() {
        val low = FileFacts(Codec.MP3, 96u, 44_100u, null, 2u.toUByte())
        val row = rowOf(noLyrics.copy(cover = null, file = low), queued = true)
        assertEquals(LyricsLine.Queued, row.lyrics)
        assertEquals(2, row.moreGaps)
        assertTrue(BarItem.QUALITY in row.gaps)
    }

    @Test
    fun inTheManualModeTheItemsThatWaitAreNamedByTheSuggestionsNote() {
        val song = TestRows.complete(1, at("2026-12-01")).copy(album = null, mood = null)
        val answers =
            Answers(listOf(waiting(1, SuggestionItem.ALBUM, SuggestionKind.FILLS)), emptyList())
        val manual = rowOf(song, answers, SettingsSnapshot(writeMode = WriteMode.MANUAL))
        assertEquals(1, manual.suggestions)
        assertEquals(listOf(BarItem.ALBUM, BarItem.MOOD), manual.gaps)
        assertEquals(1, manual.moreGaps)
        // In the automatic mode the suggestions do not lead: the row names the gaps itself.
        val automatic = rowOf(song, answers, SettingsSnapshot(writeMode = WriteMode.AUTOMATIC))
        assertEquals(0, automatic.moreGaps)
    }

    @Test
    fun aRowThatLeadsWithItsGapsOrMeetsTheBarHasNoMoreGaps() {
        val missing = TestRows.complete(1, at("2026-12-01")).copy(cover = null, mood = null)
        assertEquals(0, rowOf(missing).moreGaps)
        assertEquals(0, rowOf(TestRows.complete(2, at("2026-12-01"))).moreGaps)
    }
}
