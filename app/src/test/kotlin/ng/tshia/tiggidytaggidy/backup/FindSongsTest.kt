package ng.tshia.tiggidytaggidy.backup

import android.net.Uri
import ng.tshia.tiggidytaggidy.library.FileStamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Which file of the phone a song of a backup is (SPEC-backup 9). */
@RunWith(RobolectricTestRunner::class)
class FindSongsTest {
    private var files = 0

    private fun file(
        name: String,
        folder: String = "Music/",
        size: Long = 1_000,
        durationMs: Long = 180_000,
    ) =
        PhoneFile(
            Uri.parse("content://media/primary/audio/media/${++files}"),
            folder,
            name,
            durationMs,
            FileStamp(size, 1, 1),
        )

    @Test
    fun aSongIsFoundByNameAndSizeInAnyFolder() {
        val song = backupSong("a.mp3", "Music/Old/")
        val here = file("a.mp3", "Download/")
        val found = findSongs(listOf(song), listOf(file("b.mp3", size = 2_000), here))
        assertEquals(FoundSongs(mapOf(song to here), emptySet()), found)
    }

    @Test
    fun aSongWrittenSinceIsFoundByItsPlace() {
        val song = backupSong("a.mp3", size = 1_000)
        val here = file("a.mp3", size = 9_000, durationMs = 180_900)
        assertEquals(mapOf(song to here), findSongs(listOf(song), listOf(here)).found)
        val elsewhere = file("a.mp3", "Download/", size = 9_000)
        val nothing = FoundSongs(emptyMap(), emptySet())
        assertEquals(nothing, findSongs(listOf(song), listOf(elsewhere)))
    }

    @Test
    fun aSongRenamedIsFoundBySizeAndExactLength() {
        val song = backupSong("a.mp3")
        val here = file("01 A.mp3", "Music/A/")
        assertEquals(mapOf(song to here), findSongs(listOf(song), listOf(here)).found)
        val almost = file("01 A.mp3", durationMs = 180_001)
        assertTrue(findSongs(listOf(song), listOf(almost)).found.isEmpty())
    }

    @Test
    fun anotherLengthIsAnotherSong() {
        val song = backupSong("a.mp3", durationMs = 180_000)
        val other = file("a.mp3", durationMs = 181_001)
        assertEquals(FoundSongs(emptyMap(), emptySet()), findSongs(listOf(song), listOf(other)))
        val near = file("a.mp3", durationMs = 181_000)
        assertEquals(mapOf(song to near), findSongs(listOf(song), listOf(near)).found)
    }

    @Test
    fun theSameFileInTwoFoldersGoesByTheFolder() {
        val songs = listOf(backupSong("a.mp3", "Music/A/"), backupSong("a.mp3", "Music/B/"))
        val b = file("a.mp3", "Music/B/")
        val a = file("a.mp3", "Music/A/")
        assertEquals(mapOf(songs[0] to a, songs[1] to b), findSongs(songs, listOf(b, a)).found)
    }

    @Test
    fun whatCouldBeTwoFilesIsUnclearAndNoneIsTaken() {
        val song = backupSong("a.mp3", "Music/Gone/")
        val two = listOf(file("a.mp3", "Music/A/"), file("a.mp3", "Music/B/"))
        assertEquals(FoundSongs(emptyMap(), setOf(song)), findSongs(listOf(song), two))
    }

    @Test
    fun twoSongsThatCouldBeOneFileAreBothUnclear() {
        val songs = listOf(backupSong("a.mp3", "Music/A/"), backupSong("a.mp3", "Music/B/"))
        val found = findSongs(songs, listOf(file("a.mp3", "Music/C/")))
        assertEquals(FoundSongs(emptyMap(), songs.toSet()), found)
    }

    @Test
    fun aSurerWayGoesFirstAndItsFileIsNotFoundAgain() {
        val renamed = backupSong("old.mp3")
        val same = backupSong("a.mp3")
        val here = file("a.mp3")
        val found = findSongs(listOf(renamed, same), listOf(here))
        assertEquals(FoundSongs(mapOf(same to here), emptySet()), found)
    }

    @Test
    fun onlyWhatTheAppLooksAtCountsAndNoAnswerIsNotNoSongs() {
        val phone = Phone(RuntimeEnvironment.getApplication())
        assertEquals(emptyList<PhoneFile>(), phoneFiles(phone.media))
        val uri = phone.media.put("a.mp3")
        phone.media.put("ring.mp3", "Ringtones/")
        phone.media.put("coming.mp3", pending = true)
        assertEquals(listOf(uri), phoneFiles(phone.media)?.map { it.uri })
        phone.media.permitted = false
        assertNull(phoneFiles(phone.media))
        phone.media.permitted = true
        phone.media.fails = true
        assertNull(phoneFiles(phone.media))
        phone.database.close()
    }
}
