package ng.tshia.tiggidytaggidy.backup

import android.net.Uri
import androidx.core.net.toUri
import ng.tshia.tiggidytaggidy.core.KeptPair
import ng.tshia.tiggidytaggidy.core.identityFromJson
import ng.tshia.tiggidytaggidy.core.identityToJson
import ng.tshia.tiggidytaggidy.cover.CoverMemory
import ng.tshia.tiggidytaggidy.cover.CoverRecalled
import ng.tshia.tiggidytaggidy.duplicates.KeptDuplicates
import ng.tshia.tiggidytaggidy.identify.IdentityMemory
import ng.tshia.tiggidytaggidy.identify.Recalled
import ng.tshia.tiggidytaggidy.library.Declined
import ng.tshia.tiggidytaggidy.library.DeclinedNo
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.LeftOut
import ng.tshia.tiggidytaggidy.library.LeftOutSong
import ng.tshia.tiggidytaggidy.library.NoOf
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.pipeline.OwnersWord
import ng.tshia.tiggidytaggidy.tempo.TempoMemory
import org.json.JSONObject

/** What applying a song's decisions came to. */
data class AppliedSong(
    /** What a turn that has the song now must find again when it ends; null: nothing changed. */
    val word: OwnersWord?,
    /** The queue's songs that left with it (itself, or none). */
    val gone: List<Uri>,
)

/**
 * What the app remembers of the owner's decisions per song (SPEC-backup 1, 3): read for a backup,
 * and put back for a file of another phone, with a [RestoreStep] for everything that changed.
 */
class SongDecisions(private val db: QueueDatabase) {
    private val leftOut = LeftOut(db)
    private val identities = IdentityMemory(db)
    private val covers = CoverMemory(db)
    private val tempos = TempoMemory(db)
    private val declined = Declined(db)
    private val duplicates = KeptDuplicates(db)
    private val steps = RestoreSteps(db)

    /**
     * The decisions about [files], one entry for each that has any. What is remembered for an older
     * state of a file is not the owner's word about this one and stays out.
     */
    fun read(files: List<PhoneFile>): List<BackupSong> {
        val out = leftOut.songs().associateBy { it.uri }
        val found = identities.found()
        val kept = covers.keptByOwner()
        val owners = tempos.owners()
        val noes = declined.all().groupBy { it.uri }
        val pairs = pairsAmong(files)
        return files.mapNotNull { file ->
            val song =
                BackupSong(
                    file.folder,
                    file.name,
                    file.stamp.size,
                    file.durationMs,
                    title = out[file.uri]?.title,
                    artist = out[file.uri]?.artist,
                    leftOut = file.uri in out,
                    identity =
                        found[file.uri]
                            ?.takeIf { it.first == file.stamp }
                            ?.let { identityToJson(it.second) },
                    ownCover = kept[file.uri] == file.stamp,
                    tempo = owners[file.uri]?.takeIf { it.first == file.stamp }?.second,
                    noes =
                        noes[file.uri].orEmpty().map { BackupNo(it.item, it.value, it.fileSaid) },
                    pairs = pairs[file.uri.toString()].orEmpty(),
                )
            song.takeIf { it.says }
        }
    }

    /** The numbers of the pairs each of [files] is in, of those the owner keeps both of. */
    private fun pairsAmong(files: List<PhoneFile>): Map<String, List<Int>> {
        val here = files.mapTo(HashSet()) { it.uri.toString() }
        return duplicates
            .all()
            .filter { it.a in here && it.b in here }
            .flatMapIndexed { number, pair -> listOf(pair.a to number, pair.b to number) }
            .groupBy({ it.first }, { it.second })
    }

    private val BackupSong.says: Boolean
        get() =
            leftOut ||
                identity != null ||
                ownCover ||
                tempo != null ||
                noes.isNotEmpty() ||
                pairs.isNotEmpty()

