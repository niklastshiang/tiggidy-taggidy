package ng.tshia.tiggidytaggidy.models

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private fun sha(bytes: ByteArray) =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** A source over byte arrays that honours ranges unless told not to, and can break a stream. */
private class FakeSource(
    private val data: Map<String, ByteArray>,
    private val ignoreRange: Boolean = false,
    private val breakAfter: Int? = null,
    private val reportedLength: Long? = null,
    private val connectError: String? = null,
) : ModelSource {
    val calls = mutableListOf<Pair<String, Long>>()
    private var broken = false

    override fun open(url: String, fromByte: Long): Download {
        calls += url to fromByte
        connectError?.let { throw IOException(it) }
        val bytes = data.getValue(url.substringAfterLast('/'))
        val from = if (ignoreRange) 0 else fromByte.toInt()
        val status = if (from > 0) 206 else 200
        var body: InputStream = ByteArrayInputStream(bytes, from, bytes.size - from)
        val limit = breakAfter
        if (limit != null && !broken) {
            broken = true
            body = BreakingStream(body, limit)
        }
        return Download(body, status, reportedLength)
    }
}

private class BreakingStream(private val inner: InputStream, private var left: Int) :
    InputStream() {
    override fun read(): Int = throw UnsupportedOperationException()

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (left == 0) throw IOException("connection reset")
        val n = inner.read(b, off, minOf(len, left))
        if (n > 0) left -= n
        return n
    }
}

/** [size] zero bytes, made as they are read. */
private class ZeroStream(private var left: Long) : InputStream() {
    override fun read(): Int = throw UnsupportedOperationException()

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (left == 0L) return -1
        val n = minOf(len.toLong(), left).toInt()
        b.fill(0, off, off + n)
        left -= n
        return n
    }
}

