package ng.tshia.tiggidytaggidy.models

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import javax.net.ssl.SSLException

/** What the disk and the last attempt say about one model file. */
sealed interface FileState {
    /** Nothing on disk. */
    data object Missing : FileState

    /** A part file with [bytes] already downloaded. */
    data class Partial(val bytes: Long) : FileState

    /** The final file exists; it only does after its hash matched. */
    data object Ready : FileState

    /** The last attempt failed with [reason]. */
    data class Failed(val reason: String) : FileState {
        /** True when trying again cannot help: the server sent the wrong file. */
        val permanent: Boolean
            get() = reason == HASH_MISMATCH || reason == TOO_LARGE
    }
}

/** Failure reason: the file's SHA-256 was not the pinned one. */
const val HASH_MISMATCH = "hash mismatch"

/** Failure reason: the server sent more bytes than the file has. */
const val TOO_LARGE = "too large"

/** Failure reason: the connection failed (no host, a timeout, a reset, TLS), see [ModelProblem]. */
const val NETWORK_REASON = "network"

/** Failure reason: the disk is full. */
const val NO_SPACE_REASON = "no space"

/**
 * Thrown by a progress callback to end [ModelStore.download] early (the job was stopped). It is an
 * [IOException], so the bytes already on disk stay; unlike a failure it is not recorded.
 */
class DownloadStopped : IOException("download stopped")

/** The outcome of [ModelStore.download]. */
sealed interface DownloadResult {
    /** No consent was given; nothing was read or written. */
    data object NoConsent : DownloadResult

    /** The attempt ran; [files] is the state of each file afterwards. */
    data class Finished(val files: Map<String, FileState>) : DownloadResult {
        /** True when every file is ready. */
        val allReady: Boolean
            get() = files.values.all { it == FileState.Ready }
    }
}

/**
 * One group of model files: the lyrics' models, or the genre-and-mood models. Each has its source
 * ([manifest]), its own consent under [consentKey], and its own unique job name [workName]. The
 * lyrics' keys are the ones of release 4, so an installed app needs no migration.
 */
enum class ModelGroup(
    val id: String,
    val manifest: Manifest,
    val consentKey: String,
    val workName: String,
    /** Files of earlier versions of the app that nothing reads any more, by name. */
    val retired: List<String> = emptyList(),
) {
    LYRICS(
        "lyrics",
        Manifest.PINNED,
        "consent",
        ModelDownloadScheduler.WORK,
        retired = listOf("htdemucs.onnx"),
    ),
    GENRE_MOOD(
        "genre-mood",
        Manifest.GENRE_MOOD,
        "consent.genre-mood",
        "models-download-genre-mood",
    );

    /** Where the store keeps that the user decided about this group (see [ModelStore.decided]). */
    val decidedKey: String
        get() = "decided.$id"

    /** Where the store keeps which files a download was asked for (see [ModelStore.toFetch]). */
    val askedKey: String
        get() = "asked.$id"

    companion object {
        /** The group with [id], or null. */
        fun byId(id: String): ModelGroup? = entries.firstOrNull { it.id == id }
    }
}

/**
 * The model files of one group in [dir], with consent (under [consentKey]) and the last failure per
 * file kept in [prefs]. A file is only in its final place after size and SHA-256 matched; until
 * then it is `<name>.part`. The names of two groups never meet, so they share [dir] and [prefs].
 */
