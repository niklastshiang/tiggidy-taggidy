package ng.tshia.tiggidytaggidy.shell.status

import ng.tshia.tiggidytaggidy.library.RunPhase
import ng.tshia.tiggidytaggidy.library.RunProgressNow
import ng.tshia.tiggidytaggidy.library.RunReason
import ng.tshia.tiggidytaggidy.shell.owner.PassState
import ng.tshia.tiggidytaggidy.shell.status.Known.Unknown
import ng.tshia.tiggidytaggidy.shell.status.Known.Value
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The thirteen states, first match wins (SPEC-status 2 and 3); this slice has seven of them. */
class StatusResolverTest {
    private val now = 1_000_000L

    /** Nothing going on, nothing left, everything known: state 10. */
    private val quiet =
        StatusFacts(
            blocked = false,
            runLock = Value(false),
            progress = RunProgressNow(null, 0, null),
            pluggedIn = Value(true),
            workLeft = Value(0),
            lookups = Value(LookupsNow.ALLOWED),
            jobWaits = Value(false),
            continuationWaits = Value(false),
            lastLooked = Value(null),
        )

    private fun resolve(facts: StatusFacts) = StatusResolver.resolve(facts, now)

    /** One way to make each state true, in the order of the table (SPEC-status 3). */
    private val makers: List<Pair<String, (StatusFacts) -> StatusFacts>> =
        listOf(
            "paused" to { f -> f.copy(blocked = true) },
            "working" to
                { f ->
                    f.copy(
                        runLock = Value(true),
                        progress = RunProgressNow(RunPhase.HANDING_OVER, 1, 4),
                    )
                },
            "timing" to { f -> f.copy(timing = true) },
            "listening" to { f -> f.copy(hearing = true) },
            "writeAccess" to { f -> f.copy(pass = PassState.Going, waitingForApp = Value(2)) },
            "lowBattery" to
                { f ->
                    f.copy(
                        lastServiceEnd = Value("BATTERY_LOW"),
                        lowWithoutCharger = Value(true),
                        batteryPercent = Value(18),
                        pluggedIn = Value(false),
                        workLeft = Value(3),
                    )
                },
            "charger" to { f -> f.copy(pluggedIn = Value(false), workLeft = Value(3)) },
            "network" to
                { f ->
                    f.copy(
                        jobWaits = Value(true),
                        lookups = Value(LookupsNow.WAIT),
                        networkWaiting = Value(3),
                        workLeft = Value(3),
                    )
                },
            "silent" to { f -> f.copy(doors = Value(Doors(listOf("MusicBrainz"), 0, 3))) },
            "owner" to { f -> f.copy(ownerWaits = 3) },
            "refused" to { f -> f.copy(pass = PassState.Ended(2), waitingForApp = Value(2)) },
        )

    private val states =
        mapOf(
            "paused" to StatusCardState.Paused,
            "working" to StatusCardState.Working(1, 4),
            "timing" to StatusCardState.Timing,
            "listening" to StatusCardState.Listening,
            "lowBattery" to StatusCardState.StoppedAtLowBattery(18, 3),
            "charger" to StatusCardState.WaitingForCharger(3, false),
            "network" to StatusCardState.WaitingForNetwork(3),
            "silent" to StatusCardState.ServiceSilent("MusicBrainz", 3, AsksAgain.NewSongOrTap),
            "owner" to StatusCardState.WaitingForOwner(3),
            "writeAccess" to StatusCardState.GettingWriteAccess(2),
            "refused" to StatusCardState.SongsCannotBeWritten(2),
        )

    @Test
    fun eachStateHoldsAloneAsTheTableSays() {
        for ((name, make) in makers) assertEquals(name, states.getValue(name), resolve(make(quiet)))
    }

