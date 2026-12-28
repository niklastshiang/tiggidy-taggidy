package ng.tshia.tiggidytaggidy.pipeline

import android.content.Context
import android.net.Uri
import ng.tshia.tiggidytaggidy.library.LibraryWorkerFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The process-wide holder of the doors and the songs that wait for LRCLIB (library-35). */
@RunWith(RobolectricTestRunner::class)
class ServiceDoorsTest {
    private var now = 1_000_000L
    private val minutes = 60_000L
    private val doors = ServiceDoors(ServiceBreaker { now })

    /** One request of [service] that ends as [raw] says (null: an answer). */
    private fun ask(service: Service, raw: String?, during: () -> Unit = {}) =
        doors.breaker.guard<String?>(service, { it }, { it }) {
            during()
            raw
        }

    @Test
    fun aDoorThatIsOpenHasNoTimeAndNothingIsClosed() {
        assertNull(doors.breaker.closedForMs(Service.LRCLIB))
        assertEquals(emptyList<ClosedDoor>(), doors.closed())
        ask(Service.LRCLIB, null)
        assertNull(doors.breaker.closedForMs(Service.LRCLIB))
    }

    @Test
    fun aClosedDoorSaysHowLongItStaysClosedAndWhyAndNothingMore() {
        ask(Service.LRCLIB, "HTTP 503 for https://lrclib.net/api/get?track_name=Secret+Title")
        assertEquals(ServiceBreaker.HOLD_MS, doors.breaker.closedForMs(Service.LRCLIB))
        assertEquals(
            listOf(ClosedDoor(Service.LRCLIB, "HTTP 503", ServiceBreaker.HOLD_MS)),
            doors.closed(),
        )
        now += 4 * minutes
        assertEquals(
            ServiceBreaker.HOLD_MS - 4 * minutes,
            doors.breaker.closedForMs(Service.LRCLIB),
        )
        // Another service is untouched, and the list follows the order of the services.
        ask(Service.ACOUSTID, "HTTP 429")
        assertEquals(
            listOf(Service.ACOUSTID, Service.LRCLIB),
            doors.closed().map { it.service },
        )
        assertNull(doors.breaker.closedForMs(Service.MUSICBRAINZ))
    }

    @Test
    fun whenTheHoldIsOverTheProbeIsDueAndTheDoorCountsAsOpenUntilTheProbeGoes() {
        ask(Service.LRCLIB, "HTTP 503")
        now += ServiceBreaker.HOLD_MS
        assertNull(doors.breaker.closedForMs(Service.LRCLIB))
        assertEquals(emptyList<ClosedDoor>(), doors.closed())
    }

    @Test
    fun whileTheProbeIsOnItsWayTheDoorIsClosedWithNoTimeLeft() {
        ask(Service.LRCLIB, "HTTP 503")
        now += ServiceBreaker.HOLD_MS
        var during: Long? = -1
        ask(Service.LRCLIB, "HTTP 503") { during = doors.breaker.closedForMs(Service.LRCLIB) }
        assertEquals(0L, during)
    }

    @Test
    fun aNewRunOpensTheDoorForOneProbe() {
        ask(Service.LRCLIB, "HTTP 503")
        doors.breaker.reset()
        assertNull(doors.breaker.closedForMs(Service.LRCLIB))
        assertEquals(emptyList<ClosedDoor>(), doors.closed())
    }

    @Test
    fun theSongsWaitingForLyricsAreCounted() {
        val a = Uri.parse("content://media/external/audio/media/1")
        val b = Uri.parse("content://media/external/audio/media/2")
        assertEquals(0, doors.songsWaitingForLyrics())
        doors.lyricsLater.add(a)
        doors.lyricsLater.add(a)
        doors.lyricsLater.add(b)
        assertEquals(2, doors.songsWaitingForLyrics())
        doors.lyricsLater.remove(a)
        assertEquals(1, doors.songsWaitingForLyrics())
        doors.lyricsLater.clear()
        assertEquals(0, doors.songsWaitingForLyrics())
    }

    @Test
    fun everyFactoryOfTheProcessUsesTheSameDoors() {
        val context: Context = RuntimeEnvironment.getApplication()
        val first = LibraryWorkerFactory(context)
        val second = LibraryWorkerFactory(context)
        assertSame(ServiceDoors.shared, first.doors)
        assertSame(first.doors, second.doors)
        assertSame(ServiceDoors.shared.lyricsLater, first.lyricsLater)
        assertTrue(first.doors.breaker === second.doors.breaker)
    }
}