    /**
     * Puts what the backup says of [song] in the place of what is remembered for the file at [uri]
     * with [stamp], inside the caller's transaction. The owner's cover is only taken for the file
     * it was chosen in: one of another size may have another picture.
     */
    fun apply(song: BackupSong, uri: Uri, stamp: FileStamp): AppliedSong {
        val identity = song.identity?.let(::identityFromJson)
        val before = (identities.recall(uri, stamp) as? Recalled.Found)?.identity
        val newIdentity = identity != null && identity != before
        if (identity != null && newIdentity) {
            identities.remember(uri, stamp, Recalled.Found(identity))
            step(StepKind.IDENTITY, uri, before?.let(::identityToJson), identityToJson(identity))
        }
        val hadCover = covers.recall(uri, stamp) is CoverRecalled.KeptByOwner
        val newCover = song.ownCover && song.size == stamp.size && !hadCover
        if (newCover) {
            covers.remember(uri, stamp, CoverRecalled.KeptByOwner)
            step(StepKind.OWN_COVER, uri, null, stamp.text())
        }
        val hadTempo = tempos.recall(uri, stamp).owners
        val newTempo = song.tempo != null && song.tempo != hadTempo
        if (song.tempo != null && newTempo) {
            tempos.rememberOwners(uri, stamp, song.tempo)
            step(StepKind.TEMPO, uri, hadTempo?.toString(), song.tempo.toString())
        }
        addNoes(song, uri)
        keepPairs(song, uri)
        return AppliedSong(
            OwnersWord(stamp, identity ?: before, hadCover || newCover, song.tempo ?: hadTempo)
                .takeIf { newIdentity || newCover || newTempo },
            leaveOut(song, uri),
        )
    }

    private fun addNoes(song: BackupSong, uri: Uri) {
        val there = declined.of(uri)
        for (no in song.noes) {
            if (DeclinedNo(uri, no.item, no.said, no.value) in there) continue
            // A no holds for what the file said; the one there for the same value gives way.
            val old = there.firstOrNull { it.item == no.item && it.value == no.value }
            declined.decline(uri, no.item, no.value, no.said)
            step(
                StepKind.NO,
                uri,
                old?.let { BackupCodec.noJson(BackupNo(it.item, it.value, it.fileSaid)) }
                    ?.toString(),
                BackupCodec.noJson(no).toString(),
            )
        }
    }

    /**
     * The song at [uri] is one of each of its pairs. The pair is kept as soon as the other one was
     * found, too, now or when it arrives; until then the restore remembers this one.
     */
    private fun keepPairs(song: BackupSong, uri: Uri) {
        for (number in song.pairs) {
            val others = steps.all(StepKind.HALF_KEPT).filter { it.after == "$number" }
            for (other in others) {
                val (a, b) = listOf(other.key, uri.toString()).sorted()
                if (a == b || KeptPair(a, b) in duplicates.all()) continue
                duplicates.keep(listOf(a.toUri(), b.toUri()))
                steps.add(RestoreStep(StepKind.KEPT, a, after = b))
            }
            step(StepKind.HALF_KEPT, uri, null, "$number")
        }
    }

    private fun leaveOut(song: BackupSong, uri: Uri): List<Uri> {
        if (!song.leftOut || leftOut.songs().any { it.uri == uri }) return emptyList()
        step(StepKind.SONG, uri, null, null)
        return leftOut.leaveOutSong(LeftOutSong(uri, song.title ?: song.name, song.artist))
    }

    private fun step(kind: StepKind, uri: Uri, before: String?, after: String?) =
        steps.add(RestoreStep(kind, uri.toString(), before, after))

    /**
     * Takes [step] back unless what it is about has changed since (SPEC-backup 15), inside the
     * caller's transaction. Says whether the app has to look at the song again.
     */
    fun takeBack(step: RestoreStep): Boolean {
        val uri = step.key.toUri()
        val after = step.after.orEmpty()
        when (step.kind) {
            StepKind.SONG -> leftOut.takeInSong(uri)
            StepKind.IDENTITY -> {
                val restored = identityFromJson(after) ?: return false
                return identities.exchange(uri, restored, step.before?.let(::identityFromJson))
            }
            // Only for the file as it was: a cover the owner chose since looks the same here.
            StepKind.OWN_COVER -> {
                if (covers.keptByOwner()[uri]?.text() != after) return false
                covers.forget(uri)
                return true
            }
            StepKind.TEMPO ->
                after.toUIntOrNull()?.let {
                    tempos.exchangeOwners(uri, it, step.before?.toUIntOrNull())
                }
            StepKind.NO -> takeBackNo(uri, step)
            StepKind.KEPT -> duplicates.askAgain(KeptPair(step.key, after))
            else -> error("${step.kind} is not about a song")
        }
        return false
    }

    private fun takeBackNo(uri: Uri, step: RestoreStep) {
        val no = BackupCodec.noOf(JSONObject(step.after.orEmpty())) ?: return
        val which = NoOf.Given(no.value)
        if (Declined.takeBackIn(db.writableDatabase, uri, no.item, no.said, which) == 0) return
        val old = step.before?.let { BackupCodec.noOf(JSONObject(it)) } ?: return
        declined.decline(uri, old.item, old.value, old.said)
    }

    private fun FileStamp.text() = "$size/$dateModified/$generationModified"
}
