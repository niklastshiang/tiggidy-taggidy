package ng.tshia.tiggidytaggidy.shell.song

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import ng.tshia.tiggidytaggidy.core.CoverInfo
import ng.tshia.tiggidytaggidy.core.Memory
import ng.tshia.tiggidytaggidy.library.DeclinedNo
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.NoOf
import ng.tshia.tiggidytaggidy.library.Song
import ng.tshia.tiggidytaggidy.library.Suggestion
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.pipeline.LookedUp
import ng.tshia.tiggidytaggidy.shell.TestRows
import ng.tshia.tiggidytaggidy.shell.index.IndexedSong
import ng.tshia.tiggidytaggidy.shell.index.LyricsStatus
import ng.tshia.tiggidytaggidy.shell.owner.Accepted
import ng.tshia.tiggidytaggidy.shell.owner.OwnersChoice
import ng.tshia.tiggidytaggidy.shell.owner.Saw
import ng.tshia.tiggidytaggidy.shell.owner.WayBack
import ng.tshia.tiggidytaggidy.shell.settings.SettingsSnapshot
import ng.tshia.tiggidytaggidy.shell.theme.TiggidyTheme
import org.junit.Rule

/**
 * The song view with a card "Suggestions" over a fake desk (the rows, and the answers of the two
 * taps): everything the card does with them, without a file. The real [AcceptSuggestions] over
 * built files is in `SongSuggestionsWriteTest`.
 */
abstract class SongSuggestionsBase {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    /** The song as the index holds it: a title with junk, no genre, no lyrics, a small cover. */
    protected var row: IndexedSong =
        TestRows.complete(1)
            .copy(
                title = "Nachtschicht (Official Video)",
                artist = "Die Platzhalter",
                album = "Neonreste",
                year = 2019u.toUShort(),
                genre = null,
                mood = null,
                bpm = 120u,
                lyrics = LyricsStatus.NONE,
                syncedLines = null,
                cover = CoverInfo(500u, 500u, "image/jpeg"),
            )
    protected val entry
        get() = Song(row.uri, "Music/", row.displayName, "audio/flac", 1L, 1L)

    /** The rows that wait; the test changes them, the next reading shows them. */
    protected val waiting = mutableListOf<Suggestion>()

    protected fun suggestion(
        item: SuggestionItem,
        kind: SuggestionKind,
        after: String,
        source: String? = null,
        ticked: Boolean = kind != SuggestionKind.DIFFERS,
        stamp: FileStamp = row.stamp,
    ) = Suggestion(row.uri, stamp, item, kind, null, after, source, ticked)

    protected fun name(title: String, artist: String? = null, source: String = "cleaning") =
        suggestion(
            SuggestionItem.NAME,
            SuggestionKind.MENDS,
            if (artist == null) """{"names":["$title",null]}"""
            else """{"names":["$title","$artist"]}""",
            source,
        )

    protected fun genre(vararg genres: String) =
        suggestion(
            SuggestionItem.GENRE,
            SuggestionKind.FILLS,
            genres.joinToString(",", "[", "]") { "\"$it\"" },
            "musicbrainz",
        )

    protected fun cover(key: String = "cover-1", source: String = "cover_archive") =
        suggestion(SuggestionItem.COVER, SuggestionKind.MENDS, key, source)

    protected fun lyrics(count: Int = 42, timed: Boolean = true) =
        suggestion(
            SuggestionItem.LYRICS,
            SuggestionKind.FILLS,
            """{"lines":[""" +
                (1..count).joinToString(",") {
                    """[${if (timed) it * 1000 else "null"},"Line $it"]"""
                } +
                """],"lrc":null}""",
            "lrclib",
        )

    protected fun year(value: String = "2016") =
        suggestion(SuggestionItem.YEAR, SuggestionKind.DIFFERS, value, "musicbrainz")

    /** What the desk was asked, and what it answers. */
    protected class Taps {
        val accepts = mutableListOf<Saw>()
        val declines = mutableListOf<Saw>()
        val stamps = mutableListOf<FileStamp>()
        var answer: Accepted = Accepted.Written(emptySet(), emptySet(), emptySet(), null)

        /** A tap waits here before it answers, when set. */
        var gate: CompletableDeferred<Unit>? = null
        var started = CompletableDeferred<Unit>()

        /** The desk fails with this (once) instead of answering. */
        var fail: Throwable? = null

        /** What the answer does to the rows (the real desk consumes the ones it wrote). */
        var onAnswer: () -> Unit = {}
    }

