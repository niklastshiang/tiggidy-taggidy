package ng.tshia.tiggidytaggidy.update

import java.io.IOException
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber
import org.json.JSONException
import org.json.JSONObject

/** Where GitHub names the newest published release; drafts and pre-releases are not in it. */
internal const val NEWEST_RELEASE =
    "https://api.github.com/repos/niklastshiang/tiggidy-taggidy/releases/latest"

/** Every APK of a release lies below this address. */
internal const val DOWNLOADS = "https://github.com/niklastshiang/tiggidy-taggidy/releases/download/"

/** A published release: its [number] and its APK at [url], [bytes] long with [sha256] (hex). */
data class Release(
    val number: ReleaseNumber,
    val url: String,
    val bytes: Long,
    val sha256: String,
) {
    /** The APK's name, the end of its address. */
    val file: String
        get() = apkName(number)
}

/** The name of a release's APK, as `scripts/release.py` gives it. */
internal fun apkName(number: ReleaseNumber) = "tiggidy-taggidy-$number.apk"

/** GitHub's answer names no release the app could install. */
class UnusableRelease(message: String) : IOException(message)

/**
 * The release in GitHub's answer [json]. The answer is untrusted (SPEC-auto-update, "What is
 * checked"): whatever is missing, unknown or out of its bounds throws [UnusableRelease].
 */
internal fun readRelease(json: String): Release =
    try {
        val answer = JSONObject(json)
        if (answer.getBoolean("draft")) unusable("a draft")
        if (answer.getBoolean("prerelease")) unusable("a pre-release")
        val tag = answer.getString("tag_name")
        if (!tag.startsWith("v")) unusable("its tag is $tag")
        val number = ReleaseNumber.parse(tag.drop(1))
        if (number.major > MAX_MAJOR) unusable("its number is $number")
        val assets = answer.getJSONArray("assets")
        val apk =
            (0 until assets.length())
                .map { assets.getJSONObject(it) }
                .filter { it.getString("name") == apkName(number) }
                .singleOrNull() ?: unusable("it has not one ${apkName(number)}")
        val bytes = apk.getLong("size")
        if (bytes !in 1..MAX_BYTES) unusable("its size is $bytes")
        val url = apk.getString("browser_download_url")
        if (url != "$DOWNLOADS$tag/${apkName(number)}") unusable("its address is $url")
        val sha256 =
            DIGEST.matchEntire(apk.getString("digest"))?.groupValues?.get(1)
                ?: unusable("it has no SHA-256")
        Release(number, url, bytes, sha256.lowercase())
    } catch (e: JSONException) {
        throw UnusableRelease("the answer cannot be read: $e")
    } catch (e: IllegalArgumentException) {
        // No release number, or one that is none of ours; NumberFormatException is one of these.
        throw UnusableRelease("the answer has no release number: $e")
    }

private fun unusable(why: String): Nothing = throw UnusableRelease(why)

/** The release 14.0 has 47 MB. */
private const val MAX_BYTES = 200_000_000L

/** Above it the version code would pass what Android takes (2,100,000,000). */
private const val MAX_MAJOR = 2_000_000

/** A SHA-256 as GitHub writes it. */
internal val DIGEST = Regex("sha256:([0-9a-fA-F]{64})")
