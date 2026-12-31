package ng.tshia.tiggidytaggidy.shell.wrapup

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ng.tshia.tiggidytaggidy.library.QueueDatabase
import ng.tshia.tiggidytaggidy.shell.setup.setupStore

/** The next 21 June, 10:00, after [now]. */
internal fun nextNotice(now: ZonedDateTime): ZonedDateTime {
    val thisYear = WRAP_UP_DAY.atYear(now.year).atTime(NOTICE_AT).atZone(now.zone)
    return if (thisYear > now) thisYear
    else WRAP_UP_DAY.atYear(now.year + 1).atTime(NOTICE_AT).atZone(now.zone)
}

private val NOTICE_AT: LocalTime = LocalTime.of(10, 0)

/** Asks for the one job that shows the notification (SPEC-wrap-up 15). */
class WrapUpScheduler(private val workManager: WorkManager) {
    /** One that waits already stays, also one that is late because the phone was off. */
    fun enqueue(now: ZonedDateTime = ZonedDateTime.now()) {
        workManager.enqueueUniqueWork(
            WORK,
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<WrapUpWorker>()
                .setInitialDelay(Duration.between(now, nextNotice(now)))
                .build(),
        )
    }

    companion object {
        /** Unique name of the work. */
        const val WORK = "wrap-up"
    }
}

/** Decides whether the notification is shown, and shows it once a year. */
class WrapUpNotice(
    private val store: WrapUpStore,
    private val setupFinished: () -> Boolean,
    private val read: (WrapSpan) -> WrapFacts,
    private val announce: () -> Boolean,
) {
    /** Whether the notification was shown on [today]. */
    fun tell(today: LocalDate, zone: ZoneId): Boolean {
        val span = wrapSpanOn(today)
        val year = span.year
        if (!span.finished || !setupFinished()) return false
        if (store.seen == year || store.told == year) return false
        if (!wrapUpOn(today, zone, read).worthALook || !announce()) return false
        store.told = year
        return true
    }
}

/**
 * The job of 21 June. It ends in success whatever comes of it: the next start of the app asks for
 * next year's.
 */
class WrapUpWorker(
    context: Context,
    params: WorkerParameters,
    private val notice: () -> WrapUpNotice,
    private val now: () -> ZonedDateTime = ZonedDateTime::now,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        try {
            withContext(Dispatchers.IO) {
                val at = now()
                notice().tell(at.toLocalDate(), at.zone)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("WrapUp", "the Wrap-Up could not be announced: $e", e)
        }
        return Result.success()
    }
}

/** Builds [WrapUpWorker] on the real index, counts and notification. */
class WrapUpWorkerFactory(private val context: Context) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        if (workerClassName != WrapUpWorker::class.java.name) return null
        return WrapUpWorker(
            appContext,
            workerParameters,
            {
                WrapUpNotice(
                    wrapUpStore(context),
                    { setupStore(context).finished },
                    WrapUpReader(QueueDatabase.shared(context))::facts,
                    WrapUpNotifier(context)::announce,
                )
            },
        )
    }
}
