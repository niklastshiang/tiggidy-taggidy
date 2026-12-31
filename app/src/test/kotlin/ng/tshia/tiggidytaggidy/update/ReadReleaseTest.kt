package ng.tshia.tiggidytaggidy.update

import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** GitHub's answer is untrusted (SPEC-auto-update, "What is checked"). */
@RunWith(RobolectricTestRunner::class)
class ReadReleaseTest {
    private val release = releaseOf("15.1")

    @Test
    fun aPublishedReleaseIsReadWithItsNumberAddressSizeAndHash() {
        assertEquals(release, readRelease(answerOf(release)))
        assertEquals(ReleaseNumber(15, 1), release.number)
        assertEquals("tiggidy-taggidy-15.1.apk", release.file)
    }

    @Test
    fun otherFilesBesideTheApkAreFine() {
        val notes = """{"name":"notes.txt","size":3,"digest":null,"browser_download_url":"x"},"""
        assertEquals(release, readRelease(answerOf(release, more = notes)))
    }

    @Test
    fun theHashIsReadInEitherCase() {
        val digest = "\"sha256:${release.sha256.uppercase()}\""
        assertEquals(release, readRelease(answerOf(release, digest = digest)))
    }

    @Test
    fun whatIsNoUsableReleaseIsRefused() {
        val apk = """{"name":"${release.file}","size":1,"digest":"","browser_download_url":""},"""
        val other = "https://github.com/someone/tiggidy-taggidy/releases/download/v15.1/"
        val cases =
            mapOf(
                "no JSON" to "<html>Down for maintenance</html>",
                "nothing" to "",
                "a list" to "[]",
                "no fields" to "{}",
                "a draft" to answerOf(release, draft = true),
                "a pre-release" to answerOf(release, prerelease = true),
                "a tag without its v" to
                    answerOf(release, tag = "x15.1", url = release.url.replace("/v15.1", "/x15.1")),
                "a tag of three parts" to answerOf(release, tag = "v15.1.2"),
                "a tag that is a word" to answerOf(release, tag = "vnext"),
                "a number too large" to answerOf(release, tag = "v99999999999.1"),
                "a code too large" to answerOf(releaseOf("3000000.1")),
                "the APK of another number" to answerOf(release, name = "tiggidy-taggidy-15.0.apk"),
                "two of the name" to answerOf(release, more = apk),
                "no hash" to answerOf(release, digest = "null"),
                "a hash of another kind" to answerOf(release, digest = "\"sha512:abcd\""),
                "a short hash" to answerOf(release, digest = "\"sha256:abcd\""),
                "a hash that is none" to
                    answerOf(release, digest = "\"sha256:${"../".repeat(21)}x\""),
                "no size" to answerOf(release, size = "0"),
                "a negative size" to answerOf(release, size = "-1"),
                "more than 200 MB" to answerOf(release, size = "200000001"),
                "another repository" to answerOf(release, url = other + release.file),
                "another host" to
                    answerOf(release, url = "https://example.org/v15.1/${release.file}"),
                "plain http" to answerOf(release, url = release.url.replace("https", "http")),
                "another file" to answerOf(release, url = "${DOWNLOADS}v15.1/other.apk"),
                "a way out of the path" to
                    answerOf(release, url = "${DOWNLOADS}v15.1/../../x/${release.file}"),
            )
        for ((what, json) in cases) {
            assertThrows(what, UnusableRelease::class.java) { readRelease(json) }
        }
    }
}
