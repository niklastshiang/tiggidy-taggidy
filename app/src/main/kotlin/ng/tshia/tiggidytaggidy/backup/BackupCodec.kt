package ng.tshia.tiggidytaggidy.backup

import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import ng.tshia.tiggidytaggidy.core.identityFromJson
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.shell.news.ReleaseNumber
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** What reading a file came to (SPEC-backup 6). Nothing but [Read] can be restored. */
sealed interface OpenedBackup {
    /** Not a file of this app. */
    data object NotABackup : OpenedBackup

    /** A backup that is cut off or was changed. */
    data object Damaged : OpenedBackup

    /** Written by release [version] in a form this one does not know. */
    data class Newer(val version: String) : OpenedBackup

    /** Whole, but it needs its password ([BackupCodec.unlock]). */
    class Locked(
        val head: BackupHead,
        internal val cipher: ByteArray,
        internal val salt: ByteArray,
        internal val iv: ByteArray,
        internal val rounds: Int,
    ) : OpenedBackup

    /** Whole and readable. */
    data class Read(val head: BackupHead, val content: BackupContent) : OpenedBackup
}

/**
 * The backup's file (SPEC-backup 4 to 8): one JSON object whose `content` is a text of its own, so
 * that its checksum is over exactly what was written.
 */
object BackupCodec {
    /** Raised only when an older app would misread the file (SPEC-backup 7). */
    const val FORMAT = 1

    /** A file larger than this is not looked at. */
    const val MAX_BYTES = 64 * 1024 * 1024

    /** How long a password has to be. */
    const val PASSWORD_LENGTH = 8

    private const val APP = "tiggidy-taggidy-backup"
    private const val ROUNDS = 600_000
    private val ROUNDS_BELIEVED = 100_000..5_000_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private val TEMPO = 1L..999L

    /** The file for [content], encrypted when there is a [password]. */
    fun write(content: BackupContent, head: BackupHead, password: CharArray? = null): ByteArray {
        require(content.key == null || password != null) { "the key goes only with a password" }
        val text = contentText(content)
        val json =
            JSONObject()
                .put("app", APP)
                .put("format", FORMAT)
                .put("version", head.version)
                .put("created", head.created)
        val written =
            if (password == null) {
                text
            } else {
                val salt = random(SALT_BYTES)
                val iv = random(IV_BYTES)
                json.put(
                    "encryption",
                    JSONObject()
                        .put("salt", base64(salt))
                        .put("iv", base64(iv))
                        .put("iterations", ROUNDS),
                )
                val cipher = cipher(Cipher.ENCRYPT_MODE, password, salt, iv, ROUNDS)
                base64(cipher.doFinal(text.toByteArray()))
            }
        json.put("sha256", sha256(written)).put("content", written)
        return json.toString(1).toByteArray()
    }

    /** What [bytes] are, looked at in the order of SPEC-backup 6. */
    fun read(bytes: ByteArray): OpenedBackup {
        if (bytes.size > MAX_BYTES) return OpenedBackup.NotABackup
        val text = bytes.toString(Charsets.UTF_8)
        val json =
            try {
                JSONObject(text)
            } catch (e: JSONException) {
                // One that was cut off still begins with the app's name.
                return if (APP in text) OpenedBackup.Damaged else OpenedBackup.NotABackup
            }
        if (json.optString("app") != APP) return OpenedBackup.NotABackup
        return try {
            readWhole(json)
        } catch (e: JSONException) {
            OpenedBackup.Damaged
        } catch (e: IllegalArgumentException) {
            // Not Base64, or a value no field can have.
            OpenedBackup.Damaged
        }
    }

    private fun readWhole(json: JSONObject): OpenedBackup {
        val version = json.getString("version")
        if (json.getInt("format") > FORMAT) return OpenedBackup.Newer(version)
        // `<major>.<minor>` (ADR 0014); anything else is no file of this format.
        ReleaseNumber.parse(version)
        val head = BackupHead(version, json.getLong("created"))
        val content = json.getString("content")
        if (sha256(content) != json.getString("sha256")) return OpenedBackup.Damaged
        val encryption =
            if (json.has("encryption")) json.getJSONObject("encryption")
            else return OpenedBackup.Read(head, contentOf(content))
        val rounds = encryption.getInt("iterations")
        if (rounds !in ROUNDS_BELIEVED) return OpenedBackup.Damaged
        return OpenedBackup.Locked(
            head,
            bytesOf(content),
            bytesOf(encryption.getString("salt")),
            bytesOf(encryption.getString("iv")),
            rounds,
        )
    }