@RunWith(RobolectricTestRunner::class)
class ModelStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("models-test", Context.MODE_PRIVATE)
    private lateinit var dir: File

    private val big = ByteArray(200_000) { (it * 7).toByte() }
    private val small = "hello vocab".toByteArray()
    private val manifest =
        Manifest(
            "https://example.test/base",
            listOf(
                ModelFile("big.onnx", big.size.toLong(), sha(big)),
                ModelFile("small.json", small.size.toLong(), sha(small)),
            ),
        )
    private val data = mapOf("big.onnx" to big, "small.json" to small)

    @Before
    fun setUp() {
        prefs.edit().clear().commit()
        dir = Files.createTempDirectory("models").toFile()
    }

    private fun writePart(bytes: ByteArray) {
        dir.mkdirs()
        File(dir, "big.onnx.part").writeBytes(bytes)
    }

    private fun store() = ModelStore(dir, prefs, manifest)

    @Test
    fun pinnedManifestIsExactlyTheSpecifiedOne() {
        val m = Manifest.PINNED
        val base =
            "https://huggingface.co/Mes51/potlyrics-align/resolve/" +
                "c30e0817def29f3689809105a268ead3450a17d9"
        assertEquals(
            listOf(
                Triple(
                    "mms.onnx",
                    356188094L,
                    "63937a0ba6b7bd1e3145b4b13696491a08855ec8f67b61465a22a8866aaa2421",
                ),
                Triple(
                    "mms_vocab.json",
                    179L,
                    "237adeefdbf28ffa58e144642b9393cc6db4bb770839a46611b852e19c43d1fa",
                ),
                Triple(
                    "htd_16k.onnx",
                    26146702L,
                    "1a91f51a11743ad07ff2bc1ac1326b1d9a55e624e131f796776b224faf335f49",
                ),
            ),
            m.files.map { Triple(it.name, it.size, it.sha256) },
        )
        assertEquals(
            listOf(
                "$base/mms.onnx",
                "$base/mms_vocab.json",
                "https://github.com/niklastshiang/models/releases/download/lyrics-2/htd_16k.onnx",
            ),
            m.files.map { m.url(it) },
        )
        assertEquals(382_334_975L, m.totalSize)
        assertEquals(356188094L + 179L + 26146702L, m.totalSize)
    }

    @Test
    fun withoutConsentNothingIsDone() {
        val source = FakeSource(data)
        assertFalse(store().hasConsent)
        assertEquals(DownloadResult.NoConsent, store().download(source))
        assertTrue(source.calls.isEmpty())
        assertEquals(0, dir.list()?.size ?: 0)
        assertTrue(store().state().values.all { it == FileState.Missing })
    }

    @Test
    fun consentIsPersisted() {
        store().consent()
        assertTrue(store().hasConsent)
    }

    @Test
    fun fullDownloadEndsReady() {
        val s = store()
        s.consent()
        val source = FakeSource(data)
        val result = s.download(source) as DownloadResult.Finished
        assertTrue(result.allReady)
        assertEquals(
            listOf(
                "https://example.test/base/big.onnx" to 0L,
                "https://example.test/base/small.json" to 0L,
            ),
            source.calls,
        )
        assertEquals(
            mapOf("big.onnx" to FileState.Ready, "small.json" to FileState.Ready),
            s.state(),
        )
        assertTrue(big.contentEquals(s.readyPath("big.onnx")!!.readBytes()))
        assertFalse(File(dir, "big.onnx.part").exists())
    }

    @Test
    fun readyFilesAreSkippedOnTheNextRun() {
        val s = store()
        s.consent()
        s.download(FakeSource(data))
        val again = FakeSource(data)
        assertTrue((s.download(again) as DownloadResult.Finished).allReady)
        assertTrue(again.calls.isEmpty())
    }

    @Test
    fun readyPathOnlyWhenReady() {
        val s = store()
        assertNull(s.readyPath("big.onnx"))
        assertNull(s.readyPath("unknown"))
        writePart(big.copyOf(10))
        assertNull(s.readyPath("big.onnx"))
    }

    @Test
    fun aStopRequestedByTheProgressCallbackKeepsThePartAndRecordsNoFailure() {
        val s = store()
        s.consent()
        var calls = 0
        assertThrows(DownloadStopped::class.java) {
            s.download(FakeSource(data)) { _, _ -> if (++calls == 3) throw DownloadStopped() }
        }
        val state = s.state().getValue("big.onnx")
        assertTrue("$state", state is FileState.Partial && state.bytes > 0)
        assertTrue((s.download(FakeSource(data)) as DownloadResult.Finished).allReady)
    }

    @Test
    fun onlyAWrongFileIsAPermanentFailure() {
        assertTrue(FileState.Failed(HASH_MISMATCH).permanent)
        assertTrue(FileState.Failed(TOO_LARGE).permanent)
        assertFalse(FileState.Failed("HTTP 503").permanent)
        assertFalse(FileState.Failed("incomplete").permanent)
    }

    @Test
    fun interruptedStreamResumesFromTheBytesOnDisk() {
        val s = store()
        s.consent()
        val first = FakeSource(data, breakAfter = 70_000)
        val result = s.download(first) as DownloadResult.Finished
        assertEquals(FileState.Failed("connection reset"), result.files["big.onnx"])
        assertEquals(FileState.Ready, result.files["small.json"])
        assertEquals(70_000L, File(dir, "big.onnx.part").length())

        val second = FakeSource(data)
        val resumed = s.download(second) as DownloadResult.Finished
        assertTrue(resumed.allReady)
        assertEquals("https://example.test/base/big.onnx" to 70_000L, second.calls.single())
        assertTrue(big.contentEquals(s.readyPath("big.onnx")!!.readBytes()))
    }

    @Test
    fun partFileShowsAsPartialAfterARestartWithoutFailure() {
        writePart(big.copyOf(1234))
        assertEquals(FileState.Partial(1234), store().state()["big.onnx"])
    }

    @Test
    fun stateSurvivesARestart() {
        val s = store()
        s.consent()
        s.download(FakeSource(data, breakAfter = 5_000))
        val before = s.state()
        val after = ModelStore(dir, context.getSharedPreferences("models-test", 0), manifest)
        assertEquals(before, after.state())
        assertTrue(after.hasConsent)
        assertEquals(FileState.Failed("connection reset"), after.state()["big.onnx"])
        assertEquals(FileState.Ready, after.state()["small.json"])
    }

    @Test
    fun serverAnswering200ToARangeRequestRestartsCleanly() {
        val s = store()
        s.consent()
        writePart(ByteArray(5_000) { 9 })
        val source = FakeSource(data, ignoreRange = true)
        assertTrue((s.download(source) as DownloadResult.Finished).allReady)
        assertEquals("https://example.test/base/big.onnx" to 5_000L, source.calls.first())
        assertTrue(big.contentEquals(s.readyPath("big.onnx")!!.readBytes()))
    }

    @Test
    fun hashMismatchDeletesAndReports() {
        val s = store()
        s.consent()
        val corrupt = big.copyOf().also { it[10] = (it[10] + 1).toByte() }
        val result =
            s.download(FakeSource(mapOf("big.onnx" to corrupt, "small.json" to small)))
                as DownloadResult.Finished
        assertEquals(FileState.Failed("hash mismatch"), result.files["big.onnx"])
        assertFalse(result.allReady)
        assertFalse(File(dir, "big.onnx.part").exists())
        assertFalse(File(dir, "big.onnx").exists())
        assertNull(s.readyPath("big.onnx"))
    }

    @Test
    fun retryAfterAFailureClearsIt() {
        val s = store()
        s.consent()
        val corrupt = big.copyOf().also { it[0] = (it[0] + 1).toByte() }
        s.download(FakeSource(mapOf("big.onnx" to corrupt, "small.json" to small)))
        assertTrue((s.download(FakeSource(data)) as DownloadResult.Finished).allReady)
    }

    @Test
    fun oversizeAbortsAndDeletes() {
        val s = store()
        s.consent()
        val long = big + ByteArray(100)
        val result =
            s.download(FakeSource(mapOf("big.onnx" to long, "small.json" to small)))
                as DownloadResult.Finished
        assertEquals(FileState.Failed("too large"), result.files["big.onnx"])
        assertFalse(File(dir, "big.onnx.part").exists())
    }

    @Test
    fun announcedLengthAboveTheManifestAbortsBeforeReading() {
        val s = store()
        s.consent()
        val result =
            s.download(FakeSource(data, reportedLength = big.size + 1L)) as DownloadResult.Finished
        assertEquals(FileState.Failed("too large"), result.files["big.onnx"])
        assertFalse(File(dir, "big.onnx.part").exists())
    }

    @Test
    fun shortStreamKeepsThePartAsIncomplete() {
        val s = store()
        s.consent()
        val short = big.copyOf(1_000)
        val result =
            s.download(FakeSource(mapOf("big.onnx" to short, "small.json" to small)))
                as DownloadResult.Finished
        assertEquals(FileState.Failed("incomplete"), result.files["big.onnx"])
        assertEquals(1_000L, File(dir, "big.onnx.part").length())
    }

    @Test
    fun connectErrorKeepsThePartAndReportsTheMessage() {
        val s = store()
        s.consent()
        writePart(big.copyOf(300))
        val result =
            s.download(FakeSource(data, connectError = "no route")) as DownloadResult.Finished
        assertEquals(FileState.Failed("no route"), result.files["big.onnx"])
        assertEquals(300L, File(dir, "big.onnx.part").length())
    }

    @Test
    fun anErrorStatusKeepsThePartAndReportsTheStatus() {
        val s = store()
        s.consent()
        writePart(big.copyOf(300))
        val errorPage = ModelSource { _, _ ->
            Download("Service Unavailable".byteInputStream(), 503)
        }
        val result = s.download(errorPage) as DownloadResult.Finished
        assertEquals(FileState.Failed("HTTP 503"), result.files["big.onnx"])
        assertTrue(big.copyOf(300).contentEquals(File(dir, "big.onnx.part").readBytes()))
    }

    @Test
    fun completePartFromACrashIsVerifiedWithoutANewRequest() {
        val s = store()
        s.consent()
        writePart(big)
        val source = FakeSource(data)
        assertTrue((s.download(source) as DownloadResult.Finished).allReady)
        assertEquals(listOf("https://example.test/base/small.json" to 0L), source.calls)
    }

    @Test
    fun partFileBiggerThanTheManifestIsDiscarded() {
        val s = store()
        s.consent()
        writePart(big + ByteArray(5))
        val source = FakeSource(data)
        assertTrue((s.download(source) as DownloadResult.Finished).allReady)
        assertEquals("https://example.test/base/big.onnx" to 0L, source.calls.first())
    }

    @Test
    fun progressIsMeasuredFromWhatWasWrittenAndAddsUp() {
        val s = store()
        s.consent()
        val seen = mutableListOf<Pair<Long, Long>>()
        s.download(FakeSource(data)) { done, total -> seen += done to total }
        val total = big.size + small.size.toLong()
        assertTrue(seen.all { it.second == total })
        assertEquals(total, seen.last().first)
        assertEquals(seen.map { it.first }.sorted(), seen.map { it.first })
        assertEquals(0L, seen.first().first)
    }

    @Test
    fun progressOfAResumeStartsAtTheBytesOnDisk() {
        val s = store()
        s.consent()
        s.download(FakeSource(data, breakAfter = 60_000))
        val seen = mutableListOf<Long>()
        s.download(FakeSource(data)) { done, _ -> seen += done }
        assertEquals(60_000L, seen.first())
        assertEquals(big.size + small.size.toLong(), seen.last())
    }

    @Test
    fun deleteRemovesEverythingAndTakesTheConsentBack() {
        val s = store()
        s.consent()
        s.download(FakeSource(data, breakAfter = 3_000))
        s.delete()
        assertEquals(0, dir.list()!!.size)
        assertTrue(s.state().values.all { it == FileState.Missing })
        assertFalse(s.hasConsent)
        assertNull(s.readyPath("small.json"))
    }

    private val other = "another group's file".toByteArray()
    private val otherManifest =
        Manifest(
            "https://example.test/other",
            listOf(ModelFile("other.onnx", other.size.toLong(), sha(other))),
        )
    private val otherData = mapOf("other.onnx" to other)

    private fun otherStore() =
        ModelStore(dir, prefs, otherManifest, ModelGroup.GENRE_MOOD.consentKey)

    @Test
    fun theConsentOfOneGroupDoesNotLetTheOtherDownload() {
        val source = FakeSource(data + otherData)
        store().consent()
        assertFalse(otherStore().hasConsent)
        assertEquals(DownloadResult.NoConsent, otherStore().download(source))
        assertTrue(source.calls.isEmpty())

        prefs.edit().clear().commit()
        otherStore().consent()
        assertFalse(store().hasConsent)
        assertEquals(DownloadResult.NoConsent, store().download(source))
        assertTrue(source.calls.isEmpty())
    }

    @Test
    fun deletingOneGroupLeavesTheOthersFilesPartsFailuresAndConsent() {
        val a = store()
        val b = otherStore()
        a.consent()
        b.consent()
        a.download(FakeSource(data))
        b.download(FakeSource(otherData))
        File(dir, "other.onnx.part").writeBytes(ByteArray(3))
        prefs.edit().putString("failure.other.onnx", "HTTP 503").commit()

        a.delete()

        assertFalse(a.hasConsent)
        assertTrue(a.state().values.all { it == FileState.Missing })
        assertTrue(b.hasConsent)
        assertTrue(File(dir, "other.onnx").isFile)
        assertTrue(File(dir, "other.onnx.part").isFile)
        assertEquals("HTTP 503", prefs.getString("failure.other.onnx", null))

        a.consent()
        a.download(FakeSource(data))
        b.delete()
        assertTrue(a.hasConsent)
        assertEquals(
            mapOf("big.onnx" to FileState.Ready, "small.json" to FileState.Ready),
            a.state(),
        )
    }

    @Test
    fun theGenreMoodManifestIsTheThreeFilesOfTheRelease() {
        val m = Manifest.GENRE_MOOD
        assertEquals(
            listOf(
                Triple(
                    "discogs-effnet-bsdynamic-1.onnx",
                    18_027_718L,
                    "a280825b334797cf677939db8cd5762c0392aedd0ca6415dbc1cd083f045e43c",
                ),
                Triple(
                    "mtg_jamendo_moodtheme-discogs-effnet-1.onnx",
                    2_739_322L,
                    "7d6270acaa5f4bba4b115a0d6849aca05ed6bd153dcb6d9da4f6ab9f99ef10ff",
                ),
                Triple(
                    "discogs-maest-30s-pw-73e-ts-quantized.onnx",
                    92_155_617L,
                    "c8a403cea617539eeb37f4b72ee152816dc17eabfa6491dbf2ca4abdf81e8fac",
                ),
            ),
            m.files.map { Triple(it.name, it.size, it.sha256) },
        )
        assertEquals(112_922_657L, m.totalSize)
        assertEquals(
            "https://github.com/niklastshiang/models/releases/download/genre-mood-2/" +
                "mtg_jamendo_moodtheme-discogs-effnet-1.onnx",
            m.url(m.files[1]),
        )
    }

    @Test
    fun noFileNameIsInBothGroups() {
        val lyrics = Manifest.PINNED.files.map { it.name }
        val genreMood = Manifest.GENRE_MOOD.files.map { it.name }
        assertTrue(lyrics.intersect(genreMood.toSet()).isEmpty())
        assertTrue(
            (lyrics + genreMood).none { it.endsWith(".part") },
        )
    }

    @Test
    fun theGenreMoodGroupLoadsEachFileFromTheReleaseAndKeepsNoneWithAWrongHash() {
        val gm = ModelStore(dir, prefs, Manifest.GENRE_MOOD, ModelGroup.GENRE_MOOD.consentKey)
        gm.consent()
        val urls = mutableListOf<String>()
        val zeros = ModelSource { url, _ ->
            urls += url
            val size = Manifest.GENRE_MOOD.files.first { url.endsWith("/" + it.name) }.size
            Download(ZeroStream(size), 200, size)
        }
        val result = gm.download(zeros) as DownloadResult.Finished
        assertEquals(Manifest.GENRE_MOOD.files.map { Manifest.GENRE_MOOD.url(it) }, urls)
        assertTrue(
            urls.all {
                it.startsWith(
                    "https://github.com/niklastshiang/models/releases/download/genre-mood-2/",
                )
            },
        )
        assertTrue(result.files.values.all { it == FileState.Failed(HASH_MISMATCH) })
        assertEquals(0, dir.list()!!.size)
    }

    @Test
    fun eachFileHasItsOwnUrl() {
        val two =
            Manifest(
                "https://one.test",
                listOf(
                    ModelFile("a", 1, "x"),
                    ModelFile("b", 1, "y", baseUrl = "https://two.test/b"),
                ),
            )
        assertEquals(
            listOf("https://one.test/a", "https://two.test/b/b"),
            two.files.map { two.url(it) },
        )
    }

    private fun lyrics() = ModelStore(dir, prefs, retired = ModelGroup.LYRICS.retired)

    private fun put(vararg names: String) = names.forEach { File(dir, it).writeText("x") }

    @Test
    fun theOldFilesAreDeleted() {
        put("htdemucs.onnx", "htdemucs.onnx.part", "mms.onnx", "htd_16k.onnx.part", "other")
        prefs.edit().putString("failure.htdemucs.onnx", "HTTP 503").commit()
        prefs.edit().putString("failure.mms_vocab.json", "HTTP 503").commit()
        lyrics().consent()
        lyrics().deleteRetired()
        assertEquals(
            listOf("htd_16k.onnx.part", "mms.onnx", "other"),
            dir.list()!!.sorted(),
        )
        assertFalse(prefs.contains("failure.htdemucs.onnx"))
        assertEquals("HTTP 503", prefs.getString("failure.mms_vocab.json", null))
        assertTrue(lyrics().hasConsent)
        // Nothing left to do: it changes nothing.
        lyrics().deleteRetired()
        assertEquals(3, dir.list()!!.size)
    }

    @Test
    fun theGenreMoodFilesStayWhenTheOldFilesGo() {
        val models = File(context.filesDir, "models").also { it.mkdirs() }
        val names = Manifest.GENRE_MOOD.files.map { it.name }
        try {
            (names + "htdemucs.onnx").forEach { File(models, it).writeText("x") }
            modelStore(context).deleteRetired()
            assertEquals(names.sorted(), models.list()!!.sorted())
            assertTrue(genreMoodStore(context).state().values.all { it == FileState.Ready })
            // The genre-and-mood group has no old file of its own.
            File(models, "htdemucs.onnx").writeText("x")
            genreMoodStore(context).delete()
            assertEquals(listOf("htdemucs.onnx"), models.list()!!.toList())
        } finally {
            models.deleteRecursively()
        }
    }

    @Test
    fun deleteModelsRemovesTheOldFiles() {
        put("htdemucs.onnx", "htdemucs.onnx.part", "mms.onnx")
        prefs.edit().putString("failure.htdemucs.onnx", "HTTP 503").commit()
        lyrics().delete()
        assertEquals(0, dir.list()!!.size)
        assertFalse(prefs.contains("failure.htdemucs.onnx"))
    }

    @Test
    fun aFailedDeleteIsTriedAtTheNextStart() {
        // A folder that is not empty cannot be deleted, like a file the system refuses.
        val stuck = File(dir, "htdemucs.onnx").also { it.mkdirs() }
        val inside = File(stuck, "x").also { it.writeText("x") }
        put("htdemucs.onnx.part")
        lyrics().deleteRetired()
        assertEquals(listOf("htdemucs.onnx"), dir.list()!!.toList())
        inside.delete()
        lyrics().deleteRetired()
        assertEquals(0, dir.list()!!.size)
    }

    private fun namesToFetch() = store().toFetch().map { it.name }

    @Test
    fun withoutARecordTheFilesThatAreNotReadyAreToFetch() {
        assertEquals(listOf("big.onnx", "small.json"), namesToFetch())
        put("big.onnx")
        assertEquals(listOf("small.json"), namesToFetch())
        put("small.json")
        assertEquals(emptyList<String>(), namesToFetch())
    }

    @Test
    fun theRecordKeepsWhatHasArrivedUntilAllIsReady() {
        store().consent()
        store().noteAsked()
        put("big.onnx")
        assertEquals(listOf("big.onnx", "small.json"), namesToFetch())
        // Asked again in the middle (the start of the app, a tap): the same download goes on.
        store().noteAsked()
        assertEquals(listOf("big.onnx", "small.json"), namesToFetch())
        store().download(FakeSource(data))
        assertEquals(emptyList<String>(), namesToFetch())
        assertFalse(prefs.contains(ModelGroup.LYRICS.askedKey))
    }

    @Test
    fun aRecordOfOnlyWhatIsMissingNamesNothingElse() {
        put("big.onnx")
        store().noteAsked()
        assertEquals(listOf("small.json"), namesToFetch())
    }

    @Test
    fun aRecordLeftBehindByAFinishedDownloadIsReplaced() {
        // The process ended between the last file and the end of the record.
        prefs.edit().putStringSet(ModelGroup.LYRICS.askedKey, setOf("big.onnx")).commit()
        put("big.onnx")
        store().noteAsked()
        assertEquals(listOf("small.json"), namesToFetch())
    }

    @Test
    fun nothingIsRecordedWhenAllIsReady() {
        put("big.onnx", "small.json")
        store().noteAsked()
        assertFalse(prefs.contains(ModelGroup.LYRICS.askedKey))
    }

    @Test
    fun deleteModelsDropsTheRecord() {
        put("big.onnx")
        store().noteAsked()
        store().delete()
        assertFalse(prefs.contains(ModelGroup.LYRICS.askedKey))
        assertEquals(listOf("big.onnx", "small.json"), namesToFetch())
    }

    @Test
    fun theKeysOfAnInstalledLyricsGroupAreRead() {
        val models = File(context.filesDir, "models").also { it.mkdirs() }
        File(models, "mms_vocab.json").writeBytes(byteArrayOf(1))
        File(models, "htd_16k.onnx.part").writeBytes(ByteArray(7))
        context
            .getSharedPreferences("models", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .putBoolean("consent", true)
            .putString("failure.mms.onnx", "HTTP 503")
            .commit()
        try {
            val lyrics = modelStore(context)
            assertTrue(lyrics.hasConsent)
            assertEquals(
                mapOf(
                    "mms.onnx" to FileState.Failed("HTTP 503"),
                    "mms_vocab.json" to FileState.Ready,
                    "htd_16k.onnx" to FileState.Partial(7),
                ),
                lyrics.state(),
            )
            assertFalse(genreMoodStore(context).hasConsent)
            assertEquals("consent.genre-mood", ModelGroup.GENRE_MOOD.consentKey)
            assertEquals("consent", ModelGroup.LYRICS.consentKey)
        } finally {
            models.deleteRecursively()
            context.getSharedPreferences("models", Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @Test
    fun theGenreMoodStoreKeepsItsFilesBesideTheLyricsFilesWithItsOwnConsent() {
        val prefsOfApp = context.getSharedPreferences("models", Context.MODE_PRIVATE)
        prefsOfApp.edit().clear().commit()
        try {
            genreMoodStore(context).consent()
            assertTrue(genreMoodStore(context).hasConsent)
            assertFalse(modelStore(context).hasConsent)
            assertEquals(
                Manifest.GENRE_MOOD.files.map { it.name },
                genreMoodStore(context).state().keys.toList(),
            )
        } finally {
            prefsOfApp.edit().clear().commit()
        }
    }

    @Test
    fun aGroupIsDecidedByItsConsentOrByNotNowAndNeitherIsTakenBackByDelete() {
        val prefsOfApp = context.getSharedPreferences("models", Context.MODE_PRIVATE)
        prefsOfApp.edit().clear().commit()
        try {
            val genreMood = genreMoodStore(context)
            val lyrics = modelStore(context)
            assertFalse(genreMood.decided)
            genreMood.decide()
            assertTrue(genreMood.decided)
            assertFalse(genreMood.hasConsent)
            assertFalse(lyrics.decided)

            prefsOfApp.edit().clear().commit()
            genreMood.consent()
            assertTrue(genreMood.decided)
            assertFalse(lyrics.decided)

            genreMood.delete()
            assertFalse(genreMood.hasConsent)
            assertTrue(genreMood.decided)
            assertEquals("decided.genre-mood", ModelGroup.GENRE_MOOD.decidedKey)
        } finally {
            prefsOfApp.edit().clear().commit()
        }
    }

    @Test
    fun theOfferIsOpenUntilTheGroupIsDecidedOrAllItsFilesAreThere() {
        val s = store()
        assertTrue(s.offerOpen())
        File(dir, "big.onnx.part").also { dir.mkdirs() }.writeBytes(ByteArray(3))
        assertTrue(s.offerOpen())
        s.decide()
        assertFalse(s.offerOpen())

        File(dir, "big.onnx.part").delete()
        prefs.edit().clear().commit()
        s.consent()
        s.download(FakeSource(data))
        assertTrue(s.state().values.all { it == FileState.Ready })
        prefs.edit().clear().commit()
        assertFalse(s.offerOpen())
    }

    @Test
    fun groupsAreFoundByTheirId() {
        assertEquals(ModelGroup.LYRICS, ModelGroup.byId("lyrics"))
        assertEquals(ModelGroup.GENRE_MOOD, ModelGroup.byId("genre-mood"))
        assertNull(ModelGroup.byId("other"))
        assertEquals(Manifest.PINNED, ModelGroup.LYRICS.manifest)
        assertEquals(Manifest.GENRE_MOOD, ModelGroup.GENRE_MOOD.manifest)
        assertEquals("models-download", ModelGroup.LYRICS.workName)
        assertEquals("models-download-genre-mood", ModelGroup.GENRE_MOOD.workName)
    }

    @Test
    fun factoryUsesFilesDirModels() {
        val s = modelStore(context)
        s.consent()
        assertTrue(modelStore(context).hasConsent)
        assertEquals(Manifest.PINNED.files.map { it.name }, s.state().keys.toList())
    }
}