    @Test
    fun eachPairOfStatesBothTrueTheEarlierWins() {
        for (i in makers.indices) for (j in i + 1 until makers.size) {
            val (earlier, makeEarlier) = makers[i]
            val (later, makeLater) = makers[j]
            // Going and ended are two values of one fact: they cannot both be true.
            if (earlier == "writeAccess" && later == "refused") continue
            val got = resolve(makeLater(makeEarlier(quiet)))
            // 5 and 6 together say so in one card; every other pair shows the earlier alone.
            val expected =
                if (earlier == "charger" && later == "network")
                    StatusCardState.WaitingForCharger(3, alsoNetwork = true)
                else states.getValue(earlier)
            assertEquals("$earlier before $later", expected, got)
        }
    }

    @Test
    fun theOrderIsTheSameWhenTheLaterStateIsMadeFirst() {
        for (i in makers.indices) for (j in i + 1 until makers.size) {
            val a = makers[j].second(makers[i].second(quiet))
            if (makers[i].first == "writeAccess" && makers[j].first == "refused") continue
            val b = makers[i].second(makers[j].second(quiet))
            assertEquals("${makers[i].first} and ${makers[j].first}", resolve(a), resolve(b))
        }
    }

    @Test
    fun aPausedAppSaysPausedWhateverElseIsTrue() {
        val busy = makers.fold(quiet) { f, (_, make) -> make(f) }
        assertEquals(StatusCardState.Paused, resolve(busy))
        assertEquals(StatusCardState.Paused, resolve(quiet.copy(blocked = true, runLock = Unknown)))
    }

    @Test
    fun quietWithNothingLeftIsDoneWithTheLastLookAndTheNextOne() {
        assertEquals(StatusCardState.Done(null, null), resolve(quiet))
        val looked = quiet.copy(lastLooked = Value(900_000L), nextLookAt = now + 11 * 60_000L)
        assertEquals(StatusCardState.Done(900_000L, 11), resolve(looked))
    }

    @Test
    fun nextLookIsOnlyAFutureTimeRoundedUpToWholeMinutes() {
        fun next(at: Long?) =
            (resolve(quiet.copy(nextLookAt = at)) as StatusCardState.Done).nextInMinutes
        assertEquals(1, next(now + 59_000))
        assertEquals(1, next(now + 60_000))
        assertEquals(2, next(now + 60_001))
        assertEquals(null, next(now))
        assertEquals(null, next(now - 5_000))
        assertEquals(null, next(null))
    }

    @Test
    fun beforeTheHandOverTheBarHasNoValue() {
        val looking =
            quiet.copy(runLock = Value(true), progress = RunProgressNow(RunPhase.LOOKING, 7, null))
        assertEquals(StatusCardState.Working(7, null), resolve(looking))
        // A hand-over that found nothing to hand over: still no total, never "0 of 0".
        val empty =
            quiet.copy(
                runLock = Value(true),
                progress = RunProgressNow(RunPhase.HANDING_OVER, 0, 0),
            )
        assertEquals(StatusCardState.Working(0, null), resolve(empty))
    }

    @Test
    fun theReasonsAreSaidWithATotalAndNotWithout() {
        val why = mapOf(RunReason.MEASURE to 4)
        val run = { phase: RunPhase, total: Int? ->
            quiet.copy(
                runLock = Value(true),
                progress = RunProgressNow(phase, 1, total, why),
            )
        }
        assertEquals(
            StatusCardState.Working(1, 4, why),
            resolve(run(RunPhase.HANDING_OVER, 4)),
        )
        assertEquals(StatusCardState.Working(1, null), resolve(run(RunPhase.LOOKING, null)))
    }

    @Test
    fun theTotalIsNeverBelowTheSongsDone() {
        val run =
            quiet.copy(
                runLock = Value(true),
                progress = RunProgressNow(RunPhase.HANDING_OVER, 5, 3),
            )
        assertEquals(StatusCardState.Working(5, 5), resolve(run))
    }

