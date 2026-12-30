package ng.tshia.tiggidytaggidy.backup

import android.net.Uri
import androidx.core.database.sqlite.transaction
import androidx.core.net.toUri
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.identify.AcoustIdKeys
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LeftOut
import ng.tshia.tiggidytaggidy.library.MediaSource
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.library.SongQueue
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.library.parentFolder
import ng.tshia.tiggidytaggidy.pipeline.OwnersWord
import ng.tshia.tiggidytaggidy.pipeline.OwnersWords
import ng.tshia.tiggidytaggidy.shell.settings.SettingsStore
import ng.tshia.tiggidytaggidy.tempo.TempoMemory

/** What restoring a backup would do on this phone now (SPEC-backup 12). */
data class RestorePreview(
    /** The folders left out, each with whether songs lie in it. */
    val folders: Map<String, Boolean>,
    /** The songs left out by themselves, and how many of them are here. */
    val leftOutSongs: Int,
    val leftOutFound: Int,
    val found: Int,
    val notFound: Int,
    /** The settings of the backup this version does not know. */
    val unknownSettings: Int,
    /** The mode it brings; null when the backup does not say. */
    val mode: WriteMode?,
    val connected: Boolean,
    val withKey: Boolean,
    /** The folders that would be taken in (SPEC-folders 13). */
    val foldersIn: List<String> = emptyList(),
)

/** What the last restore left to do or to take back (SPEC-backup 17). */
data class RestoreLeft(
    val head: BackupHead,
    val openFolders: List<String>,
    /** The names of the songs that are not here yet. */
    val waiting: List<String>,
    /** AcoustID was connected and is not here. */
    val connect: Boolean,
)

/** What came of restoring: the songs that left the queue with what is left out. */
data class Restored(val gone: List<Uri>)

/**
 * Brings the owner's decisions from a backup to this phone (SPEC-backup 11 to 15). Blocking: called
 * off the main thread. Nothing here touches a music file.
 */
