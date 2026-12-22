package ng.tshia.tiggidytaggidy.shell.status

import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The card's words in both languages (SPEC-status 15), as the table of texts gives them. */
@RunWith(RobolectricTestRunner::class)
class StatusTextsTest {
    private fun resources(locale: Locale): Resources {
        val configuration =
            Configuration(RuntimeEnvironment.getApplication().resources.configuration)
        configuration.setLocale(locale)
        return RuntimeEnvironment.getApplication()
            .createConfigurationContext(configuration)
            .resources
    }

    private val english = resources(Locale.ENGLISH)
    private val german = resources(Locale.GERMAN)

    private fun en(state: StatusCardState) = statusText(english, state) { "14:05" }!!

    private fun de(state: StatusCardState) = statusText(german, state) { "14:05" }!!

    private val states =
        listOf(
            StatusCardState.Paused,
            StatusCardState.Working(0, null),
            StatusCardState.Working(1, 1),
            StatusCardState.Working(3, 40),
            StatusCardState.WaitingForCharger(1, false),
            StatusCardState.WaitingForCharger(7, false),
            StatusCardState.WaitingForCharger(7, true),
            StatusCardState.WaitingForNetwork(1),
            StatusCardState.WaitingForNetwork(7),
            StatusCardState.Done(null, null),
            StatusCardState.Done(1_000L, null),
            StatusCardState.Done(1_000L, 1),
            StatusCardState.Done(1_000L, 11),
            StatusCardState.CannotTell,
        )

    @Test
    fun theEnglishTextsAreThoseOfTheTable() {
        assertEquals(
            StatusText(
                "Paused",
                "Until the permissions above are allowed, the app does no work at all, not even looking for new songs.",
                false,
            ),
            en(StatusCardState.Paused),
        )
        assertEquals(
            StatusText("Working on songs", "3 of 40 songs done.", false),
            en(StatusCardState.Working(3, 40)),
        )
        assertEquals("1 of 1 song done.", en(StatusCardState.Working(1, 1)).sentence)
        assertEquals(
            "Looking at which songs need work.",
            en(StatusCardState.Working(0, null)).sentence,
        )
        assertEquals(
            StatusText(
                "Waiting for the charger",
                "7 songs wait. Lookups, timing, BPM and the quality check happen only while the phone charges.",
                true,
            ),
            en(StatusCardState.WaitingForCharger(7, false)),
        )
        assertTrue(
            en(StatusCardState.WaitingForCharger(1, false)).sentence.startsWith("1 song waits."),
        )
        assertEquals(
            "Waiting for the charger and a network without a data limit",
            en(StatusCardState.WaitingForCharger(7, true)).title,
        )
        assertEquals(
            StatusText(
                "Waiting for a network without a data limit",
                "7 songs wait. The app goes on when Wi-Fi is there.",
                false,
            ),
            en(StatusCardState.WaitingForNetwork(7)),
        )
        assertEquals(
            StatusText(
                "Everything is done",
                "Last looked at 14:05. Next look in about 11 minutes.",
                false,
            ),
            en(StatusCardState.Done(1_000L, 11)),
        )
        assertEquals(
            "Last looked at 14:05. Next look in about 1 minute.",
            en(StatusCardState.Done(1_000L, 1)).sentence,
        )
        assertEquals("Last looked at 14:05.", en(StatusCardState.Done(1_000L, null)).sentence)
        assertEquals("The app has not looked yet.", en(StatusCardState.Done(null, 5)).sentence)
        assertEquals(
            StatusText(
                "Cannot tell what the app is doing",
                "Look at What the app is doing in the settings.",
                false,
            ),
            en(StatusCardState.CannotTell),
        )
    }

    @Test
    fun theGermanTextsAreThoseOfTheTableWithTheirUmlauts() {
        assertEquals("Pausiert", de(StatusCardState.Paused).title)
        assertEquals(
            "Bis die Berechtigungen oben erteilt sind, arbeitet die App gar nicht, sie sucht nicht einmal nach neuen Songs.",
            de(StatusCardState.Paused).sentence,
        )
        assertEquals(
            StatusText("Songs werden bearbeitet", "3 von 40 Songs fertig.", false),
            de(StatusCardState.Working(3, 40)),
        )
        assertEquals("1 von 1 Song fertig.", de(StatusCardState.Working(1, 1)).sentence)
        assertEquals(
            "Die App sieht nach, welche Songs Arbeit brauchen.",
            de(StatusCardState.Working(0, null)).sentence,
        )
        assertEquals(
            StatusText(
                "Wartet auf das Ladegerät",
                "7 Songs warten. Suche, Taktung, BPM und Qualitätsprüfung laufen nur, solange das Handy lädt.",
                true,
            ),
            de(StatusCardState.WaitingForCharger(7, false)),
        )
        assertTrue(
            de(StatusCardState.WaitingForCharger(1, false)).sentence.startsWith("1 Song wartet."),
        )
        assertEquals(
            "Wartet auf das Ladegerät und ein Netz ohne Datenlimit",
            de(StatusCardState.WaitingForCharger(7, true)).title,
        )
        assertEquals(
            StatusText(
                "Wartet auf ein Netz ohne Datenlimit",
                "7 Songs warten. Die App macht weiter, sobald WLAN da ist.",
                false,
            ),
            de(StatusCardState.WaitingForNetwork(7)),
        )
        assertEquals(
            StatusText(
                "Alles erledigt",
                "Zuletzt nachgesehen um 14:05. Nächster Blick in etwa 11 Minuten.",
                false,
            ),
            de(StatusCardState.Done(1_000L, 11)),
        )
        assertEquals(
            "Zuletzt nachgesehen um 14:05. Nächster Blick in etwa 1 Minute.",
            de(StatusCardState.Done(1_000L, 1)).sentence,
        )
        assertEquals(
            "Die App hat noch nicht nachgesehen.",
            de(StatusCardState.Done(null, 5)).sentence,
        )
        assertEquals(
            StatusText(
                "Die App kann nicht sagen, was sie tut",
                "Sieh unter „Was die App gerade tut“ in den Einstellungen nach.",
                false,
            ),
            de(StatusCardState.CannotTell),
        )
    }

    @Test
    fun theTimingStateIsSaidByTheProgressCardAndHasNoTextHere() {
        assertNull(statusText(english, StatusCardState.Timing) { "14:05" })
    }

    @Test
    fun noStateSaysZeroOfZeroOrTheInternalsOfTheApp() {
        val internals =
            listOf("job", "service", "constraint", "workmanager", "door", "0 of 0", "0 von 0")
        for (state in states) {
            for (text in listOf(en(state), de(state))) {
                for (said in listOf(text.title, text.sentence)) {
                    assertTrue(said, said.isNotBlank())
                    for (word in internals) {
                        assertFalse("$state says $word: $said", said.lowercase().contains(word))
                    }
                }
            }
        }
    }

    @Test
    fun onlyTheStateWithTheChargerHasAButtonAndItIsWorkOnSongsNow() {
        for (state in states) {
            assertEquals(
                state.toString(),
                state is StatusCardState.WaitingForCharger,
                en(state).workNowButton,
            )
        }
        assertEquals(
            "Work on songs now",
            english.getString(ng.tshia.tiggidytaggidy.R.string.status_work_now),
        )
        assertEquals(
            "Jetzt bearbeiten",
            german.getString(ng.tshia.tiggidytaggidy.R.string.status_work_now),
        )
    }
}
