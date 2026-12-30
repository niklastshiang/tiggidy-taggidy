package ng.tshia.tiggidytaggidy.backup

import android.net.Uri
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.duplicates.KeptDuplicates
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.DeclinedNo
import ng.tshia.tiggidytaggidy.library.FolderChoices
import ng.tshia.tiggidytaggidy.library.LeftOut
import ng.tshia.tiggidytaggidy.library.LeftOutSong
import ng.tshia.tiggidytaggidy.library.QueueState
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.pipeline.OwnersWord
import ng.tshia.tiggidytaggidy.shell.settings.CoverQuality
import ng.tshia.tiggidytaggidy.shell.settings.Grouping
import ng.tshia.tiggidytaggidy.tempo.Heard
import ng.tshia.tiggidytaggidy.tempo.TempoMemory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** From one phone to another, and back again (SPEC-backup 3 and 9 to 15). */
@RunWith(RobolectricTestRunner::class)
class RestoreTest {
    private val old = Phone(RuntimeEnvironment.getApplication())
    private val new = Phone(RuntimeEnvironment.getApplication())

    @After
    fun tearDown() {
        old.database.close()
        new.database.close()
    }

    private fun Phone.identity(uri: Uri) = IdentityMemory(database).recall(uri, media.stamp(uri))

    private fun Phone.cover(uri: Uri) = CoverMemory(database).recall(uri, media.stamp(uri))

    private fun Phone.tempo(uri: Uri) = TempoMemory(database).recall(uri, media.stamp(uri))

    private fun Phone.identify(uri: Uri, title: String) =
        IdentityMemory(database).remember(uri, media.stamp(uri), Recalled.Found(identityOf(title)))

    private fun Phone.state(uri: Uri) = queue.state(checkNotNull(media.song(uri)))

    /** The backup of [old] as it arrives on [new]: written to a file and read again. */
    private fun backup(withKey: Boolean = false): BackupContent {
        val content = checkNotNull(old.restore.contents(withKey))
        val password = if (withKey) "a password".toCharArray() else null
        val opened = BackupCodec.read(BackupCodec.write(content, HEAD, password))
        if (password == null) return (opened as OpenedBackup.Read).content
        val read = BackupCodec.unlock(opened as OpenedBackup.Locked, password)
        return (read as OpenedBackup.Read).content
    }

    private fun move(withKey: Boolean = false) =
        checkNotNull(new.restore.restore(HEAD, backup(withKey)))

    /** The old phone's song and everything the owner can have said about it. */
    private fun decideEverything(name: String = "a.mp3"): Uri {
        val uri = old.media.put(name)
        old.identify(uri, "A")
        val stamp = old.media.stamp(uri)
        CoverMemory(old.database).remember(uri, stamp, CoverRecalled.KeptByOwner)
        TempoMemory(old.database).rememberOwners(uri, stamp, 90u)
        Declined(old.database).decline(uri, SuggestionItem.ALBUM, "LP", "Single")
        return uri
    }

    @Test
    fun whatTheOwnerSaidAboutASongIsThereOnTheOtherPhone() {
        decideEverything()
        new.media.put("other.mp3", size = 5)
        val here = new.media.put("a.mp3", "Download/")
        new.index.refresh()
        new.queue.markDone(checkNotNull(new.media.song(here)))
        move()
        assertEquals(Recalled.Found(identityOf("A")), new.identity(here))
        assertEquals(CoverRecalled.KeptByOwner, new.cover(here))
        assertEquals(90u, new.tempo(here).owners)
        val no = DeclinedNo(here, SuggestionItem.ALBUM, "Single", "LP")
        assertEquals(listOf(no), Declined(new.database).all())
        assertEquals("the song is looked at again", QueueState.QUEUED, new.state(here))
        val word = OwnersWord(new.media.stamp(here), identityOf("A"), true, 90u)
        assertEquals(word, new.words.of(here))
    }

    @Test
    fun aSongTheBackupSaysNothingNewAboutIsNotLookedAtAgain() {
        val uri = decideEverything()
        old.index.refresh()
        old.queue.markDone(checkNotNull(old.media.song(uri)))
        checkNotNull(old.restore.restore(HEAD, backup()))
        assertEquals(QueueState.DONE, old.state(uri))
        assertNull(old.words.of(uri))
    }