class Restore(
    private val database: QueueDatabase,
    private val media: MediaSource,
    private val store: SettingsStore,
    private val settings: BackupSettings,
    private val keys: AcoustIdKeys,
    private val words: OwnersWords = OwnersWords.PROCESS,
) {
    private val steps = RestoreSteps(database)
    private val waiting = AwaitedSongs(database)
    private val decisions = SongDecisions(database)
    private val leftOut = LeftOut(database)
    private val queue = SongQueue(database)
    private val identities = IdentityMemory(database)
    private val covers = CoverMemory(database)
    private val tempos = TempoMemory(database)

    /** The contents of a backup of this phone now; null when the songs cannot be read. */
    fun contents(withKey: Boolean): BackupContent? {
        val files = phoneFiles(media) ?: return null
        val key = keys.userKey
        return BackupContent(
            settings.read(),
            leftOut.folders(),
            decisions.read(files),
            connected = key != null,
            key = key?.takeIf { withKey },
            foldersIn = leftOut.taken(),
        )
    }

    /** What restoring [content] would do; null when the songs cannot be read. */
    fun preview(content: BackupContent): RestorePreview? {
        val files = phoneFiles(media) ?: return null
        val songs = findSongs(content.songs, files).found
        val found = songs.size
        return RestorePreview(
            content.folders.associateWith { it.holdsAnyOf(files) },
            content.songs.count { it.leftOut },
            songs.keys.count { it.leftOut },
            found,
            content.songs.size - found,
            content.settings.size - settings.known(content.settings).size,
            settings.known(content.settings)[BackupSettings.MODE]?.let {
                WriteMode.valueOf(it.uppercase())
            },
            content.connected,
            content.key != null,
            newlyTaken(content),
        )
    }

    /** What [content] takes in that is not left out here: a backup takes nothing back in. */
    private fun newlyTaken(content: BackupContent): List<String> {
        val here = leftOut.choices()
        return content.foldersIn.filterNot(here::leavesOut)
    }

    private fun String.holdsAnyOf(files: List<PhoneFile>) = files.any { it.folder.startsWith(this) }

    /**
     * Restores [content] of the backup [head]; null, and nothing changed, when the songs cannot be
     * read or the mode cannot be stored.
     */
    fun restore(head: BackupHead, content: BackupContent): Restored? {
        val files = phoneFiles(media) ?: return null
        val before = settings.read()
        val wanted = settings.known(content.settings)
        val open = content.folders.filterNot { it.holdsAnyOf(files) }
        // Before anything else: from here on nothing is written into the songs of such a folder,
        // which may lie here under another name.
        if (open.isNotEmpty() && store.writeMode == WriteMode.AUTOMATIC && !store.holdMode()) {
            return null
        }
        val found = findSongs(content.songs, files)
        val said = LinkedHashMap<Uri, OwnersWord>()
        val gone = mutableListOf<Uri>()
        database.writableDatabase.transaction {
            steps.clear()
            steps.add(RestoreStep(StepKind.BACKUP, "${head.created}", after = "${head.version}"))
            steps.add(RestoreStep(StepKind.PENDING, ""))
            if (content.connected) steps.add(RestoreStep(StepKind.CONNECTED, ""))
            for ((name, value) in wanted) {
                steps.add(RestoreStep(StepKind.SETTING, name, before[name], value))
            }
            gone += restoreTaken(content)
            val there = leftOut.folders().toSet()
            for (folder in content.folders) {
                if (folder !in there) steps.add(RestoreStep(StepKind.FOLDER, folder))
                gone += leftOut.leaveOutFolder(folder)
            }
            for (folder in open) steps.add(RestoreStep(StepKind.OPEN_FOLDER, folder))
            for ((song, file) in found.found) {
                val applied = decisions.apply(song, file.uri, file.stamp)
                applied.word?.let { said[file.uri] = it }
                gone += applied.gone
            }
            waiting.replace(content.songs.filter { it !in found.found && it !in found.unclear })
            requeue(said)
        }
        followFiles(said)
        applySettings()
        content.key?.let(::takeKey)
        return Restored(gone.distinct())
    }

    /**
     * The folders taken in, before the folders around them are left out, so that their songs stay
     * in the queue (SPEC-folders 13). Returns the songs that left it with those that are not in the
     * backup and lie in a folder it leaves out.
     */
    private fun restoreTaken(content: BackupContent): List<Uri> {
        val new = newlyTaken(content)
        val taken = leftOut.taken()
        for (folder in new - taken.toSet()) {
            steps.add(RestoreStep(StepKind.FOLDER_IN, folder, after = folder))
            leftOut.keepTaken(folder)
        }
        return taken
            .filter { it !in content.foldersIn && content.folders.any(it::startsWith) }
            .flatMap { folder ->
                steps.add(RestoreStep(StepKind.FOLDER_IN, folder, before = folder))
                leftOut.forgetTaken(folder)
            }
    }

    /** Takes [step] back; one the owner has since left something out around stays taken in. */
    private fun takeBackTaken(step: RestoreStep) {
        val around = parentFolder(step.key)
        if (step.before != null) {
            leftOut.keepTaken(step.key)
        } else if (around == null || !leftOut.choices().leavesOut(around)) {
            leftOut.forgetTaken(step.key)
        }
    }

    /** Puts the songs of [said] back in the queue, counted, for a run that has one of them now. */
    private fun requeue(said: Map<Uri, OwnersWord>) {
        for ((uri, word) in said) {
            // Before the counter goes up: a turn that sees it changed finds the word.
            words.keep(uri, word)
            queue.requeueIn(database.writableDatabase, uri)
        }
    }

    /**
     * A run may have written a song between the read of its stamp and the end of the transaction:
     * what was restored goes along to the file as it is now.
     */
    private fun followFiles(said: Map<Uri, OwnersWord>) {
        if (said.isEmpty()) return
        val now = phoneFiles(media)?.associate { it.uri to it.stamp } ?: return
        for ((uri, word) in said) {
            val stamp = now[uri] ?: continue
            if (stamp != word.stamp) follow(uri, word.stamp, stamp)
        }
    }

    private fun follow(uri: Uri, before: FileStamp, after: FileStamp) {
        identities.follow(uri, before, after)
        covers.follow(uri, before, after)
        tempos.follow(uri, before, after)
        words.follow(uri, before, after)
    }

    /**
     * Applies the settings of a restore, the mode last; at the start of the app those of one that a
     * dying process left half done. Does nothing when none is.
     */
    fun applySettings() {
        if (steps.all(StepKind.PENDING).isEmpty()) return releaseWhenSettled()
        for (step in steps.all(StepKind.SETTING)) {
            val value = step.after ?: continue
            val automatic = WriteMode.AUTOMATIC.name.lowercase()
            if (
                step.key == BackupSettings.MODE && value == automatic && openFolders().isNotEmpty()
            ) {
                store.holdMode()
            } else {
                settings.set(step.key, value)
            }
        }
        steps.forget(StepKind.PENDING, "")
        releaseWhenSettled()
    }

    private fun takeKey(key: String) {
        if (keys.userKey != null) return
        keys.connected(key)
        steps.add(RestoreStep(StepKind.KEY, "", after = BackupCodec.sha256(key)))
        // As when the owner connects it himself (SPEC-identify, rule 8).
        identities.newChanceForNotFound()
    }

    /** One the owner took back in on the page "Folders" is not open any more. */
    private fun openFolders(): List<String> {
        val open = steps.all(StepKind.OPEN_FOLDER).map { it.key }
        return if (open.isEmpty()) open else open.intersect(leftOut.folders().toSet()).toList()
    }

    private fun releaseWhenSettled() {
        if (openFolders().isEmpty()) store.releaseMode()
    }

    /** What the last restore left to do; null when there was none, or it was taken back. */
    fun left(): RestoreLeft? {
        val backup = steps.all(StepKind.BACKUP).singleOrNull() ?: return null
        val head = BackupHead(backup.after ?: return null, backup.key.toLongOrNull() ?: 0)
        return RestoreLeft(
            head,
            openFolders(),
            waiting.names(),
            connect = steps.all(StepKind.CONNECTED).isNotEmpty() && keys.userKey == null,
        )
    }

    /**
     * Settles every open folder that has songs by now (SPEC-backup 11). An answer that says nothing
     * settles nothing. Says whether any was.
     */
    fun settleFolders(): Boolean {
        val open = openFolders()
        if (open.isEmpty()) {
            releaseWhenSettled()
            return false
        }
        val files = phoneFiles(media) ?: return false
        val there = open.filter { it.holdsAnyOf(files) }
        there.forEach { steps.forget(StepKind.OPEN_FOLDER, it) }
        releaseWhenSettled()
        return there.isNotEmpty()
    }

    /**
     * The open [folder] is [now] on this phone, which is left out in its place; null: it is gone,
     * and stays left out in case it comes back. Returns the songs that left the queue.
     */
    fun settle(folder: String, now: String?): List<Uri> {
        val gone =
            database.writableDatabase.transaction {
                steps.forget(StepKind.OPEN_FOLDER, folder)
                if (now == null) return@transaction emptyList()
                leftOut.takeInFolder(folder)
                steps.forget(StepKind.FOLDER, folder)
                // Also what was taken in inside it, as at the restore (SPEC-folders 13).
                val taken = leftOut.taken().filter { it.startsWith(now) }
                for (inside in taken) {
                    steps.add(RestoreStep(StepKind.FOLDER_IN, inside, before = inside))
                }
                if (now !in leftOut.folders()) steps.add(RestoreStep(StepKind.FOLDER, now))
                leftOut.leaveOutFolder(now) + taken.flatMap(leftOut::forgetTaken)
            }
        releaseWhenSettled()
        return gone
    }

    /** Takes the last restore back, but for what has changed since (SPEC-backup 15). */
    fun undo() {
        val done = steps.all()
        // The settings first: a process that dies in between leaves the steps, and the undo is
        // still there to be asked for again.
        for (step in done) {
            if (step.kind == StepKind.SETTING) takeBackSetting(step)
            if (step.kind == StepKind.KEY) takeBackKey(step)
        }
        database.writableDatabase.transaction {
            val again = mutableSetOf<Uri>()
            for (step in done.asReversed()) {
                when (step.kind) {
                    StepKind.FOLDER -> leftOut.takeInFolder(step.key)
                    StepKind.FOLDER_IN -> takeBackTaken(step)
                    StepKind.SONG,
                    StepKind.IDENTITY,
                    StepKind.OWN_COVER,
                    StepKind.TEMPO,
                    StepKind.NO,
                    StepKind.KEPT -> if (decisions.takeBack(step)) again += step.key.toUri()
                    StepKind.BACKUP,
                    StepKind.CONNECTED,
                    StepKind.PENDING,
                    StepKind.SETTING,
                    StepKind.OPEN_FOLDER,
                    StepKind.HALF_KEPT,
                    StepKind.KEY -> Unit
                }
            }
            for (uri in again) {
                words.drop(uri)
                queue.requeueIn(database.writableDatabase, uri)
            }
            waiting.replace(emptyList())
            steps.clear()
        }
        store.releaseMode()
    }

    private fun takeBackSetting(step: RestoreStep) {
        val before = step.before ?: return
        if (settings.now(step.key) == step.after) settings.set(step.key, before)
    }

    private fun takeBackKey(step: RestoreStep) {
        if (keys.userKey?.let(BackupCodec::sha256) == step.after) keys.clear()
    }
}
