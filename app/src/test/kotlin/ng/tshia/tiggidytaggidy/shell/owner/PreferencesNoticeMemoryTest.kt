package ng.tshia.tiggidytaggidy.shell.owner

import android.app.Application
import ng.tshia.tiggidytaggidy.library.FileStamp
import ng.tshia.tiggidytaggidy.library.SuggestionItem
import ng.tshia.tiggidytaggidy.library.SuggestionKind
import ng.tshia.tiggidytaggidy.library.WaitingKind
import ng.tshia.tiggidytaggidy.library.WriteMode
import ng.tshia.tiggidytaggidy.shell.TestRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * What the notice keeps in its preferences file survives the end of the process and a restart of
 * the phone: the day is not counted again from nothing and what was announced is not new again.
 */
@RunWith(RobolectricTestRunner::class)
class PreferencesNoticeMemoryTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("suggestion_notice", 0)
    private val day = 24L * 60 * 60 * 1000

    @Test
    fun theTimeAndTheKeysComeBackFromAnotherInstance() {
        assertEquals(0L, PreferencesNoticeMemory(prefs).lastAnnounced)
        assertEquals(emptySet<String>(), PreferencesNoticeMemory(prefs).known)
        assertTrue(PreferencesNoticeMemory(prefs).store(1_800_000_000_000L, setOf("b2", "a1")))
        val again = PreferencesNoticeMemory(prefs)
        assertEquals(1_800_000_000_000L, again.lastAnnounced)
        assertEquals(setOf("a1", "b2"), again.known)
    }

    @Test
    fun aRestartKeepsTheDayAndWhatWasAnnounced() {
        var clock = 1_800_000_000_000L
        val rows =
            (1..2).map {
                WaitingKind(
                    TestRows.uri(it),
                    FileStamp(1, 2, 3),
                    SuggestionItem.ALBUM,
                    SuggestionKind.FILLS,
                )
            }
        val notifier = FakeNotifier()
        fun notice() =
            SuggestionNotice(
                PreferencesNoticeMemory(prefs),
                { rows },
                { WriteMode.MANUAL },
                { false },
                { rows.map { it.uri }.toSet() },
                notifier,
                { clock },
            )
        assertEquals(NoticeOutcome.ANNOUNCED, notice().runEnded())
        // The phone restarts: new objects over the same file.
        clock += day / 2
        assertEquals(NoticeOutcome.NOTHING_NEW, notice().runEnded())
        assertEquals(listOf(2), notifier.announced)
    }
}