    @Test
    fun whatWasRememberedForAnOlderStateOfAFileIsNotInTheBackup() {
        val uri = decideEverything()
        old.media.put("a.mp3", size = 1_001, uri = uri)
        val song = backup().songs.single()
        assertNull(song.identity)
        assertFalse(song.ownCover)
        assertNull(song.tempo)
        assertEquals("a no holds for what the file says", 1, song.noes.size)
    }

    @Test
    fun theOwnersCoverIsOnlyInTheFileItWasChosenIn() {
        decideEverything()
        val here = new.media.put("a.mp3", size = 9_999)
        move()
        assertEquals(CoverRecalled.New, new.cover(here))
        assertEquals(Recalled.Found(identityOf("A")), new.identity(here))
    }

    @Test
    fun foldersAndSongsLeftOutLeaveTheQueue() {
        old.media.put("book.mp3", "Music/Books/")
        val single = old.media.put("b.mp3", size = 2_000)
        LeftOut(old.database).leaveOutFolder("Music/Books/")
        LeftOut(old.database).leaveOutSong(LeftOutSong(single, "B", "Band"))
        val book = new.media.put("book.mp3", "Music/Books/")
        val song = new.media.put("b.mp3", "Music/New/", size = 2_000)
        val stays = new.media.put("c.mp3", size = 3_000)
        new.index.refresh()
        assertEquals(setOf(book, song), move().gone.toSet())
        assertEquals(listOf("Music/Books/"), LeftOut(new.database).folders())
        assertEquals(listOf(LeftOutSong(song, "B", "Band")), LeftOut(new.database).songs())
        assertEquals(listOf(stays), new.queue.all().map { it.uri })
    }

    @Test
    fun aSongThatIsNotHereWaitsForItsFile() {
        decideEverything()
        move()
        assertEquals(listOf("a.mp3"), new.restore.left()?.waiting)
        val other = new.media.put("b.mp3", size = 7)
        val here = new.media.put("a.mp3", "Download/")
        assertEquals(listOf(other, here), new.index.refresh().songs.map { it.uri })
        assertEquals(Recalled.Found(identityOf("A")), new.identity(here))
        assertEquals(CoverRecalled.KeptByOwner, new.cover(here))
        assertEquals(90u, new.tempo(here).owners)
        assertEquals(QueueState.QUEUED, new.state(here))
        assertEquals(Recalled.New, new.identity(other))
        assertEquals(emptyList<String>(), new.restore.left()?.waiting)
    }

    @Test
    fun aWaitingSongThatWasLeftOutNeverEntersTheQueue() {
        val uri = old.media.put("a.mp3")
        LeftOut(old.database).leaveOutSong(LeftOutSong(uri, "A", null))
        move()
        new.media.put("b.mp3", size = 7)
        new.index.refresh()
        val here = new.media.put("a.mp3")
        assertEquals(emptyList<Any>(), new.index.refresh().songs)
        assertNull(new.state(here))
        assertEquals(listOf(here), LeftOut(new.database).songs().map { it.uri })
        new.restore.undo()
        new.index.refresh()
        assertEquals("the undo brings it back", QueueState.QUEUED, new.state(here))
    }

    @Test
    fun theAppsOwnWriteOfAKnownSongIsNoArrival() {
        val known = new.media.put("b.mp3", size = 7)
        new.index.refresh()
        decideEverything()
        move()
        new.media.put("b.mp3", size = 1_000, uri = known)
        new.index.refresh()
        assertEquals(listOf("a.mp3"), new.restore.left()?.waiting)
        assertEquals(Recalled.New, new.identity(known))
    }

    @Test
    fun aSongInAFolderTakenBackInIsFoundToo() {
        decideEverything()
        LeftOut(new.database).leaveOutFolder("Music/")
        new.index.refresh()
        move()
        val here = new.media.put("a.mp3")
        new.index.refresh()
        assertEquals(listOf("a.mp3"), new.restore.left()?.waiting)
        LeftOut(new.database).takeInFolder("Music/")
        new.index.refresh()
        assertEquals(Recalled.Found(identityOf("A")), new.identity(here))
        assertEquals(emptyList<String>(), new.restore.left()?.waiting)
    }

    /** Which songs [phone] keeps both of, as file names. */
    private fun kept(phone: Phone): List<Set<String>> =
        KeptDuplicates(phone.database).all().map { pair ->
            phone.media.rows
                .filter { it.uri.toString() in listOf(pair.a, pair.b) }
                .map { it.displayName }
                .toSet()
        }

