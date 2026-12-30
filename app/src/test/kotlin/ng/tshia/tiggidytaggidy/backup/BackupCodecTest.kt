package ng.tshia.tiggidytaggidy.backup

import ng.tshia.tiggidytaggidy.library.SuggestionItem
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The backup's file: written, read, and everything it can be instead (SPEC-backup 4 to 8). */
@RunWith(RobolectricTestRunner::class)
class BackupCodecTest {
    private val full =
        BackupContent(
            settings = mapOf("bar_year" to "false", "write_mode" to "automatic"),
            folders = listOf("Music/Books/", "Download/Mixes 50%_/"),
            songs =
                listOf(
                    backupSong("a \"quoted\" ü.mp3").copy(identity = identityJson("Ä")),
                    backupSong("b.flac", "Download/")
                        .copy(leftOut = true, title = "B", artist = null),
                    backupSong("c.opus")
                        .copy(
                            ownCover = true,
                            tempo = 128u,
                            noes =
                                listOf(
                                    BackupNo(SuggestionItem.ALBUM, "LP", "Single"),
                                    BackupNo(SuggestionItem.NAME, null, "[null,\"X\"]"),
                                ),
                        ),
                ),
            connected = true,
            foldersIn = listOf("Music/Books/Songs/"),
        )
    private val password = "correct horse".toCharArray()

    private fun changed(bytes: ByteArray, change: JSONObject.() -> Unit): ByteArray =
        JSONObject(String(bytes)).apply(change).toString().toByteArray()

    /** [bytes] with [change] made to the contents and a checksum that fits them again. */
    private fun recounted(bytes: ByteArray, change: JSONObject.() -> Unit): ByteArray =
        changed(bytes) {
            val content = JSONObject(getString("content")).apply(change).toString()
            put("content", content).put("sha256", BackupCodec.sha256(content))
        }

    private fun file(name: String): ByteArray =
        checkNotNull(javaClass.getResourceAsStream("/backup/$name")).use { it.readBytes() }

    @Test
    fun whatIsWrittenIsReadAgain() {
        val opened = BackupCodec.read(BackupCodec.write(full, HEAD))
        assertEquals(OpenedBackup.Read(HEAD, full), opened)
    }

    @Test
    fun thePairsOfASongAreReadAgain() {
        val songs = listOf(backupSong("a.mp3").copy(pairs = listOf(0, 1)), backupSong("b.mp3"))
        val content = full.copy(songs = songs)
        val opened = BackupCodec.read(BackupCodec.write(content, HEAD))
        assertEquals(OpenedBackup.Read(HEAD, content), opened)
    }

    @Test
    fun withAPasswordNothingOfTheContentsCanBeReadInTheFile() {
        val secret = full.copy(key = "abcDEF1234")
        val bytes = BackupCodec.write(secret, HEAD, password)
        for (part in listOf("abcDEF1234", "Books", "quoted", "write_mode", "correct horse")) {
            assertFalse(part, part in String(bytes))
        }
        val locked = BackupCodec.read(bytes) as OpenedBackup.Locked
        assertEquals(HEAD, locked.head)
        assertNull(BackupCodec.unlock(locked, "correct hors".toCharArray()))
        assertNull(BackupCodec.unlock(locked, charArrayOf()))
        assertEquals(OpenedBackup.Read(HEAD, secret), BackupCodec.unlock(locked, password))
    }

    @Test
    fun twoBackupsWithTheSamePasswordHaveNothingInCommon() {
        val (one, other) =
            List(2) {
                JSONObject(String(BackupCodec.write(full, HEAD, password)))
                    .getJSONObject("encryption")
            }
        assertFalse(one.getString("salt") == other.getString("salt"))
        assertFalse(one.getString("iv") == other.getString("iv"))
    }