    @Test
    fun workInTheLocksPlaceIsNoWorking() {
        // The lock is held, but the run published no phase: the card does not claim work, and it
        // does not say done either.
        val inPlace = quiet.copy(runLock = Value(true))
        assertEquals(StatusCardState.CannotTell, resolve(inPlace))
        val withWork = inPlace.copy(workLeft = Value(2), pluggedIn = Value(false))
        assertEquals(StatusCardState.WaitingForCharger(2, alsoNetwork = false), resolve(withWork))
    }

    @Test
    fun aPhaseWithoutTheLockIsNoWorking() {
        val stale = quiet.copy(progress = RunProgressNow(RunPhase.HANDING_OVER, 3, 9))
        assertEquals(StatusCardState.Done(null, null), resolve(stale))
        val unknownLock = stale.copy(runLock = Unknown)
        assertEquals(StatusCardState.CannotTell, resolve(unknownLock))
    }

    @Test
    fun betweenTwoRunsTheLastNumbersShowWhileTheFollowUpWaitsToStart() {
        val gap =
            quiet.copy(
                continuationWaits = Value(true),
                progress = RunProgressNow(null, 7, 40),
                workLeft = Value(33),
            )
        assertEquals(StatusCardState.Working(7, 40), resolve(gap))
        // The next run needs no network, so none is waited for (SPEC-work-offline 7).
        for (lookups in LookupsNow.entries.map { Value(it) } + Unknown) {
            val offline =
                gap.copy(lookups = lookups, jobWaits = Value(true), networkWaiting = Value(5))
            assertEquals("$lookups", StatusCardState.Working(7, 40), resolve(offline))
        }
    }

    @Test
    fun theChargerWaitNeedsAnUnpluggedPhoneAndWorkLeft() {
        val unplugged = quiet.copy(pluggedIn = Value(false))
        assertEquals(StatusCardState.Done(null, null), resolve(unplugged))
        assertEquals(
            StatusCardState.WaitingForCharger(4, alsoNetwork = false),
            resolve(unplugged.copy(workLeft = Value(4))),
        )
        // A plug that cannot be read, with work left: not claimed.
        assertEquals(
            StatusCardState.CannotTell,
            resolve(quiet.copy(pluggedIn = Unknown, workLeft = Value(4))),
        )
    }

    @Test
    fun theNetworkWaitNeedsAJobThatWaitsLookupsThatMayNotAskAndSongsThatWaitForThem() {
        val base =
            quiet.copy(
                workLeft = Value(5),
                networkWaiting = Value(2),
                lookups = Value(LookupsNow.WAIT),
            )
        assertEquals(StatusCardState.ShortBreak(5, null), resolve(base))
        assertEquals(
            StatusCardState.WaitingForNetwork(2),
            resolve(base.copy(jobWaits = Value(true))),
        )
        assertEquals(
            StatusCardState.CannotTell,
            resolve(base.copy(jobWaits = Value(true), lookups = Unknown)),
        )
        // Songs with other work, and none that waits for a lookup: no wait for a network.
        assertEquals(
            StatusCardState.ShortBreak(5, null),
            resolve(base.copy(jobWaits = Value(true), networkWaiting = Value(0))),
        )
        assertEquals(
            StatusCardState.CannotTell,
            resolve(base.copy(jobWaits = Value(true), networkWaiting = Unknown)),
        )
        assertEquals(
            StatusCardState.ShortBreak(5, null),
            resolve(base.copy(jobWaits = Value(true), lookups = Value(LookupsNow.ALLOWED))),
        )
        assertEquals(
            StatusCardState.CannotTell,
            resolve(base.copy(jobWaits = Unknown)),
        )
        // A job that waits with nothing left to do (the periodic one always does) is no wait.
        assertEquals(
            StatusCardState.Done(null, null),
            resolve(quiet.copy(jobWaits = Value(true), lookups = Value(LookupsNow.WAIT))),
        )
    }