    /** The old phone's owner keeps a.flac and a.mp3, and a.mp3 and a.ogg; b.mp3 is in no pair. */
    private fun keepPairs() {
        val flac = old.media.put("a.flac", size = 9_000)
        val mp3 = old.media.put("a.mp3")
        val ogg = old.media.put("a.ogg", size = 700)
        old.media.put("b.mp3", size = 5)
        KeptDuplicates(old.database).keep(listOf(flac, mp3))
        KeptDuplicates(old.database).keep(listOf(mp3, ogg))
    }

    @Test
    fun songsTheOwnerKeepsBothOfAreNotAskedAboutAgain() {
        keepPairs()
        assertEquals(setOf("a.flac", "a.mp3", "a.ogg"), backup().songs.map { it.name }.toSet())
        // Other files first, so that the URIs are other ones than on the old phone.
        new.media.put("x.mp3", size = 1)
        new.media.put("a.ogg", "Music/New/", size = 700)
        new.media.put("a.mp3", "Music/New/")
        val flac = new.media.put("a.flac", "Music/New/", size = 9_000)
        move()
        assertEquals(setOf(setOf("a.flac", "a.mp3"), setOf("a.mp3", "a.ogg")), kept(new).toSet())
        assertEquals(2, kept(new).size)
        assertNull("nothing about the song itself has changed", new.words.of(flac))
        new.restore.undo()
        assertEquals(emptyList<Set<String>>(), kept(new))
    }

    @Test
    fun aPairIsKeptOnceItsSecondSongArrives() {
        keepPairs()
        new.media.put("a.flac", size = 9_000)
        new.index.refresh()
        move()
        assertEquals(emptyList<Set<String>>(), kept(new))
        assertEquals(listOf("a.mp3", "a.ogg"), new.restore.left()?.waiting)
        new.media.put("a.mp3")
        new.index.refresh()
        assertEquals(listOf(setOf("a.flac", "a.mp3")), kept(new))
        new.media.put("a.ogg", size = 700)
        new.index.refresh()
        assertEquals(setOf(setOf("a.flac", "a.mp3"), setOf("a.mp3", "a.ogg")), kept(new).toSet())
    }

    @Test
    fun aPairThatWasKeptHereAlreadyStaysThroughTheUndo() {
        keepPairs()
        val flac = new.media.put("a.flac", size = 9_000)
        val mp3 = new.media.put("a.mp3")
        KeptDuplicates(new.database).keep(listOf(flac, mp3))
        move()
        assertEquals(1, kept(new).size)
        new.restore.undo()
        assertEquals(listOf(setOf("a.flac", "a.mp3")), kept(new))
    }

    @Test
    fun aPairWithAFileThatIsGoneIsNotInTheBackup() {
        val here = old.media.put("a.mp3")
        val gone = old.media.put("a.flac", size = 9_000)
        KeptDuplicates(old.database).keep(listOf(here, gone))
        old.media.rows.removeAll { it.uri == gone }
        assertEquals(emptyList<BackupSong>(), backup().songs)
    }

    @Test
    fun aSongThatCouldBeTwoFilesDoesNotWaitForAThird() {
        decideEverything()
        new.media.put("a.mp3", "Music/A/")
        new.media.put("a.mp3", "Music/B/")
        assertEquals(0, checkNotNull(new.restore.preview(backup())).found)
        move()
        assertEquals(emptyList<String>(), new.restore.left()?.waiting)
    }

    @Test
    fun aFolderThatIsNotHereHoldsJustDoItBackUntilItHasSongs() {
        old.media.put("book.mp3", "Music/Books/")
        LeftOut(old.database).leaveOutFolder("Music/Books/")
        new.store.writeMode = WriteMode.MANUAL
        move()
        assertEquals(WriteMode.MANUAL, new.store.writeMode)
        assertEquals(listOf("Music/Books/"), new.restore.left()?.openFolders)
        assertFalse(new.restore.settleFolders())
        new.media.fails = true
        assertFalse("no answer settles nothing", new.restore.settleFolders())
        new.media.fails = false
        new.media.put("book.mp3", "Music/Books/One/")
        assertTrue(new.restore.settleFolders())
        assertEquals(emptyList<String>(), new.restore.left()?.openFolders)
        assertEquals(WriteMode.AUTOMATIC, new.store.writeMode)
    }