    /**
     * Opens [locked] with [password]: [OpenedBackup.Read], [OpenedBackup.Damaged] when what comes
     * out is no backup, or null for a wrong password.
     */
    fun unlock(locked: OpenedBackup.Locked, password: CharArray): OpenedBackup? {
        val text =
            try {
                cipher(Cipher.DECRYPT_MODE, password, locked.salt, locked.iv, locked.rounds)
                    .doFinal(locked.cipher)
                    .toString(Charsets.UTF_8)
            } catch (e: GeneralSecurityException) {
                return null
            } catch (e: IllegalArgumentException) {
                // A salt or a password without a single byte.
                return null
            }
        return try {
            OpenedBackup.Read(locked.head, contentOf(text))
        } catch (e: JSONException) {
            OpenedBackup.Damaged
        }
    }

    private fun cipher(
        mode: Int,
        password: CharArray,
        salt: ByteArray,
        iv: ByteArray,
        rounds: Int,
    ): Cipher {
        val spec = PBEKeySpec(password, salt, rounds, KEY_BITS)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        }
    }

    private fun random(size: Int) = ByteArray(size).also { SecureRandom().nextBytes(it) }

    private fun base64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun bytesOf(base64: String): ByteArray = Base64.getDecoder().decode(base64)

    /** The SHA-256 of [text] in hexadecimal digits. */
    internal fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") {
            "%02x".format(it)
        }

    private fun contentText(content: BackupContent): String =
        JSONObject()
            .put("settings", JSONObject(content.settings))
            .put("folders", JSONArray(content.folders))
            .put("songs", JSONArray(content.songs.map(::songJson)))
            .put("acoustid", content.connected)
            .apply {
                content.key?.let { put("acoustid_key", it) }
                if (content.foldersIn.isNotEmpty()) {
                    put("folders_in", JSONArray(content.foldersIn))
                }
            }
            .toString()

    private fun contentOf(text: String): BackupContent {
        val json = JSONObject(text)
        val settings = json.getJSONObject("settings")
        val songs = json.getJSONArray("songs")
        return BackupContent(
            settings.keys().asSequence().associateWith { settings.getString(it) },
            foldersOf(json.getJSONArray("folders")),
            (0 until songs.length()).map { songOf(songs.getJSONObject(it)) },
            json.getBoolean("acoustid"),
            json.text("acoustid_key")?.takeIf { it.isNotBlank() },
            // Not in a backup of release 12.
            if (json.has("folders_in")) foldersOf(json.getJSONArray("folders_in")) else emptyList(),
        )
    }

    private fun foldersOf(paths: JSONArray): List<String> =
        (0 until paths.length()).map { paths.getString(it) }.filter(::isFolder)

    /** Only what can be left out: a folder the app looks into, without a way out of it. */
    private fun isFolder(path: String): Boolean =
        (path.startsWith("Music/") || path.startsWith("Download/")) &&
            path.endsWith("/") &&
            path.split('/').none { it == ".." }

    /** [song] as JSON, as it stands in the file and in the row of a waiting one. */
    internal fun songJson(song: BackupSong): JSONObject =
        JSONObject()
            .put("folder", song.folder)
            .put("name", song.name)
            .put("size", song.size)
            .put("duration", song.durationMs)
            .apply {
                song.title?.let { put("title", it) }
                song.artist?.let { put("artist", it) }
                if (song.leftOut) put("left_out", true)
                song.identity?.let { put("identity", it) }
                if (song.ownCover) put("own_cover", true)
                song.tempo?.let { put("tempo", it.toLong()) }
                if (song.noes.isNotEmpty()) put("noes", JSONArray(song.noes.map(::noJson)))
                if (song.pairs.isNotEmpty()) put("pairs", JSONArray(song.pairs))
            }

    /** The song [json] stands for; what this version cannot read of it is left out. */
    internal fun songOf(json: JSONObject): BackupSong {
        val noes = if (json.has("noes")) json.getJSONArray("noes") else JSONArray()
        val pairs = if (json.has("pairs")) json.getJSONArray("pairs") else JSONArray()
        return BackupSong(
            json.getString("folder"),
            json.getString("name"),
            json.getLong("size"),
            json.getLong("duration"),
            json.text("title"),
            json.text("artist"),
            json.has("left_out") && json.getBoolean("left_out"),
            json.text("identity")?.takeIf { identityFromJson(it) != null },
            json.has("own_cover") && json.getBoolean("own_cover"),
            if (json.has("tempo")) json.getLong("tempo").takeIf { it in TEMPO }?.toUInt() else null,
            (0 until noes.length()).mapNotNull { noOf(noes.getJSONObject(it)) },
            (0 until pairs.length()).map { pairs.getInt(it) },
        )
    }

    internal fun noJson(no: BackupNo): JSONObject =
        JSONObject()
            .put("item", no.item.name)
            .put("value", no.value ?: JSONObject.NULL)
            .put("said", no.said)

    /** Null for an item only a newer version has. */
    internal fun noOf(json: JSONObject): BackupNo? {
        val name = json.getString("item")
        val item = SuggestionItem.entries.firstOrNull { it.name == name } ?: return null
        return BackupNo(item, json.text("value"), json.getString("said"))
    }

    private fun JSONObject.text(name: String): String? = if (isNull(name)) null else getString(name)
}
