package ng.tshia.tiggidytaggidy.shell.wrapup

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.library.QueueDatabase

/** The Wrap-Up as it stands, and where its card is: [inLog], [aboveSongs] (SPEC-wrap-up 13, 14). */
data class WrapUpState(val wrapUp: WrapUp, val inLog: Boolean, val aboveSongs: Boolean)

/** The Wrap-Up of today from the facts [read] gives, with the days of [zone]. */
internal fun wrapUpOn(today: LocalDate, zone: ZoneId, read: (WrapSpan) -> WrapFacts): WrapUp {
    val span = wrapSpanOn(today)
    return wrapUp(span, today, zone, read(span))
}

/**
 * The state holder of the Wrap-Up, without Compose. It is worked out anew each time one of its
 * places comes to the front ([reload]); nothing runs in between. [opened] is said when the pages
 * are on screen: from 21 June to 5 July that is remembered and [takeNoticeAway] is called, with an
 * interim result nothing is (SPEC-wrap-up 15).
 */
class WrapUpController(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val read: (WrapSpan) -> WrapFacts,
    private val store: WrapUpStore,
    private val takeNoticeAway: () -> Unit = {},
    private val today: () -> LocalDate = LocalDate::now,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val now = MutableStateFlow<WrapUpState?>(null)
    private val oneAtATime = Mutex()

    /** Null until it was worked out for the first time. */
    val state: StateFlow<WrapUpState?> = now

    fun reload() {
        scope.launch { build() }
    }

    /** The pages are on screen. */
    fun opened() {
        scope.launch {
            val span = wrapSpanOn(today())
            if (span.finished) {
                withContext(io) { store.seen = span.year }
                takeNoticeAway()
            }
            build()
        }
    }

    /** "Later" on the card above the songs: not again this year; the log still has it. */
    fun later() {
        val shown = now.value ?: return
        now.value = shown.copy(aboveSongs = false)
        scope.launch(io) { store.later = shown.wrapUp.span.year }
    }

    private suspend fun build() = oneAtATime.withLock {
        try {
            now.value =
                withContext(io) {
                    val day = today()
                    val wrapUp = wrapUpOn(day, zone(), read)
                    val year = wrapUp.span.year
                    WrapUpState(
                        wrapUp,
                        inLog = wrapUp.worthALook && wrapUp.span.announcedOn(day),
                        aboveSongs =
                            wrapUp.span.finished &&
                                wrapUp.worthALook &&
                                store.seen != year &&
                                store.later != year,
                    )
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // What was shown stays; the next time a place comes to the front tries again.
            Log.w("WrapUp", "the Wrap-Up could not be worked out: $e", e)
        }
    }
}

/** The controller on the real index, counts and notification. */
fun wrapUpController(
    context: Context,
    scope: CoroutineScope,
    io: CoroutineDispatcher = Dispatchers.IO,
): WrapUpController {
    val app = context.applicationContext
    val reader = WrapUpReader(QueueDatabase.shared(app))
    return WrapUpController(
        scope,
        io,
        reader::facts,
        wrapUpStore(app),
        WrapUpNotifier(app)::cancel,
    )
}

/** Holds the [WrapUpController] across a turn of the screen. */
class WrapUpViewModel(application: Application) : AndroidViewModel(application) {
    val controller = wrapUpController(application, viewModelScope)
}