    @Test
    fun theOwnerSaysWhereAnOpenFolderIsNow() {
        old.media.put("book.mp3", "Music/Books/")
        LeftOut(old.database).leaveOutFolder("Music/Books/")
        val book = new.media.put("book.mp3", "Music/Audio/")
        new.index.refresh()
        move()
        assertEquals(WriteMode.MANUAL, new.store.writeMode)
        assertEquals(listOf(book), new.restore.settle("Music/Books/", "Music/Audio/"))
        assertEquals(listOf("Music/Audio/"), LeftOut(new.database).folders())
        assertEquals(WriteMode.AUTOMATIC, new.store.writeMode)
        new.restore.undo()
        assertEquals(emptyList<String>(), LeftOut(new.database).folders())
    }

    @Test
    fun whatWasTakenInInsideTheFolderNamedInsteadIsLeftOutWithIt() {
        old.media.put("book.mp3", "Music/Books/")
        LeftOut(old.database).leaveOutFolder("Music/Books/")
        val inside = new.media.put("x.mp3", "Music/Audio/X/")
        val folders = LeftOut(new.database)
        folders.leaveOutFolder("Music/Audio/")
        folders.settleIn(listOf("Music/Audio/X/"))
        new.index.refresh()
        val before = folders.choices()
        move()
        assertEquals(listOf(inside), new.restore.settle("Music/Books/", "Music/Audio/"))
        assertEquals(FolderChoices(setOf("Music/Audio/")), folders.choices())
        new.restore.undo()
        assertEquals(before, folders.choices())
    }

    @Test
    fun aFolderTakenInKeepsItsSongsAndTheUndoTakesItBack() {
        LeftOut(old.database).leaveOutFolder("Music/")
        LeftOut(old.database).settleIn(listOf("Music/Albums/"))
        val album = new.media.put("a.mp3", "Music/Albums/")
        val other = new.media.put("b.mp3", "Music/")
        new.index.refresh()
        assertEquals(
            listOf("Music/Albums/"),
            checkNotNull(new.restore.preview(backup())).foldersIn,
        )
        val restored = new.restore.restore(HEAD, backup())
        assertEquals(listOf(other), restored?.gone)
        assertEquals(listOf(album), new.queue.all().map { it.uri })
        assertEquals(listOf("Music/Albums/"), LeftOut(new.database).taken())
        new.restore.undo()
        assertEquals(FolderChoices(), LeftOut(new.database).choices())
    }

    @Test
    fun aBackupTakesInNothingThatIsLeftOutHereAndLeavesOutWhatIsTakenInHere() {
        LeftOut(old.database).leaveOutFolder("Music/")
        LeftOut(old.database).settleIn(listOf("Music/Albums/"))
        LeftOut(new.database).leaveOutFolder("Music/")
        LeftOut(new.database).settleIn(listOf("Music/Mine/"))
        val mine = new.media.put("m.mp3", "Music/Mine/")
        new.index.refresh()
        val before = LeftOut(new.database).choices()
        assertEquals(emptyList<String>(), new.restore.preview(backup())?.foldersIn)
        assertEquals(listOf(mine), new.restore.restore(HEAD, backup())?.gone)
        assertEquals(FolderChoices(setOf("Music/")), LeftOut(new.database).choices())
        new.restore.undo()
        assertEquals(before, LeftOut(new.database).choices())
    }

    @Test
    fun anOpenFolderThatIsGoneStaysLeftOut() {
        LeftOut(old.database).leaveOutFolder("Music/Books/")
        LeftOut(old.database).leaveOutFolder("Music/More/")
        move()
        new.restore.settle("Music/Books/", null)
        assertEquals("one is still open", WriteMode.MANUAL, new.store.writeMode)
        LeftOut(new.database).takeInFolder("Music/More/")
        new.restore.settleFolders()
        assertEquals("taken back in by the owner", WriteMode.AUTOMATIC, new.store.writeMode)
        assertEquals(listOf("Music/Books/"), LeftOut(new.database).folders())
    }

    @Test
    fun aModeTheOwnerTapsMeanwhileStands() {
        LeftOut(old.database).leaveOutFolder("Music/Books/")
        move()
        new.store.writeMode = WriteMode.MANUAL
        new.restore.settle("Music/Books/", null)
        assertEquals(WriteMode.MANUAL, new.store.writeMode)
    }