    /** What the desk was asked, in order: the sync of the memories, then the rows. */
    protected val synced = mutableListOf<String>()

    /** How often the rows were read. */
    protected var reads = 0

    /** What the file's own cover is, as bytes; null: none. */
    protected open val fileCover: ByteArray? = null

    /** The picture of cover bytes; a grey dot unless a test draws real ones. */
    protected open fun decodeCover(bytes: ByteArray): ImageBitmap? = ImageBitmap(1, 1)

    /** What no coroutine of the view caught. */
    protected val uncaught = mutableListOf<Throwable>()

    /** The bytes of the picture the owner picks from a file. */
    protected open val pickedPicture: ByteArray? = byteArrayOf(5)

    /** The settings the view reads; the mode is the one the sign of the automatic mode asks for. */
    protected var settings = SettingsSnapshot()

    /** What "Look for suggestions" does and answers; null: the view has no menu. */
    protected var lookup: (suspend (Song) -> LookedUp)? = null

    /** The noes the index's song holds, and what the way back is asked and answers. */
    protected val noes = mutableListOf<DeclinedNo>()

    protected val wayBackAsked = mutableListOf<Triple<FileStamp, SuggestionItem, String>>()

    /** Which no of the item each of those asks to take back. */
    protected val wayBackWhich = mutableListOf<NoOf>()
    protected var wayBackAnswer: WayBack = WayBack.Done(SuggestionItem.YEAR)
    protected var wayBackGate: CompletableDeferred<Unit>? = null

    /** What the way back does to the song's noes before it answers (the real one deletes one). */
    protected var wayBackEffect: (SuggestionItem) -> Unit = {}

    protected val taps = Taps()
    protected val kept = mutableListOf<OwnersChoice>()
    protected var undoWrittenAt: Long? = null

    protected val desk =
        SuggestionDesk(
            sync = { synced += "sync" },
            rows = { _, stamp ->
                synced += "rows"
                reads++
                waiting.filter { it.stamp == stamp }
            },
            keyOf = { if (it.item == SuggestionItem.COVER) "sha-" + it.after else it.after },
            picture = { if (it.item == SuggestionItem.COVER) byteArrayOf(1, 2, 3) else null },
            accept = { _, stamp, saw ->
                taps.accepts += saw
                taps.stamps += stamp
                taps.started.complete(Unit)
                taps.fail?.let {
                    taps.fail = null
                    throw it
                }
                taps.gate?.await()
                taps.onAnswer()
                taps.answer
            },
            declineAll = { _, stamp, saw ->
                taps.declines += saw
                taps.stamps += stamp
                taps.started.complete(Unit)
                taps.fail?.let {
                    taps.fail = null
                    throw it
                }
                taps.gate?.await()
                taps.onAnswer()
                taps.answer
            },
        )

    protected val controller by lazy {
        SongController(
            scope =
                CoroutineScope(
                    Dispatchers.Main.immediate +
                        CoroutineExceptionHandler { _, e -> uncaught += e },
                ),
            io = Dispatchers.Main.immediate,
            uri = row.uri,
            sources = SongSources({ row }, { entry }, { false }, { settings }),
            builder =
                SongStateBuilder(
                    undoWrittenAt = { undoWrittenAt },
                    declined = { uri -> noes.filter { it.uri == uri } },
                ) { _: Uri, _: FileStamp ->
                    Memory.New
                },
            covers =
                object : CoverSource {
                    override suspend fun cover(song: Song) = fileCover
                },
            decode = { bytes, _ -> decodeCover(bytes) },
            readPicture = { pickedPicture },
            keep = { choice, _ -> kept += choice },
            desk = desk,
            pictureSize = { CoverSize(1200, 1200) },
            lookup = lookup,
            wayBack = { _, stamp, item, said, which ->
                wayBackAsked += Triple(stamp, item, said)
                wayBackWhich += which
                wayBackGate?.await()
                wayBackEffect(item)
                wayBackAnswer
            },
        )
    }

    protected fun show(dark: Boolean = false, fontScale: Float = 1f) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TiggidyTheme(darkTheme = dark) {
                    // As the app's shell has it (TiggidyShell): the text takes its colour from it.
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SongRoute(controller, onBack = {}, onTop = true)
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    /** The rows changed on disk and the view reads the song again. */
    protected fun readAgain() {
        compose.runOnIdle { controller.show(1080) }
        compose.waitForIdle()
    }
}