    /** Seen on the owner's phone on 2026-12-30: ten minutes after MusicBrainz did not answer. */
    @Test
    fun pluggedInWithSongsLeftAndNothingRunningIsAShortBreakAndNotCannotTell() {
        val silent =
            quiet.copy(
                workLeft = Value(12),
                jobWaits = Value(true),
                doors = Value(Doors(closed = listOf("MusicBrainz"), due = 12)),
                nextLookAt = now + 1_154 * 60_000L,
                retryAt = now + 240 * 60_000L,
            )
        assertEquals(
            StatusCardState.ServiceSilent("MusicBrainz", 12, AsksAgain.InMinutes(240)),
            resolve(silent),
        )
        // The door lets the service in again, and no run has come yet.
        val open = silent.copy(doors = Value(Doors(due = 12)))
        assertEquals(StatusCardState.ShortBreak(12, 240), resolve(open))
        assertEquals(
            StatusCardState.ShortBreak(12, null),
            resolve(open.copy(nextLookAt = null, retryAt = null)),
        )
        // What waits for the owner, and what Android refused, is said first.
        assertEquals(StatusCardState.WaitingForOwner(3), resolve(open.copy(ownerWaits = 3)))
        assertEquals(
            StatusCardState.SongsCannotBeWritten(2),
            resolve(open.copy(pass = PassState.Ended(2), waitingForApp = Value(2))),
        )
    }

    @Test
    fun songsThatOnlyWaitForTheModelsArePromisedNoRunAndNoCharger() {
        val missing = quiet.copy(workLeft = Value(2), waitingForModels = Value(2))
        for (plugged in listOf(true, false)) {
            val facts = missing.copy(pluggedIn = Value(plugged), nextLookAt = now + 60_000L)
            assertEquals(StatusCardState.ModelsMissing(2), resolve(facts))
            // The others are said first, without those that wait for the models.
            val expected =
                if (plugged) StatusCardState.ShortBreak(3, 1)
                else StatusCardState.WaitingForCharger(3, alsoNetwork = false)
            assertEquals(expected, resolve(facts.copy(workLeft = Value(5))))
        }
        // A run that goes on, or a count that could not be read, says something else.
        val going = missing.copy(runLock = Value(true))
        assertNotEquals(StatusCardState.ModelsMissing(2), resolve(going))
        assertEquals(StatusCardState.CannotTell, resolve(missing.copy(workLeft = Unknown)))
        // Not read: neither a break is promised nor "done" said.
        val unread = missing.copy(waitingForModels = Unknown)
        assertEquals(StatusCardState.CannotTell, resolve(unread))
        assertEquals(StatusCardState.CannotTell, resolve(unread.copy(workLeft = Value(0))))
    }

    @Test
    fun theShortBreakNeedsEveryFactThatCouldNameAnotherReason() {
        val open = quiet.copy(workLeft = Value(12))
        assertEquals(StatusCardState.ShortBreak(12, null), resolve(open))
        for (facts in
            listOf(
                open.copy(runLock = Unknown),
                open.copy(runLock = Value(true)),
                open.copy(pluggedIn = Unknown),
                open.copy(doors = Unknown),
                open.copy(waitingForApp = Unknown),
                open.copy(waitingForModels = Unknown),
                open.copy(networkWaiting = Unknown),
                open.copy(lookups = Unknown),
                open.copy(jobWaits = Unknown),
                open.copy(continuationWaits = Unknown),
            )) {
            assertEquals(facts.toString(), StatusCardState.CannotTell, resolve(facts))
        }
    }

    @Test
    fun theNetworkWaitSaysWhenATapHelpsAndWhenThePhoneIsOffline() {
        val base = quiet.copy(workLeft = Value(2), networkWaiting = Value(2))
        fun with(lookups: LookupsNow) =
            resolve(base.copy(jobWaits = Value(true), lookups = Value(lookups)))
        assertEquals(
            StatusCardState.WaitingForNetwork(2, tapHelps = true),
            with(LookupsNow.WAIT_BUT_A_TAP_HELPS),
        )
        assertEquals(
            StatusCardState.WaitingForNetwork(2, offline = true),
            with(LookupsNow.OFFLINE),
        )
    }