    @Test
    fun thePreviewSaysWhatWouldHappenAndChangesNothing() {
        decideEverything()
        old.media.put("book.mp3", "Music/Books/")
        for (folder in listOf("Music/Books/", "Music/Gone/")) {
            LeftOut(old.database).leaveOutFolder(folder)
        }
        val song = old.media.put("d.mp3", size = 4)
        LeftOut(old.database).leaveOutSong(LeftOutSong(song, "D", null))
        old.keys.connected("abc")
        val content = backup().let { it.copy(settings = it.settings + ("sleep_timer" to "1")) }
        new.media.put("a.mp3")
        new.media.put("x.mp3", "Music/Books/", size = 3)
        val before = new.settings.read()
        assertEquals(
            RestorePreview(
                mapOf("Music/Books/" to true, "Music/Gone/" to false),
                leftOutSongs = 1,
                leftOutFound = 0,
                found = 1,
                notFound = 1,
                unknownSettings = 1,
                mode = WriteMode.AUTOMATIC,
                connected = true,
                withKey = false,
            ),
            new.restore.preview(content),
        )
        assertEquals(before, new.settings.read())
        assertEquals(emptyList<String>(), LeftOut(new.database).folders())
        assertNull(new.restore.left())
    }

    @Test
    fun withoutAnAnswerAboutTheSongsNothingIsSavedOrRestored() {
        decideEverything()
        old.store.checkLyrics = true
        val content = backup()
        for (phone in listOf(old, new)) phone.media.permitted = false
        assertNull(old.restore.contents(false))
        assertNull(new.restore.preview(content))
        assertNull(new.restore.restore(HEAD, content))
        assertFalse(new.store.checkLyrics)
        assertNull(new.restore.left())
    }

    @Test
    fun theUndoTakesBackWhatTheRestoreDid() {
        decideEverything()
        old.store.checkLyrics = true
        LeftOut(old.database).leaveOutFolder("Music/Books/")
        val here = new.media.put("a.mp3")
        new.media.put("book.mp3", "Music/Books/")
        new.index.refresh()
        new.identify(here, "Earlier")
        Declined(new.database).decline(here, SuggestionItem.ALBUM, "LP", "EP")
        val settings = new.settings.read()
        move()
        new.queue.markDone(checkNotNull(new.media.song(here)))
        new.restore.undo()
        assertEquals(settings, new.settings.read())
        assertEquals(emptyList<String>(), LeftOut(new.database).folders())
        assertEquals(Recalled.Found(identityOf("Earlier")), new.identity(here))
        assertEquals(CoverRecalled.New, new.cover(here))
        assertNull(new.tempo(here).owners)
        val no = DeclinedNo(here, SuggestionItem.ALBUM, "EP", "LP")
        assertEquals(listOf(no), Declined(new.database).all())
        assertEquals("the song is looked at again", QueueState.QUEUED, new.state(here))
        assertNull("no turn puts it back", new.words.of(here))
        assertNull("the undo is not offered twice", new.restore.left())
        new.index.refresh()
        assertEquals("the folder's song is back", 2, new.queue.all().size)
    }

    @Test
    fun theUndoLeavesWhatChangedSince() {
        decideEverything()
        old.store.checkLyrics = true
        old.store.newsWanted = false
        LeftOut(old.database).leaveOutFolder("Music/Books/")
        val here = new.media.put("a.mp3")
        new.media.put("book.mp3", "Music/Books/")
        move()
        new.store.checkLyrics = false
        new.store.checkLyrics = true
        new.store.newsWanted = true
        LeftOut(new.database).takeInFolder("Music/Books/")
        LeftOut(new.database).leaveOutFolder("Music/Mine/")
        new.identify(here, "Later")
        TempoMemory(new.database).rememberOwners(here, new.media.stamp(here), 91u)
        // The owner chose another cover: the file is another one, and the mark went along.
        val before = new.media.stamp(here)
        new.media.put("a.mp3", size = 1_234, uri = here)
        val after = new.media.stamp(here)
        IdentityMemory(new.database).follow(here, before, after)
        CoverMemory(new.database).follow(here, before, after)
        TempoMemory(new.database).follow(here, before, after)
        Declined(new.database).forget(here)
        new.restore.undo()
        assertTrue(new.store.newsWanted)
        assertEquals(listOf("Music/Mine/"), LeftOut(new.database).folders())
        assertEquals(Recalled.Found(identityOf("Later")), new.identity(here))
        assertEquals(CoverRecalled.KeptByOwner, new.cover(here))
        assertEquals(91u, new.tempo(here).owners)
        assertEquals(emptyList<DeclinedNo>(), Declined(new.database).all())
    }

