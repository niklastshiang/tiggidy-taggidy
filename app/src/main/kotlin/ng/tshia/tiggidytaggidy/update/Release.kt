package ng.tshia.tiggidytaggidy.update

import java.io.IOException
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber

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
internal fun readRelease(json: String): Release = throw UnusableRelease("not read: ${json.length}")