    @Test
    fun unpluggedTheNetworkIsNamedOnlyWhenEverySongLeftWaitsForOneWithoutALimit() {
        val base =
            quiet.copy(
                pluggedIn = Value(false),
                jobWaits = Value(true),
                workLeft = Value(5),
                networkWaiting = Value(5),
                lookups = Value(LookupsNow.WAIT),
            )
        assertEquals(StatusCardState.WaitingForCharger(5, true), resolve(base))
        val onlyCharger = StatusCardState.WaitingForCharger(5, false)
        assertEquals(onlyCharger, resolve(base.copy(networkWaiting = Value(4))))
        assertEquals(onlyCharger, resolve(base.copy(lookups = Value(LookupsNow.OFFLINE))))
        assertEquals(onlyCharger, resolve(base.copy(lookups = Value(LookupsNow.ALLOWED))))
    }

    @Test
    fun theLookupsOfTheOwnersRunDoNotWaitForTheCharger() {
        val base =
            quiet.copy(
                pluggedIn = Value(false),
                jobWaits = Value(true),
                lookupsWithoutCharger = true,
                workLeft = Value(5),
                networkWaiting = Value(5),
                lookups = Value(LookupsNow.WAIT),
            )
        assertEquals(StatusCardState.WaitingForNetwork(5), resolve(base))
        assertEquals(
            StatusCardState.WaitingForNetwork(5, offline = true),
            resolve(base.copy(lookups = Value(LookupsNow.OFFLINE))),
        )
        // The three songs with other work wait for the charger, and the card counts only them.
        assertEquals(
            StatusCardState.WaitingForCharger(3, alsoNetwork = false, lookupsGoOn = true),
            resolve(base.copy(networkWaiting = Value(2))),
        )
        assertEquals(
            StatusCardState.WaitingForCharger(5, alsoNetwork = false),
            resolve(base.copy(networkWaiting = Value(0))),
        )
        assertEquals(
            StatusCardState.WaitingForCharger(5, alsoNetwork = false),
            resolve(base.copy(lookups = Value(LookupsNow.ALLOWED))),
        )
    }

    @Test
    fun songsThatWaitForANetworkAndTheChargerCountAsWorkForTheCharger() {
        val base =
            quiet.copy(
                pluggedIn = Value(false),
                jobWaits = Value(true),
                workLeft = Value(5),
                networkWaiting = Value(5),
                networkAndCharger = Value(3),
                lookups = Value(LookupsNow.WAIT),
            )
        assertEquals(StatusCardState.WaitingForCharger(5, alsoNetwork = false), resolve(base))
        assertEquals(
            StatusCardState.WaitingForCharger(3, alsoNetwork = false, lookupsGoOn = true),
            resolve(base.copy(lookupsWithoutCharger = true)),
        )
        // Plugged in, the charger is there: only the network is waited for.
        assertEquals(
            StatusCardState.WaitingForNetwork(5),
            resolve(base.copy(pluggedIn = Value(true))),
        )
        // Not known: as if there were none.
        assertEquals(
            StatusCardState.WaitingForCharger(5, alsoNetwork = true),
            resolve(base.copy(networkAndCharger = Unknown)),
        )
    }

    @Test
    fun everyUnknownFactInTurnGivesElevenNeverTenWhereDoneNeedsIt() {
        assertEquals(StatusCardState.CannotTell, resolve(quiet.copy(runLock = Unknown)))
        assertEquals(StatusCardState.CannotTell, resolve(quiet.copy(workLeft = Unknown)))
        // Facts that done does not need do not take it away; the journal's time is just missing.
        for (facts in
            listOf(
                quiet.copy(pluggedIn = Unknown),
                quiet.copy(lookups = Unknown),
                quiet.copy(networkWaiting = Unknown),
                quiet.copy(jobWaits = Unknown),
                quiet.copy(continuationWaits = Unknown),
                quiet.copy(lastLooked = Unknown),
            )) {
            assertTrue(resolve(facts).toString(), resolve(facts) is StatusCardState.Done)
        }
        for (facts in
            listOf(
                quiet.copy(runLock = Unknown),
                quiet.copy(workLeft = Unknown),
                quiet.copy(runLock = Unknown, workLeft = Unknown, pluggedIn = Unknown),
            )) {
            assertNotEquals(StatusCardState.Done(null, null), resolve(facts))
        }
    }