    @Test
    fun aSettingTheOwnerTurnedAfterTheRestoreStaysThroughTheUndo() {
        old.store.grouping = Grouping.MONTH
        old.store.coverQuality = CoverQuality.HUGE
        val quality = new.store.coverQuality
        move()
        // Three values: what was before, what was restored, and what the owner chose since.
        new.store.grouping = Grouping.DAY
        new.restore.undo()
        assertEquals(Grouping.DAY, new.store.grouping)
        assertEquals(quality, new.store.coverQuality)
    }

    @Test
    fun theUndoOfAHeldModeBringsTheOneBefore() {
        LeftOut(old.database).leaveOutFolder("Music/Books/")
        for (mode in WriteMode.entries) {
            new.store.writeMode = mode
            move()
            new.restore.undo()
            assertEquals(mode, new.store.writeMode)
            assertFalse(new.store.modeHeld)
        }
    }

    @Test
    fun aMeasuredTempoStaysWhenTheOwnersIsTakenBack() {
        decideEverything()
        val here = new.media.put("a.mp3")
        TempoMemory(new.database).remember(here, new.media.stamp(here), Heard.Measured(180.0))
        move()
        new.restore.undo()
        assertEquals(Heard.Measured(180.0), new.tempo(here).heard)
        assertNull(new.tempo(here).owners)
    }

    @Test
    fun theKeyComesOnlyWhenItWasSavedAndThePhoneHasNone() {
        old.keys.connected("old-key")
        move()
        assertNull(new.keys.userKey)
        assertEquals("the page says it is missing", true, new.restore.left()?.connect)
        move(withKey = true)
        assertEquals("old-key", new.keys.userKey)
        assertEquals(false, new.restore.left()?.connect)
        new.restore.undo()
        assertNull(new.keys.userKey)
        new.keys.connected("mine")
        move(withKey = true)
        assertEquals("mine", new.keys.userKey)
        new.restore.undo()
        assertEquals("mine", new.keys.userKey)
    }

    @Test
    fun theKeyGivesSongsNotFoundANewChance() {
        old.keys.connected("old-key")
        val here = new.media.put("b.mp3")
        IdentityMemory(new.database)
            .remember(here, new.media.stamp(here), Recalled.NotFound(3u, 20_000))
        move(withKey = true)
        assertEquals(Recalled.New, new.identity(here))
    }

    @Test
    fun aFileTheAppWroteMeanwhileKeepsWhatWasRestored() {
        decideEverything()
        val here = new.media.put("a.mp3")
        new.index.refresh()
        val content = backup()
        val before = new.media.stamp(here)
        new.media.meanwhile = { new.media.put("a.mp3", size = 1_100, uri = here) }
        new.restore.restore(HEAD, content)
        assertFalse(before == new.media.stamp(here))
        assertEquals(Recalled.Found(identityOf("A")), new.identity(here))
        assertEquals(CoverRecalled.KeptByOwner, new.cover(here))
        assertEquals(new.media.stamp(here), new.words.of(here)?.stamp)
    }

    @Test
    fun settingsADyingProcessLeftAreAppliedAtTheNextStart() {
        val steps = RestoreSteps(new.database)
        steps.add(RestoreStep(StepKind.PENDING, ""))
        steps.add(RestoreStep(StepKind.SETTING, "check_lyrics", "false", "true"))
        steps.add(RestoreStep(StepKind.SETTING, "write_mode", "manual", "automatic"))
        steps.add(RestoreStep(StepKind.OPEN_FOLDER, "Music/Books/"))
        LeftOut(new.database).leaveOutFolder("Music/Books/")
        new.restore.applySettings()
        assertTrue(new.store.checkLyrics)
        assertTrue(new.store.modeHeld)
        new.store.checkLyrics = false
        new.restore.applySettings()
        assertFalse("only once", new.store.checkLyrics)
    }

    @Test
    fun aRestoreThatNeverBeganHoldsNothingBack() {
        new.store.holdMode()
        new.restore.applySettings()
        assertEquals(WriteMode.AUTOMATIC, new.store.writeMode)
    }

    @Test
    fun anotherRestoreTakesThePlaceOfTheLast() {
        decideEverything()
        move()
        val other = BackupContent(settings = mapOf("news" to "false"))
        assertNotNull(new.restore.restore(BackupHead("13.0", 5), other))
        assertEquals(
            RestoreLeft(BackupHead("13.0", 5), emptyList(), emptyList(), false),
            new.restore.left(),
        )
        new.restore.undo()
        assertTrue(new.store.newsWanted)
    }
}