    @Test
    fun theKeyIsNeverWrittenWithoutAPasswordNorPrinted() {
        val secret = full.copy(key = "abcDEF1234")
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.write(secret, HEAD) }
        assertFalse("abcDEF1234" in secret.toString())
    }

    @Test
    fun aFileOfAnotherKindIsNoBackup() {
        val others =
            listOf(
                "",
                "null",
                "[]",
                "{}",
                "a song's words",
                "{\"app\":\"another\"}",
                "{\"format\":1}",
            )
        for (other in others) {
            assertEquals(other, OpenedBackup.NotABackup, BackupCodec.read(other.toByteArray()))
        }
        assertEquals(OpenedBackup.NotABackup, BackupCodec.read(ByteArray(1_000) { -1 }))
        val large = ByteArray(BackupCodec.MAX_BYTES + 1) { ' '.code.toByte() }
        BackupCodec.write(full, HEAD).copyInto(large)
        assertEquals(OpenedBackup.NotABackup, BackupCodec.read(large))
    }

    @Test
    fun aBackupCutOffOrChangedIsDamaged() {
        val bytes = BackupCodec.write(full, HEAD)
        val damaged =
            mapOf(
                "cut off" to bytes.copyOf(bytes.size / 2),
                "another folder" to String(bytes).replace("Books", "Rocks").toByteArray(),
                "no checksum" to changed(bytes) { remove("sha256") },
                "no contents" to changed(bytes) { remove("content") },
                "no version" to changed(bytes) { remove("version") },
                "a version that is none" to changed(bytes) { put("version", "twelve") },
                "a version without its minor number" to changed(bytes) { put("version", 12) },
                "no time" to changed(bytes) { remove("created") },
                "settings that are a list" to recounted(bytes) { put("settings", full.folders) },
                "no songs" to recounted(bytes) { remove("songs") },
                "a song without its size" to
                    recounted(bytes) { getJSONArray("songs").getJSONObject(0).remove("size") },
            )
        for ((what, file) in damaged) {
            assertEquals(what, OpenedBackup.Damaged, BackupCodec.read(file))
        }
    }

    @Test
    fun anEncryptedBackupThatWasChangedIsDamagedAndNoWrongPassword() {
        val bytes = BackupCodec.write(full, HEAD, password)
        fun encryption(name: String, value: Any) =
            changed(bytes) { getJSONObject("encryption").put(name, value) }
        val damaged =
            mapOf(
                "a cipher that is another" to changed(bytes) { put("content", "AAAA") },
                "a salt that is no Base64" to encryption("salt", "?"),
                "rounds that open at once" to encryption("iterations", 1),
                "rounds that never end" to encryption("iterations", 2_000_000_000),
                "no way to open it" to changed(bytes) { put("encryption", JSONObject()) },
            )
        for ((what, file) in damaged) {
            assertEquals(what, OpenedBackup.Damaged, BackupCodec.read(file))
        }
    }

    @Test
    fun aLaterFormatIsNewerWhateverElseIsInIt() {
        val bytes = BackupCodec.write(full, HEAD)
        val later = changed(bytes) { put("format", 2).put("version", "31.0").remove("sha256") }
        assertEquals(OpenedBackup.Newer("31.0"), BackupCodec.read(later))
    }

    @Test
    fun whatALaterReleaseAddsToTheFormatIsLeftOut() {
        val bytes = BackupCodec.write(full, HEAD)
        val later =
            recounted(bytes) {
                put("playlists", JSONObject())
                getJSONArray("songs").getJSONObject(2).put("stars", 5).getJSONArray("noes").apply {
                    put(JSONObject().put("item", "STARS").put("value", "5").put("said", ""))
                }
            }
        assertEquals(OpenedBackup.Read(HEAD, full), BackupCodec.read(later))
    }

    @Test
    fun whatNoBackupOfTheAppCanSayIsNotBelieved() {
        val bytes = BackupCodec.write(full, HEAD)
        val forged =
            recounted(bytes) {
                for (path in listOf("Music", "/", "Ringtones/", "Music/../DCIM/", "")) {
                    getJSONArray("folders").put(path)
                }
                getJSONArray("songs").getJSONObject(0).put("identity", "{}").put("tempo", 1_000)
            }
        val content = (BackupCodec.read(forged) as OpenedBackup.Read).content
        assertEquals(full.folders, content.folders)
        assertNull(content.songs[0].identity)
        assertNull(content.songs[0].tempo)
    }

    /**
     * The two files were written by release 12 once; they are never written again. Release 12 knew
     * no folders taken in, so they name none.
     */
    @Test
    fun aBackupOfTheFirstFormatStaysReadable() {
        val first = full.copy(foldersIn = emptyList())
        val open = BackupCodec.read(file("format-1.json"))
        assertEquals(OpenedBackup.Read(HEAD, first), open)
        val locked = BackupCodec.read(file("format-1-locked.json")) as OpenedBackup.Locked
        val content = first.copy(key = "not-a-real-key")
        assertEquals(OpenedBackup.Read(HEAD, content), BackupCodec.unlock(locked, password))
    }

    @Test
    fun onlyTheStateOfASongThatIsKnownIsInItsText() {
        val text = BackupCodec.songJson(backupSong("a.mp3")).toString()
        for (name in
            listOf("title", "left_out", "identity", "own_cover", "tempo", "noes", "pairs")) {
            assertFalse(name, "\"$name\"" in text)
        }
        assertTrue("\"duration\":180000" in text)
    }
}