    @Test
    fun theLowBatteryStopNeedsEveryPartOfItAndOtherwiseTheChargerWaits() {
        val low = makers.first { it.first == "lowBattery" }.second(quiet)
        assertEquals(StatusCardState.StoppedAtLowBattery(18, 3), resolve(low))
        val charger = StatusCardState.WaitingForCharger(3, false)
        // Plugged in since, charged since, ended for another reason, or no song waits.
        assertEquals(
            StatusCardState.ShortBreak(3, null),
            resolve(low.copy(pluggedIn = Value(true))),
        )
        assertEquals(charger, resolve(low.copy(lowWithoutCharger = Value(false))))
        assertEquals(charger, resolve(low.copy(lastServiceEnd = Value("DONE"))))
        assertEquals(charger, resolve(low.copy(lastServiceEnd = Value(null))))
        assertEquals(StatusCardState.Done(null, null), resolve(low.copy(workLeft = Value(0))))
        // An unreadable fact is no claim.
        assertEquals(charger, resolve(low.copy(lowWithoutCharger = Unknown)))
        assertEquals(charger, resolve(low.copy(lastServiceEnd = Unknown)))
        assertEquals(charger, resolve(low.copy(batteryPercent = Unknown)))
    }

    @Test
    fun aServiceThatDidNotAnswerNeedsSongsDueForIt() {
        val closed = quiet.copy(doors = Value(Doors(listOf("AcoustID"), 0, 0)))
        assertEquals(StatusCardState.Done(null, null), resolve(closed))
        val due = quiet.copy(doors = Value(Doors(listOf("AcoustID"), 0, 5)))
        assertEquals(
            StatusCardState.ServiceSilent("AcoustID", 5, AsksAgain.NewSongOrTap),
            resolve(due),
        )
        // Songs that wait for LRCLIB's answer are enough, with no door closed.
        val lyrics = quiet.copy(doors = Value(Doors(emptyList(), 2, 0)))
        assertEquals(
            StatusCardState.ServiceSilent("LRCLIB", 2, AsksAgain.NewSongOrTap),
            resolve(lyrics),
        )
        // With a door closed, the songs of both groups wait.
        val both = quiet.copy(doors = Value(Doors(listOf("MusicBrainz", "AcoustID"), 2, 5)))
        assertEquals(
            StatusCardState.ServiceSilent("MusicBrainz", 7, AsksAgain.NewSongOrTap),
            resolve(both),
        )
    }

    @Test
    fun theCardSaysWhenTheAppAsksAgainOnlyFromWhatIsKnown() {
        val silent = quiet.copy(doors = Value(Doors(listOf("MusicBrainz"), 0, 3)))
        fun again(f: StatusFacts) = (resolve(f) as StatusCardState.ServiceSilent).again
        assertEquals(AsksAgain.InMinutes(15), again(silent.copy(nextLookAt = now + 15 * 60_000L)))
        // The periodic job's time wins over the charger.
        val unplugged = silent.copy(pluggedIn = Value(false))
        assertEquals(
            AsksAgain.InMinutes(2),
            again(unplugged.copy(nextLookAt = now + 100_000L)),
        )
        assertEquals(AsksAgain.WhenCharging, again(unplugged))
        // Plugged in or unknown, and no time: the owner's tap or a new song.
        assertEquals(AsksAgain.NewSongOrTap, again(silent))
        assertEquals(AsksAgain.NewSongOrTap, again(silent.copy(pluggedIn = Unknown)))
    }

