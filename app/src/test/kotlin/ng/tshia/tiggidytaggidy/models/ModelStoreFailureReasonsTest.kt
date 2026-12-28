package ng.tshia.tiggidytaggidy.models

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.file.Files
import java.security.MessageDigest
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * What `ModelStore.fetch` stores when the source throws (SPEC-changes-shown 21): a short fixed
 * reason for a network error and for a full disk, never the platform's text (which can name a
 * host); every other exception keeps its message, which the screens do not show.
 */
@RunWith(RobolectricTestRunner::class)
class ModelStoreFailureReasonsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("failure-reasons-test", Context.MODE_PRIVATE)
    private lateinit var dir: java.io.File
    private val bytes = ByteArray(500) { (it % 251).toByte() }
    private val manifest =
        Manifest(
            "https://example.test/base",
            listOf(
                ModelFile(
                    "a.onnx",
                    bytes.size.toLong(),
                    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                        "%02x".format(it)
                    },
                ),
            ),
        )

    @Before
    fun setUp() {
        prefs.edit().clear().commit()
        dir = Files.createTempDirectory("models-reasons").toFile()
    }

    private fun failureOf(open: () -> Download): FileState {
        val store = ModelStore(dir, prefs, manifest)
        store.consent()
        val result = store.download(ModelSource { _, _ -> open() }) as DownloadResult.Finished
        return result.files.getValue("a.onnx")
    }

    private fun throwing(e: IOException) = failureOf { throw e }

    private fun streamThrowing(e: IOException) = failureOf {
        Download(
            object : InputStream() {
                override fun read(): Int = throw e

                override fun read(b: ByteArray, off: Int, len: Int): Int = throw e
            },
            200,
        )
    }

    @Test
    fun everyNetworkErrorIsStoredAsTheShortFixedReasonNotTheTextOfTheSystem() {
        for (e in
            listOf(
                UnknownHostException("secret-host.example.test"),
                SocketException("Connection reset"),
                ConnectException("Connection refused: secret-host.example.test:443"),
                NoRouteToHostException("no route"),
                SocketTimeoutException("timeout"),
                SSLHandshakeException("handshake with secret-host.example.test failed"),
                SSLPeerUnverifiedException("certificate"),
            )) {
            assertEquals(e.javaClass.simpleName, FileState.Failed(NETWORK_REASON), throwing(e))
            assertEquals(
                e.javaClass.simpleName,
                FileState.Failed(NETWORK_REASON),
                streamThrowing(e),
            )
        }
    }

    @Test
    fun aFullDiskIsStoredAsNoSpaceWhateverWordsTheSystemUses() {
        for (text in
            listOf(
                "write failed: ENOSPC (No space left on device)",
                "No space left on device",
                "ENOSPC",
                "open failed: ENOSPC",
            )) {
            assertEquals(text, FileState.Failed(NO_SPACE_REASON), streamThrowing(IOException(text)))
        }
    }

    @Test
    fun theTextOfTheSystemIsNotStoredAndTheFailureIsStillNotPermanent() {
        val state = throwing(UnknownHostException("secret-host.example.test")) as FileState.Failed
        assertFalse(state.reason.contains("secret"))
        assertFalse(state.permanent)
        assertEquals(NETWORK_REASON, prefs.getString("failure.a.onnx", null))
        val full = streamThrowing(IOException("No space left on device")) as FileState.Failed
        assertFalse(full.permanent)
        assertEquals(NO_SPACE_REASON, prefs.getString("failure.a.onnx", null))
    }

    @Test
    fun anotherIoErrorKeepsItsMessageAsBeforeAndAnEmptyOneItsClassName() {
        assertEquals(FileState.Failed("no route"), throwing(IOException("no route")))
        assertEquals(FileState.Failed("FileNotFoundException"), throwing(FileNotFoundException()))
    }

    @Test
    fun aStatusAnIncompleteStreamAndAWrongFileKeepTheirTextsWhichTheGroupsRead() {
        assertEquals(
            FileState.Failed("HTTP 503"),
            failureOf { Download(ByteArrayInputStream(ByteArray(0)), 503) },
        )
        assertEquals(
            FileState.Failed("incomplete"),
            failureOf { Download(ByteArrayInputStream(bytes.copyOf(10)), 200) },
        )
        assertEquals(
            FileState.Failed(HASH_MISMATCH),
            failureOf { Download(ByteArrayInputStream(ByteArray(500)), 200) },
        )
    }
}
