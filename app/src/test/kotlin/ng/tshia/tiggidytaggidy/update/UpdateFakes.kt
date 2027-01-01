package ng.tshia.tiggidytaggidy.update

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import ng.tshia.tiggidytaggidy.models.Download
import ng.tshia.tiggidytaggidy.models.ModelSource
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber

/** The version code of the app in these tests, 14.0. */
internal const val INSTALLED = 14_000

internal fun shaOf(bytes: ByteArray) =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** The bytes that stand for an APK. */
internal val APK = ByteArray(200_000) { (it % 251).toByte() }

internal fun releaseOf(number: String, bytes: ByteArray = APK) =
    ReleaseNumber.parse(number).let {
        Release(it, "${DOWNLOADS}v$it/${apkName(it)}", bytes.size.toLong(), shaOf(bytes))
    }

/**
 * GitHub's answer for [release], cut down from the one for release 14.0 (read on 2026-12-31): the
 * fields the app reads and a few it must pass over.
 */
internal fun answerOf(
    release: Release,
    draft: Boolean = false,
    prerelease: Boolean = false,
    tag: String = "v${release.number}",
    name: String = release.file,
    size: String = "${release.bytes}",
    digest: String = "\"sha256:${release.sha256}\"",
    url: String = release.url,
    more: String = "",
) =
    """{"url":"https://api.github.com/repos/niklastshiang/tiggidy-taggidy/releases/1","id":1,
    "tag_name":"$tag","target_commitish":"main","name":"Release ${release.number}: Got the words?",
    "draft":$draft,"immutable":false,"prerelease":$prerelease,
    "published_at":"2026-12-31T09:37:16Z","assets":[$more{"id":2,"name":"$name",
    "content_type":"application/vnd.android.package-archive","state":"uploaded","size":$size,
    "digest":$digest,"download_count":3,"browser_download_url":"$url"}],"body":"Notes"}"""

/** The news file of release 99.1 as `scripts/release.py` writes it (`test_release.py` compares). */
internal val NEWS_991 = File("src/test/resources/update/news-99.1.json").readText()

/** The news file of [number] with one point and one change. */
internal fun newsOf(number: String) =
    """{"format":1,"number":"$number","points":{"en":[{"title":"P","text":"p"}]},
    "changes":{"en":{"new":[{"title":"N","text":"n"}],"changed":[],"fixed":[]}}}"""

/** The news file [text] as an asset in GitHub's answer, for `more` of [answerOf]. */
internal fun newsAsset(
    number: String,
    text: String,
    url: String = "${DOWNLOADS}v$number/news-$number.json",
    size: Int = text.toByteArray().size,
    digest: String = "\"sha256:${shaOf(text.toByteArray())}\"",
) =
    """{"name":"news-$number.json","size":$size,"digest":$digest,"browser_download_url":"$url"},"""

/** Plays GitHub: the newest release, its APK and its news. */
internal class FakeGitHub(var newest: Release = releaseOf("14.1")) : ModelSource {
    var answer: () -> ByteArray = { answerOf(newest).toByteArray() }
    var answerStatus = 200
    var apk = APK
    var apkStatus = 200
    var news: () -> ByteArray = { ByteArray(0) }
    var newsStatus = 200
    var failure: IOException? = null
    val asked = mutableListOf<Pair<String, Long>>()

    val looks
        get() = asked.count { it.first == NEWEST_RELEASE }

    val downloads
        get() = asked.count { it.first.endsWith(".apk") }

    override fun open(url: String, fromByte: Long): Download {
        asked += url to fromByte
        failure?.let { throw it }
        if (url == NEWEST_RELEASE) {
            return Download(ByteArrayInputStream(answer()), answerStatus)
        }
        if (url.endsWith(".json")) return Download(ByteArrayInputStream(news()), newsStatus)
        if (apkStatus != 200) return Download(ByteArrayInputStream(ByteArray(0)), apkStatus)
        val rest = apk.copyOfRange(fromByte.toInt(), apk.size)
        return Download(
            ByteArrayInputStream(rest),
            if (fromByte > 0) 206 else 200,
            apk.size.toLong(),
        )
    }
}

/** Plays Android's installer and keeps what it was given. */
internal class FakeInstaller : Installer {
    var failure: Exception? = null
    var onPrepare: () -> Unit = {}
    val prepared = mutableListOf<ByteArray>()
    var committed = 0
    var abandoned = 0
    var onCommit: () -> Unit = {}

    override fun prepare(file: File, release: Release): Prepared {
        failure?.let { throw it }
        prepared += file.readBytes()
        onPrepare()
        return object : Prepared {
            override fun commit() {
                committed++
                onCommit()
            }

            override fun abandon() {
                abandoned++
            }
        }
    }
}