    @Test
    fun theRetryAtTheChargerIsWhenTheServiceIsAskedAndNotTheNextLook() {
        val silent =
            quiet.copy(
                doors = Value(Doors(listOf("MusicBrainz"), 0, 3)),
                nextLookAt = now + 1_154 * 60_000L,
                retryAt = now + 15 * 60_000L,
            )
        assertEquals(
            AsksAgain.InMinutes(15),
            (resolve(silent) as StatusCardState.ServiceSilent).again,
        )
        // "Done" speaks of the next look, which is the periodic job's.
        assertEquals(
            1_154,
            (resolve(silent.copy(doors = Value(Doors()))) as StatusCardState.Done).nextInMinutes,
        )
    }

    @Test
    fun doorsThatCannotBeReadTakeDoneAwayAndGiveEleven() {
        assertEquals(StatusCardState.CannotTell, resolve(quiet.copy(doors = Unknown)))
    }

    @Test
    fun suggestionsThatWaitForTheOwnerComeBeforeDone() {
        assertEquals(StatusCardState.WaitingForOwner(4), resolve(quiet.copy(ownerWaits = 4)))
        assertEquals(StatusCardState.Done(null, null), resolve(quiet.copy(ownerWaits = 0)))
    }

    @Test
    fun theHearingNeedsNoTimingAndTimingWinsWhenBoth() {
        assertEquals(StatusCardState.Listening, resolve(quiet.copy(hearing = true)))
        assertEquals(
            StatusCardState.Timing,
            resolve(quiet.copy(hearing = true, timing = true)),
        )
    }

    @Test
    fun gettingWriteAccessHoldsWhileAPassGoesOrBeforeTheFirstOneWhenItMayAsk() {
        val writing = StatusCardState.GettingWriteAccess(2)
        val waiting = quiet.copy(waitingForApp = Value(2))
        // None yet since the app came to the front: songs wait, the permission is held, a window
        // shows.
        assertEquals(writing, resolve(waiting.copy(mayAsk = Value(true))))
        // Nothing is asked without the permission to manage media.
        assertEquals(StatusCardState.CannotTell, resolve(waiting.copy(mayAsk = Value(false))))
        assertEquals(StatusCardState.CannotTell, resolve(waiting.copy(mayAsk = Unknown)))
        // A pass that goes on says it, with or without the permission read.
        assertEquals(writing, resolve(waiting.copy(pass = PassState.Going)))
        // No song waits: a pass that goes on has nothing to say. An unreadable count says "cannot
        // tell".
        assertEquals(
            StatusCardState.Done(null, null),
            resolve(quiet.copy(pass = PassState.Going, mayAsk = Value(true))),
        )
        assertEquals(
            StatusCardState.CannotTell,
            resolve(quiet.copy(pass = PassState.Going, waitingForApp = Unknown)),
        )
    }

    @Test
    fun theSongsTheSystemRefusedShowTheCountOfTheNotificationNotTheCountOfThePass() {
        // The pass ended with 5 left; 3 are counted now (two got their grant meanwhile).
        val ended = quiet.copy(pass = PassState.Ended(5), waitingForApp = Value(3))
        assertEquals(StatusCardState.SongsCannotBeWritten(3), resolve(ended))
        // All of them have their grant by now: done.
        assertEquals(
            StatusCardState.Done(null, null),
            resolve(ended.copy(waitingForApp = Value(0))),
        )
        // A pass that ended with none left says nothing even when a count shows songs.
        assertEquals(
            StatusCardState.CannotTell,
            resolve(ended.copy(pass = PassState.Ended(0))),
        )
        assertEquals(StatusCardState.CannotTell, resolve(ended.copy(waitingForApp = Unknown)))
    }

    @Test
    fun songsThatWaitForTheAppAreInNoOtherCountAndForbidDone() {
        val waiting = quiet.copy(waitingForApp = Value(2))
        assertNotEquals(StatusCardState.Done(null, null), resolve(waiting))
        // The work left is read without them (the card of the charger counts the others).
        val charger = waiting.copy(pluggedIn = Value(false), workLeft = Value(4))
        assertEquals(StatusCardState.WaitingForCharger(4, false), resolve(charger))
    }
}