class ModelStore(
    private val dir: File,
    private val prefs: SharedPreferences,
    private val manifest: Manifest = Manifest.PINNED,
    private val consentKey: String = ModelGroup.LYRICS.consentKey,
    private val decidedKey: String = ModelGroup.LYRICS.decidedKey,
    private val askedKey: String = ModelGroup.LYRICS.askedKey,
    private val retired: List<String> = emptyList(),
) {
    /** Whether the user agreed to the download. */
    val hasConsent: Boolean
        get() = prefs.getBoolean(consentKey, false)

    /**
     * Whether the user answered the offer of this group: by consent, or by "Not now" or Skip
     * ([decide]). Unlike the consent it stays when the files are deleted, so a deleted group is not
     * offered again unasked (SPEC-genre-mood 10).
     */
    val decided: Boolean
        get() = prefs.getBoolean(decidedKey, false)

    /** Records the user's consent, which is an answer too. */
    fun consent() = prefs.edit {
        putBoolean(consentKey, true)
        putBoolean(decidedKey, true)
    }

    /** Records that the user answered the offer without consent: "Not now", or Skip. */
    fun decide() = prefs.edit { putBoolean(decidedKey, true) }

    /** The state of each manifest file, from the disk and the last recorded failure. */
    fun state(): Map<String, FileState> = manifest.files.associate { it.name to stateOf(it) }

    /**
     * Whether the list still offers this group: its files are not all on the phone and the user has
     * not answered ([decided]). The one place the notice after the update reads.
     */
    fun offerOpen(): Boolean = !decided && state().values.any { it != FileState.Ready }

    /** The path of [name] when it is [FileState.Ready], else null. */
    fun readyPath(name: String): File? {
        val file = manifest.files.firstOrNull { it.name == name } ?: return null
        return finalFile(file).takeIf { stateOf(file) == FileState.Ready }
    }

    /**
     * Records the files a download that is asked for now has to fetch: those that are not ready. A
     * record that still names one of them is the same download going on and stays, so what it has
     * already fetched keeps counting (SPEC-lyrics-speed 16).
     */
    fun noteAsked() {
        val missing = notReady().map { it.name }.toSet()
        if (missing.isEmpty() || missing.any { it in asked() }) return
        prefs.edit { putStringSet(askedKey, missing) }
    }

    /**
     * The files the download has to fetch: those recorded when it was asked for ([noteAsked]) and
     * every other that is not ready. Empty when all are ready.
     */
    fun toFetch(): List<ModelFile> {
        val missing = notReady()
        if (missing.isEmpty()) return emptyList()
        val asked = asked()
        return manifest.files.filter { it in missing || it.name in asked }
    }

    private fun notReady() = manifest.files.filter { stateOf(it) != FileState.Ready }

    private fun asked(): Set<String> = prefs.getStringSet(askedKey, null).orEmpty()

    /**
     * Removes what an earlier version of the app downloaded and this one cannot use: the [retired]
     * files, their part files and their stored failures, and nothing else (SPEC-lyrics-speed 13). A
     * file that cannot be deleted is logged and tried again at the next call.
     */
    fun deleteRetired() {
        for (name in retired) {
            for (file in listOf(File(dir, name), File(dir, "$name.part"))) {
                if (file.exists() && !file.delete()) {
                    Log.w(TAG, "the old model file ${file.name} could not be deleted")
                }
            }
            val failure = failureKey(name)
            if (prefs.contains(failure)) prefs.edit { remove(failure) }
        }
    }

    /** Removes this group's model files and parts and failures, and takes its consent back. */
    fun delete() {
        deleteRetired()
        manifest.files.forEach {
            finalFile(it).delete()
            partFile(it).delete()
        }
        prefs.edit {
            manifest.files.forEach { remove(failureKey(it.name)) }
            remove(consentKey)
            remove(askedKey)
        }
    }

    /**
     * Downloads every file that is not ready, resuming from its part file. [onProgress] gets the
     * bytes done and the total over all files, after every chunk written; it may throw
     * [DownloadStopped] to end the run (the part files stay, nothing is recorded as failed).
     */
    fun download(
        source: ModelSource,
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
    ): DownloadResult {
        if (!hasConsent) return DownloadResult.NoConsent
        dir.mkdirs()
        val total = manifest.totalSize
        var finished = 0L
        for (file in manifest.files) {
            if (stateOf(file) != FileState.Ready) {
                prefs.edit { remove(failureKey(file.name)) }
                val failure = fetch(source, file) { onProgress(finished + it, total) }
                prefs.edit {
                    if (failure == null) remove(failureKey(file.name))
                    else putString(failureKey(file.name), failure)
                }
            }
            finished += if (stateOf(file) == FileState.Ready) file.size else 0L
        }
        onProgress(finished, total)
        val result = DownloadResult.Finished(state())
        if (result.allReady) prefs.edit { remove(askedKey) }
        return result
    }

    /** Fetches one file; returns the failure reason, or null when it is ready. */
    private fun fetch(source: ModelSource, file: ModelFile, progress: (Long) -> Unit): String? {
        val part = partFile(file)
        if (part.length() > file.size) part.delete()
        val digest = MessageDigest.getInstance("SHA-256")
        var written = part.length()
        try {
            if (written < file.size) {
                val download = source.open(manifest.url(file), written)
                if (download.status != OK && download.status != PARTIAL) {
                    // An error page is not the file: keep the bytes on disk for the next run.
                    download.stream.close()
                    return "HTTP ${download.status}"
                }
                val total = download.totalLength
                if (total != null && total > file.size) {
                    download.stream.close()
                    part.delete()
                    return TOO_LARGE
                }
                val append = written > 0 && download.status == PARTIAL
                if (!append) written = 0
                if (append) hashInto(digest, part)
                val tooLarge =
                    download.stream.use { input ->
                        FileOutputStream(part, append).use { out ->
                            val buffer = ByteArray(BUFFER)
                            progress(written)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                written += n
                                if (written > file.size) return@use true
                                out.write(buffer, 0, n)
                                digest.update(buffer, 0, n)
                                progress(written)
                            }
                            false
                        }
                    }
                if (tooLarge) {
                    part.delete()
                    return TOO_LARGE
                }
                if (written < file.size) return "incomplete"
            } else {
                hashInto(digest, part)
            }
            if (toHex(digest.digest()) != file.sha256) {
                part.delete()
                return HASH_MISMATCH
            }
            Files.move(
                part.toPath(),
                finalFile(file).toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
            return null
        } catch (e: DownloadStopped) {
            throw e
        } catch (e: IOException) {
            // The platform's text can name a host: it goes to the log, a short fixed reason is
            // stored for the two kinds the screens tell apart (SPEC-changes-shown 21).
            Log.w(TAG, "the download of ${file.name} failed: $e")
            return reasonOf(e)
        }
    }

    private fun reasonOf(e: IOException): String =
        when {
            e is UnknownHostException ||
                e is SocketException ||
                e is SocketTimeoutException ||
                e is SSLException -> NETWORK_REASON
            e.message?.let { "ENOSPC" in it || "No space left" in it } == true -> NO_SPACE_REASON
            else -> e.message ?: e.javaClass.simpleName
        }

    private fun stateOf(file: ModelFile): FileState {
        if (finalFile(file).isFile) return FileState.Ready
        prefs.getString(failureKey(file.name), null)?.let {
            return FileState.Failed(it)
        }
        val part = partFile(file)
        return if (part.isFile) FileState.Partial(part.length()) else FileState.Missing
    }

    private fun finalFile(file: ModelFile) = File(dir, file.name)

    private fun partFile(file: ModelFile) = File(dir, file.name + ".part")

    private fun failureKey(name: String) = "failure.$name"

    private fun hashInto(digest: MessageDigest, part: File) {
        part.inputStream().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
    }

    private fun toHex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    private companion object {
        const val OK = 200
        const val PARTIAL = 206
        const val BUFFER = 64 * 1024
        const val TAG = "TiggidyModels"
    }
}

/** The store of [group] on `filesDir/models/` and the app's "models" preferences. */
fun modelStore(context: Context, group: ModelGroup) =
    ModelStore(
        File(context.filesDir, "models"),
        context.getSharedPreferences("models", Context.MODE_PRIVATE),
        group.manifest,
        group.consentKey,
        group.decidedKey,
        group.askedKey,
        group.retired,
    )

/** The store of the lyrics' models. */
fun modelStore(context: Context) = modelStore(context, ModelGroup.LYRICS)

/** The store of the genre-and-mood models. */
fun genreMoodStore(context: Context) = modelStore(context, ModelGroup.GENRE_MOOD)
