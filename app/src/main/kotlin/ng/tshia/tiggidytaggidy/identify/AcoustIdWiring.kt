package ng.tshia.tiggidytaggidy.identify

import android.content.Context
import android.os.Build
import ng.tshia.tiggidytaggidy.BuildConfig
import ng.tshia.tiggidytaggidy.library.QueueDatabase

/**
 * The app's own AcoustID key, from `tiggidy.acoustid.client` in the builder's
 * `~/.gradle/gradle.properties`; empty in a build without it, which hides the settings' section and
 * never asks AcoustID (SPEC-identify decision 2).
 */
val appAcoustIdKey: String
    get() = BuildConfig.ACOUSTID_CLIENT

/**
 * The job's lookup: null unless there are both the app's key [appKey] and the owner's (an approved
 * one in [keys]); then [lookup] with the owner's key. A lookup refused with error 6 forgets the
 * owner's key, so the settings show it and the next songs are searched by text without asking.
 */
fun acoustIdLookUp(
    appKey: String,
    keys: AcoustIdKeys,
    lookup: (fingerprint: String, seconds: Long, userKey: String?) -> AcoustIdResult,
): ((String, Long) -> AcoustIdResult)? {
    if (appKey.isEmpty()) return null
    val userKey = keys.userKey ?: return null
    return { fingerprint, seconds ->
        val result = lookup(fingerprint, seconds, userKey)
        if (result == AcoustIdResult.UserKeyRefused) keys.refused()
        result
    }
}

/** The job's lookup on the real client and stores. */
fun acoustIdLookUp(context: Context): ((String, Long) -> AcoustIdResult)? =
    acoustIdLookUp(appAcoustIdKey, acoustIdKeys(context)) { fingerprint, seconds, userKey ->
        AcoustIdClient(appAcoustIdKey, HttpServiceHttp()).lookup(fingerprint, seconds, userKey)
    }

/** The settings' linker on the real client and stores; null in a build without the app's key. */
fun acoustIdLinker(context: Context): AcoustIdLinker? {
    if (appAcoustIdKey.isEmpty()) return null
    val client = AcoustIdClient(appAcoustIdKey, HttpServiceHttp())
    val memory = IdentityMemory(QueueDatabase.shared(context))
    return AcoustIdLinker(
        acoustIdKeys(context),
        requestLink = client::requestLink,
        linkStatus = client::linkStatus,
        newChance = memory::newChanceForNotFound,
    )
}

/** The name AcoustID shows for this phone among the owner's connected applications. */
val linkDevice: String
    get() = "Tiggidy Taggidy (${Build.MODEL})"
