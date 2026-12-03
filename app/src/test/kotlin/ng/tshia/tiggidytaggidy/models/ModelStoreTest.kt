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
                    "htdemucs.onnx",
                    85126406L,
                    "bcb958a7d78ee82a393cc7de7c97e2a48788c0366905a8094ec335101130216e",
                ),
            ),
            m.files.map { Triple(it.name, it.size, it.sha256) },
        )
        assertEquals(
            m.files.map { "$base/${it.name}" },
            m.files.map { m.url(it) },
        )
        assertEquals(356188094L + 179L + 85126406L, m.totalSize)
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

    @Test
    fun factoryUsesFilesDirModels() {
        val s = modelStore(context)
        s.consent()
        assertTrue(modelStore(context).hasConsent)
        assertEquals(Manifest.PINNED.files.map { it.name }, s.state().keys.toList())
    }
}
