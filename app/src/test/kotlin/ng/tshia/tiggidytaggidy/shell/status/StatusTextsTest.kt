package ng.tshia.tiggidytaggidy.shell.status

import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale
import ng.tshia.tiggidytaggidy.library.RunReason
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

    /** The wait in the unit it is read in: the ends of each unit (SPEC-status 8). */
    @Test
    fun aWaitIsSaidInMinutesThenHoursThenDays() {
        val said =
            mapOf(
                1 to "in about 1 minute",
                59 to "in about 59 minutes",
                60 to "in about 1 hour",
                89 to "in about 1 hour",
                90 to "in about 2 hours",
                // What the owner's phone said as "1154 minutes" (2026-12-30).
                1_154 to "in about 19 hours",
                1_409 to "in about 23 hours",
                1_410 to "in about 1 day",
                2_159 to "in about 1 day",
                2_160 to "in about 2 days",
                10_080 to "in about 7 days",
            )
        for ((minutes, words) in said) {
            assertEquals("$minutes", words, waitText(english, minutes))
        }
        assertEquals("in etwa 1 Stunde", waitText(german, 60))
        assertEquals("in etwa 19 Stunden", waitText(german, 1_154))
        assertEquals("in etwa 1 Tag", waitText(german, 1_440))
        assertEquals("in etwa 7 Tagen", waitText(german, 10_080))
    }

    @Test
    fun theFormsOfAWaitFollowTheNumberInTheLanguagesWithMoreThanTwo() {
        fun say(language: String, vararg minutes: Int) = minutes.map {
            waitText(resources(Locale.forLanguageTag(language)), it)
        }
        assertEquals(
            listOf("za około 1 godzinę", "za około 3 godziny", "za około 19 godzin"),
            say("pl", 60, 180, 1_140),
        )
        assertEquals(
            listOf("приблизно через 21 годину", "приблизно через 22 години"),
            say("uk", 1_260, 1_320),
        )
        assertEquals(
            listOf("peste vreo 19 ore", "peste vreo 20 de ore"),
            say("ro", 1_140, 1_200),
        )
        assertEquals(
            listOf("en aproximadamente 1 hora", "en unas 19 horas", "en unos 3 días"),
            say("es", 60, 1_140, 4_320),
        )
    }

    @Test
    fun theCardSaysALongWaitInHours() {
        assertEquals(
            "7 Songs warten darauf. Die App fragt beim nächsten Mal wieder, in etwa 19 Stunden.",
            de(StatusCardState.ServiceSilent("MusicBrainz", 7, AsksAgain.InMinutes(1_154)))
                .sentence,
        )
        assertEquals(
            "Zuletzt nachgesehen um 14:05. Nächster Blick in etwa 19 Stunden.",
            de(StatusCardState.Done(1_000L, 1_154)).sentence,
        )
    }

    @Test
    fun theShortBreakSaysHowManySongsWaitAndWhenItGoesOn() {
        assertEquals(
            StatusText(
                "Kurze Pause",
                "12 Songs warten noch. Weiter geht’s in etwa 4 Stunden.",
                StatusButton.WORK_NOW,
            ),
            de(StatusCardState.ShortBreak(12, 240)),
        )
        assertEquals(
            "1 Song wartet noch. Weiter geht’s, sobald ein neuer Song kommt.",
            de(StatusCardState.ShortBreak(1, null)).sentence,
        )
        assertEquals(
            StatusText(
                "Short break",
                "12 songs still wait. The app goes on in about 4 hours.",
                StatusButton.WORK_NOW,
            ),
            en(StatusCardState.ShortBreak(12, 240)),
        )
        assertEquals(
            "1 song still waits. The app goes on when a new song comes.",
            en(StatusCardState.ShortBreak(1, null)).sentence,
        )
    }

    @Test
    fun missingModelsAreNamedAndNoTimeIsPromised() {
        assertEquals(
            StatusText(
                "Songtext-Modelle nicht heruntergeladen",
                "1 Song wartet noch. Das Handy fängt von selbst an, sobald es kann. " +
                    "Es braucht dafür die Songtext-Modelle.",
                null,
            ),
            de(StatusCardState.ModelsMissing(1)),
        )
        assertEquals(
            StatusText(
                "Lyrics models not downloaded",
                "12 songs still wait. The phone starts by itself as soon as it can. " +
                    "It needs the lyrics models for this.",
                null,
            ),
            en(StatusCardState.ModelsMissing(12)),
        )
    }

    private val states =
        listOf(
            StatusCardState.Paused,
            StatusCardState.Working(0, null),
            StatusCardState.Working(1, 1),
            StatusCardState.Working(3, 40),
            StatusCardState.WaitingForCharger(1, false),
            StatusCardState.WaitingForCharger(7, false),
            StatusCardState.WaitingForCharger(7, true),
            StatusCardState.WaitingForCharger(1, false, lookupsGoOn = true),
            StatusCardState.WaitingForCharger(7, false, lookupsGoOn = true),
            StatusCardState.WaitingForNetwork(1),
            StatusCardState.WaitingForNetwork(7),
            StatusCardState.WaitingForNetwork(7, tapHelps = true),
            StatusCardState.WaitingForNetwork(1, offline = true),
            StatusCardState.WaitingForNetwork(7, offline = true),
            StatusCardState.Done(null, null),
            StatusCardState.Done(1_000L, null),
            StatusCardState.Done(1_000L, 1),
            StatusCardState.Done(1_000L, 11),
            StatusCardState.ShortBreak(1, null),
            StatusCardState.ShortBreak(12, 240),
            StatusCardState.ModelsMissing(1),
            StatusCardState.ModelsMissing(12),
            StatusCardState.CannotTell,
            StatusCardState.StoppedAtLowBattery(18, 7),
            StatusCardState.StoppedAtLowBattery(18, 1),
            StatusCardState.ServiceSilent("MusicBrainz", 7, AsksAgain.InMinutes(15)),
            StatusCardState.ServiceSilent("LRCLIB", 1, AsksAgain.InMinutes(1)),
            StatusCardState.ServiceSilent("AcoustID", 2, AsksAgain.WhenCharging),
            StatusCardState.ServiceSilent("Cover Art Archive", 2, AsksAgain.NewSongOrTap),
            StatusCardState.WaitingForOwner(4),
            StatusCardState.WaitingForOwner(1),
            StatusCardState.GettingWriteAccess(1),
            StatusCardState.GettingWriteAccess(7),
            StatusCardState.SongsCannotBeWritten(1),
            StatusCardState.SongsCannotBeWritten(7),
        )

    @Test
    fun theEnglishTextsAreThoseOfTheTable() {
        assertEquals(
            StatusText(
                "Paused",
                "Until the permissions above are allowed, the app does no work at all, not even looking for new songs.",
                null,
            ),
            en(StatusCardState.Paused),
        )
        assertEquals(
            StatusText("Songs in the studio", "3 of 40 songs done.", null),
            en(StatusCardState.Working(3, 40)),
        )
        assertEquals(
            "3 of 40 songs done.\n12 songs for the first time · 28 songs to measure",
            en(
                    StatusCardState.Working(
                        3,
                        40,
                        mapOf(RunReason.FIRST_TIME to 12, RunReason.MEASURE to 28),
                    ),
                )
                .sentence,
        )
        assertEquals("1 of 1 song done.", en(StatusCardState.Working(1, 1)).sentence)
        assertEquals(
            "Checking which songs need studio time.",
            en(StatusCardState.Working(0, null)).sentence,
        )
        assertEquals(
            StatusText(
                "Back on at the charger",
                "7 songs wait. Lookups, timing, BPM and the quality check happen only while the phone charges.",
                StatusButton.WORK_NOW,
            ),
            en(StatusCardState.WaitingForCharger(7, false)),
        )
        assertTrue(
            en(StatusCardState.WaitingForCharger(1, false)).sentence.startsWith("1 song waits."),
        )
        assertEquals(
            "7 songs wait. Timing, BPM and the quality check happen only while the phone charges.",
            en(StatusCardState.WaitingForCharger(7, false, lookupsGoOn = true)).sentence,
        )
        assertEquals(
            "Back on at the charger, with a network without a data limit",
            en(StatusCardState.WaitingForCharger(7, true)).title,
        )
        assertEquals(
            StatusText(
                "Back on with a network without a data limit",
                "7 songs wait for lyrics, tags or covers. " +
                    "The app looks them up when Wi-Fi is there.",
                null,
            ),
            en(StatusCardState.WaitingForNetwork(7)),
        )
        assertEquals(
            StatusText(
                "Back on with the internet",
                "7 songs wait for lyrics, tags or covers. " +
                    "The app looks them up when the phone is online.",
                null,
            ),
            en(StatusCardState.WaitingForNetwork(7, offline = true)),
        )
        assertEquals(
            StatusText(
                "All in tune",
                "Last looked at 14:05. Next look in about 11 minutes.",
                null,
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
                "Look under “What is running” in the settings.",
                null,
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
            StatusText("Songs sind im Studio", "3 von 40 Songs fertig.", null),
            de(StatusCardState.Working(3, 40)),
        )
        assertEquals("1 von 1 Song fertig.", de(StatusCardState.Working(1, 1)).sentence)
        assertEquals(
            "Die App schaut, welche Songs ins Studio müssen.",
            de(StatusCardState.Working(0, null)).sentence,
        )
        assertEquals(
            StatusText(
                "Weiter geht’s am Ladegerät",
                "7 Songs warten. Suche, Taktung, BPM und Qualitätsprüfung laufen nur, solange das Handy lädt.",
                StatusButton.WORK_NOW,
            ),
            de(StatusCardState.WaitingForCharger(7, false)),
        )
        assertTrue(
            de(StatusCardState.WaitingForCharger(1, false)).sentence.startsWith("1 Song wartet."),
        )
        assertEquals(
            "7 Songs warten. Taktung, BPM und Qualitätsprüfung laufen nur, solange das Handy lädt.",
            de(StatusCardState.WaitingForCharger(7, false, lookupsGoOn = true)).sentence,
        )
        assertEquals(
            "Weiter geht’s am Ladegerät und im Netz ohne Datenlimit",
            de(StatusCardState.WaitingForCharger(7, true)).title,
        )
        assertEquals(
            StatusText(
                "Weiter geht’s im Netz ohne Datenlimit",
                "7 Songs warten auf Songtexte, Tags oder Cover. " +
                    "Die App sucht danach, sobald WLAN da ist.",
                null,
            ),
            de(StatusCardState.WaitingForNetwork(7)),
        )
        assertEquals(
            StatusText(
                "Weiter geht’s mit Internet",
                "7 Songs warten auf Songtexte, Tags oder Cover. " +
                    "Die App sucht danach, sobald das Handy online ist.",
                null,
            ),
            de(StatusCardState.WaitingForNetwork(7, offline = true)),
        )
        assertEquals(
            StatusText(
                "Alles im Takt",
                "Zuletzt nachgesehen um 14:05. Nächster Blick in etwa 11 Minuten.",
                null,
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
                "Sieh unter „Was läuft“ in den Einstellungen nach.",
                null,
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
    fun theButtonsAreWorkOnSongsNowWhereSongsWaitAndLookThroughForSuggestions() {
        for (state in states) {
            val expected =
                when (state) {
                    is StatusCardState.WaitingForCharger,
                    is StatusCardState.StoppedAtLowBattery,
                    is StatusCardState.ShortBreak,
                    is StatusCardState.ServiceSilent -> StatusButton.WORK_NOW
                    is StatusCardState.WaitingForNetwork ->
                        StatusButton.WORK_NOW.takeIf { state.tapHelps }
                    is StatusCardState.WaitingForOwner -> StatusButton.LOOK_THROUGH
                    is StatusCardState.SongsCannotBeWritten -> StatusButton.TRY_AGAIN
                    else -> null
                }
            assertEquals(state.toString(), expected, en(state).button)
        }
        assertEquals(
            "Start now",
            english.getString(ng.tshia.tiggidytaggidy.R.string.status_work_now),
        )
        assertEquals(
            "Jetzt loslegen",
            german.getString(ng.tshia.tiggidytaggidy.R.string.status_work_now),
        )
    }

    @Test
    fun theNewStatesSpeakEnglish() {
        assertEquals(
            StatusText(
                "Stopped at 18 % battery",
                "7 songs still wait. Plug the phone in or start again.",
                StatusButton.WORK_NOW,
            ),
            en(StatusCardState.StoppedAtLowBattery(18, 7)),
        )
        assertEquals(
            "1 song still waits. Plug the phone in or start again.",
            en(StatusCardState.StoppedAtLowBattery(18, 1)).sentence,
        )
        assertEquals(
            StatusText(
                "MusicBrainz did not answer",
                "7 songs wait for it. The app asks again at its next look, in about 15 minutes.",
                StatusButton.WORK_NOW,
            ),
            en(StatusCardState.ServiceSilent("MusicBrainz", 7, AsksAgain.InMinutes(15))),
        )
        assertEquals(
            "1 song waits for it. The app asks again at its next look, in about 1 minute.",
            en(StatusCardState.ServiceSilent("LRCLIB", 1, AsksAgain.InMinutes(1))).sentence,
        )
        assertEquals(
            "2 songs wait for it. The app asks again at its next look, when the phone charges.",
            en(StatusCardState.ServiceSilent("AcoustID", 2, AsksAgain.WhenCharging)).sentence,
        )
        assertEquals(
            "2 songs wait for it. The app asks again at its next look, when a new song comes or you tap “Start now”.",
            en(StatusCardState.ServiceSilent("AcoustID", 2, AsksAgain.NewSongOrTap)).sentence,
        )
        assertEquals(
            StatusText(
                "That’s your cue",
                "4 songs have suggestions.",
                StatusButton.LOOK_THROUGH,
            ),
            en(StatusCardState.WaitingForOwner(4)),
        )
        assertEquals("1 song has suggestions.", en(StatusCardState.WaitingForOwner(1)).sentence)
        assertEquals(
            "Look through",
            english.getString(ng.tshia.tiggidytaggidy.R.string.list_sugg_look),
        )
    }

    @Test
    fun theNewStatesSpeakGerman() {
        assertEquals(
            StatusText(
                "Bei 18 % Akku gestoppt",
                "7 Songs warten noch. Stecke das Handy an oder starte neu.",
                StatusButton.WORK_NOW,
            ),
            de(StatusCardState.StoppedAtLowBattery(18, 7)),
        )
        assertEquals(
            "1 Song wartet noch. Stecke das Handy an oder starte neu.",
            de(StatusCardState.StoppedAtLowBattery(18, 1)).sentence,
        )
        assertEquals(
            StatusText(
                "MusicBrainz hat nicht geantwortet",
                "7 Songs warten darauf. Die App fragt beim nächsten Mal wieder, in etwa 15 Minuten.",
                StatusButton.WORK_NOW,
            ),
            de(StatusCardState.ServiceSilent("MusicBrainz", 7, AsksAgain.InMinutes(15))),
        )
        assertEquals(
            "MusicBrainz-Genres hat nicht geantwortet",
            de(StatusCardState.ServiceSilent("MusicBrainz genres", 7, AsksAgain.WhenCharging))
                .title,
        )
        assertEquals(
            "1 Song wartet darauf. Die App fragt beim nächsten Mal wieder, in etwa 1 Minute.",
            de(StatusCardState.ServiceSilent("LRCLIB", 1, AsksAgain.InMinutes(1))).sentence,
        )
        assertEquals(
            "2 Songs warten darauf. Die App fragt beim nächsten Mal wieder, wenn das Handy lädt.",
            de(StatusCardState.ServiceSilent("AcoustID", 2, AsksAgain.WhenCharging)).sentence,
        )
        assertEquals(
            "2 Songs warten darauf. Die App fragt beim nächsten Mal wieder, wenn ein neuer Song kommt oder du „Jetzt loslegen“ tippst.",
            de(StatusCardState.ServiceSilent("AcoustID", 2, AsksAgain.NewSongOrTap)).sentence,
        )
        assertEquals(
            StatusText(
                "Dein Einsatz, bitte",
                "4 Songs haben Vorschläge.",
                StatusButton.LOOK_THROUGH,
            ),
            de(StatusCardState.WaitingForOwner(4)),
        )
        assertEquals("1 Song hat Vorschläge.", de(StatusCardState.WaitingForOwner(1)).sentence)
    }

    @Test
    fun theWriteAccessStatesSpeakEnglishAndGermanAsTheTableSays() {
        assertEquals(
            StatusText("Getting write access", "Asking Android for write access to 7 songs.", null),
            en(StatusCardState.GettingWriteAccess(7)),
        )
        assertEquals(
            "Asking Android for write access to 1 song.",
            en(StatusCardState.GettingWriteAccess(1)).sentence,
        )
        assertEquals(
            StatusText(
                "7 songs could not be unlocked for writing",
                "Android did not give the app write access. Open the app again, or try now.",
                StatusButton.TRY_AGAIN,
            ),
            en(StatusCardState.SongsCannotBeWritten(7)),
        )
        assertEquals(
            "1 song could not be unlocked for writing",
            en(StatusCardState.SongsCannotBeWritten(1)).title,
        )
        assertEquals(
            StatusText(
                "Schreibzugriff wird geholt",
                "Android wird um Schreibzugriff für 7 Songs gebeten.",
                null,
            ),
            de(StatusCardState.GettingWriteAccess(7)),
        )
        assertEquals(
            "Android wird um Schreibzugriff für 1 Song gebeten.",
            de(StatusCardState.GettingWriteAccess(1)).sentence,
        )
        assertEquals(
            "7 Songs konnten nicht zum Schreiben freigegeben werden",
            de(StatusCardState.SongsCannotBeWritten(7)).title,
        )
        assertEquals(
            "1 Song konnte nicht zum Schreiben freigegeben werden",
            de(StatusCardState.SongsCannotBeWritten(1)).title,
        )
        assertEquals(
            StatusText(
                "7 Songs konnten nicht zum Schreiben freigegeben werden",
                "Android hat der App keinen Schreibzugriff gegeben. Öffne die App noch einmal oder versuche es jetzt.",
                StatusButton.TRY_AGAIN,
            ),
            de(StatusCardState.SongsCannotBeWritten(7)),
        )
        assertEquals(
            "Try again",
            english.getString(ng.tshia.tiggidytaggidy.R.string.list_grants_try_again),
        )
        assertEquals(
            "Nochmal versuchen",
            german.getString(ng.tshia.tiggidytaggidy.R.string.list_grants_try_again),
        )
    }

    @Test
    fun theHearingStateIsSaidByTheProgressCardToo() {
        assertNull(statusText(english, StatusCardState.Listening) { "14:05" })
    }
}
