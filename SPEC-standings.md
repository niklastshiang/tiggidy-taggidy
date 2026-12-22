# Delta spec: standings — a declined item, a way back, low quality, Retry for the whole song, the row

Status: DRAFT of 2026-12-22, not yet confirmed by the owner. Decided by the owner on 2026-12-22 with "ja" to each of Claude's recommendations (`tasks/plan-release-8.md`, "Decided for release 8", items 1, 7 and 8, the row only); the findings are B1, D1, B4, D2, C5, B9 and B5 of `docs/user-view-release-8.md`. The sentences in the string tables are proposals: the owner approves them (German and English) before they are built. No code fact below was run on a phone; the user view of the document was read, not seen (its steps 2, 3, 8).

Changes the shipped modules `app-shell` (list, song view, bars), `library` (the store of noes) and `pipeline` (asking again for one item). Closely tied to `SPEC-suggestions.md` (rules 9 and 12 and the table of `pipeline-28`: its rows for Retry change), `SPEC-quality-check.md` (4: the bar item) and `SPEC-app-shell.md` (the strip, the row, the legend). What does not change: what is looked up, heard, aligned, measured and written; the charger, network and battery rules; what a no is (per song, item and value, holds while the file says the same, not tied to a stamp: `Suggestions.kt:689-799`, `QueueDatabase.kt:166-180`); the setup; "Look for suggestions" (`SPEC-suggestions.md` 17), except where D says so. The word list (release 8, decision 5) is not done yet: the strings below use today's words ("bar" = Messlatte, "Retry" = Nochmal versuchen) and are renamed by that pass, not here.

## What is wrong today (read from the code, 2026-12-22)

- A no is drawn as a missing item that cannot be filled. `BarStanding.kt:165-178` (`shownOn`) turns `Standing.DECLINED` into `MarkState.MISSING_NOT_FILLABLE` (line 172) and puts the item in `BarView.settled` (line 176), so it is no gap (`BarView.kt:40`) and the song meets the bar (`BarView.kt:177`, `SongStanding.done` at `BarStanding.kt:55-56`). The strip draws a dashed ring (`ListParts.kt:858`, `SongParts.kt:449-455`), the legend and the song view say "Missing, cannot be filled in this version" (`song_mark_missing_unfillable`, `marks_unfillable`, `song_bar_unfillable` through `barSummary`, `SongTexts.kt:109-131`), and the row says "Meets the bar" (`ListParts.kt:706-707`). Four places, three statements.
- There is no way back. The only reversal is Retry (`SongRetry.kt:50`, `declined.forget(song.uri)`), offered only in lyric-failure states and for a song not (surely) recognised (`SongStateBuilder.kt:130-137`, `SongState.kt:118`). The text after "Decline all" (`song_sugg_declined`, shown only for that result, `SongSuggestionsCard.kt:310`) is the one place that tells the owner of a no, and it vanishes with the result.
- A low-quality song reads "cannot be filled in this version yet" (`song_bar_unfillable` with the item "quality"): the item is not in `fillable_items()` (`core/src/tags/bar.rs:148-161`), so `barView` gives `MISSING_NOT_FILLABLE` (`BarView.kt:70-74`). The app never repairs audio.
- Retry (`SongRetry.kt:25-53`) wipes the memories of six modules, the covers the swipe found, the suggestions and the noes, requeues the song and starts a run (lines 40-52); its button sits in the lyrics card (`SongParts.kt:540-546`), its text says "Retry" only (`song_retry`).
- The row shows one thing: the number of suggestions in the manual mode, else the lyrics' state, else "Meets the bar", else "Missing: …" (`ListParts.kt:686-733`, `RowNote`). A song with queued lyrics and a missing cover says only "Lyrics: queued".

## What changes

### A. A declined item has its own standing

**Where a no can exist.** Only for the items that have a suggestion: `suggestionItemOf` (`BarStanding.kt:181-194`) maps title and artist to the one item `NAME`, and album, year, track number, cover, synced lyrics, subgenre, mood and BPM to their own; every other bar item (quality, and any not listed) has none, so it never reads as declined. A no is given by the card of the song view ("Accept": unticked and touched rows; "Decline all": `AcceptSuggestions.kt:317-345`, `:534-539`, `Suggestions.kt:380-420`). It also holds after the mode is switched to "Just do it" (`SPEC-suggestions.md` 279: "the owner's no holds in both modes"), so the standing can show in both modes. `NamesKept.keep` (`NamesKept.kt:19`) has no caller in the main code (a search of `app/src/main`, 2026-12-22); not checked whether tests or a migration use it.

1. **A new state `MarkState.DECLINED`** (`BarView.kt:14-23`), beside `MET`, `MISSING_FILLABLE`, `MISSING_NOT_FILLABLE`. `shownOn` gives it for `Standing.DECLINED` (line 172 changes) and nothing else. The order of `standingOf` stays (`BarStanding.kt:141-149`): WAITING, then MET, then DECLINED, then MISSING; so a file that meets the item now is `MET` and a no that no longer holds (the file says something else) reads `MISSING`.
2. **The song still counts as done:** `BarView.meets`, `SongStanding.done`, `settledByNo`, `barNumbers` and the list's folding of complete groups (`GroupFold.Complete`) are unchanged. The item is no gap: it stays in `BarView.settled`, so `gaps` (and "Only gaps", and the row's "Missing: …") do not name it. The strip's marks do (rule 3).
3. **The strip** draws it (`MarkSegment`, `ListParts.kt:828-860`, and the dot `MarkDot`, `SongParts.kt:427-455`): a segment that is neither filled (met), ringed red (missing, fillable) nor dashed (cannot be filled): two short filled halves with a gap between, in the outline colour; the dot is a filled circle in the outline colour with a minus sign. The form, not only the colour, differs from the other three (colour-blind readers). Needs a drawing and a new icon `ic_declined`, approved by the owner (open question 2).
4. **Every place that switches over `MarkState` gets the new branch, and the compiler finds them:** `MarkSegment`, `MarkDot`, `MarkState.words` (`MarksDialog.kt:29-38`; the legend lists `MarkState.entries`, line 67, so the new line appears by itself), `barSummary` (`SongTexts.kt:109`), `GapPill` call sites (`SongParts.kt:380`, `SongTempo.kt:162`: they pass `cell.mark == MISSING_FILLABLE && !cell.settled`; what a settled cell is drawn as there is not checked, see open question 9).
5. **The summary of the song view (`barSummary`)** counts only `MET` in "x of y" as today, then says, in this order: what waits (as today, and then nothing else); what was declined, by name ("cover declined by you"); low quality (C); what cannot be filled (`song_bar_unfillable`, which after C names nothing in practice; kept for items a later version adds); "meets the bar" when every mark is `MET` or `DECLINED`. Examples: "6 of 7 · meets the bar · cover declined by you"; "5 of 7 · cover declined by you · sound quality is low".
6. **The row** says "Meets the bar" for a song whose marks are all met or declined (unchanged: it is done) and, when something is declined and nothing else claims the line's end, the tail "· 1 declined" (E).
7. **The song view lists them** in a card "Declined by you" (B), in both modes, so the standing is no longer shown only for the result of "Decline all".

| Key (existing or new) | Where | Today EN | Today DE | Proposed EN | Proposed DE |
| --- | --- | --- | --- | --- | --- |
| `song_mark_declined` (new) | strip dot, spoken | (a no reads "Missing, cannot be filled in this version", `song_mark_missing_unfillable`) | "Fehlt, in dieser Version nicht ergänzbar" | Declined by you | Von dir abgelehnt |
| `marks_declined` (new) | legend dialog and the line under each item | (a no reads `marks_unfillable`: "Missing, this version cannot fill it yet") | "Fehlt, das kann diese Version noch nicht ergänzen" | Declined by you. The app leaves it alone; the song still counts as done. | Von dir abgelehnt. Die App lässt es in Ruhe; der Song zählt trotzdem als erfüllt. |
| `song_bar_declined` (new, plural, %1$s = the names) | summary of the song view | (said `song_bar_unfillable`: "%1$s cannot be filled in this version yet") | "%1$s lässt sich in dieser Version noch nicht ergänzen" | %1$s declined by you (one and other) | %1$s von dir abgelehnt (one and other) |
| `song_mark_missing_unfillable`, `marks_unfillable`, `song_bar_unfillable` | unchanged for items that are no no and no quality | as today | as today | unchanged | unchanged |

### B. A way back for each declined item

8. **The card "Declined by you"** in the song view, under the bar and the suggestions' card, present when `BarStandings.of` gives at least one `DECLINED` item (`BarStanding.kt:92-101` reads the song's noes with `Declined.of`, `Suggestions.kt:783`). One line per **suggestion item** (not per mark: title and artist are one line, "title and artist", because they are one no), each with the button "Suggest it after all". Shown also where the song is otherwise done. It has no button for an item whose no does not hold any more (it is `MISSING` then).
9. **What the button does ("takes back that one no only")**, as one function under the song's claim (the one "Accept" and "Decline all" take: `AcceptSuggestions.kt:317-345`, read the file's stamp, compare with the view's, then act; the job, the service, an undo and another accept hold the same claim):
   - (a) read the file's stamp now; gone: result `Gone`, nothing changed; different from the stamp of the view that was shown: `Changed`, nothing changed, the view reads again (a view that may be behind never deletes: CLAUDE.md "Memories");
   - (b) **in one transaction on the queue database** (all the stores are tables of it: `Declined(db)`, `PipelineMemory(db)` and the others): delete the rows of `declined` for this `uri` and `item` whose `file_said` equals what the view was shown (`Declined.takeBackIn`, new, in the style of `Declined.declineIn`, `Suggestions.kt:809-825`; all values of the item: a no without a value and a no for one value are both the item's no, as `Declined.holds` treats them, `Suggestions.kt:736-747`); and forget the item's remembered state **only where it is for the view's stamp** and could stop the next run from making the suggestion again (rule 11);
   - (c) no row deleted (the no is gone already, say by Retry's older behaviour or a second tap): result `AlreadyGone`, nothing else done, the card reads again;
   - (d) after the commit: requeue the song and start one follow-up (rule 12).
   Rows of **other items** are never touched: no other no, no suggestion, no memory of another item. A suggestion that waits for this item (it cannot: the item reads WAITING, not DECLINED) is left alone.
10. **Under which stamp.** The no is not tied to a stamp (it holds while the file says the same). The deletion is keyed by the item and the `file_said` the view showed; the stamp of the view is compared only for the claim and for the memory of rule 11. **Who can hold the file's stamp at the same time and how old it may be** (the table the project asks for; each row has a test):

| Holder | What it may do meanwhile | Effect on the way back |
| --- | --- | --- |
| The song view (the one that taps) | its stamp may be behind a write | (a) compares with the file; behind: `Changed`, nothing deleted |
| The list (shows the standing from the index and `Declined.all`, `ListWiring.kt:97`) | may be behind | it only reads; it follows after the commit (rule 14) |
| The job, the service | hold the claim while they handle the song | `Busy`: nothing changed, the text says "try again in a moment" |
| The owner's own change in the view (a tag, explicit, BPM, cover, written when the view is left) | moves the stamp | the view's stamp is behind: `Changed`; a no for an item the owner then filled reads `MET` and the card has no line |
| An undo, the restore, the swipe | move the stamp | as above |
| Another app, outside change | new stamp | `Changed`; the no holds only if the file says the same (`SPEC-suggestions.md` 227) |
| "Accept" or "Decline all" of the same song | hold the claim | `Busy`, or the accept is first and the item is no longer declined (`CardChanged`-like read) |
| Retry | takes the claim (rule 21) | `Busy` |

11. **What happens to a remembered miss of the same item.** A no exists only because a suggestion for the item was shown, so the item's memory is normally "found", not "missed". The way back therefore forgets, for the view's stamp and for this item only, what would keep the next run from producing the suggestion again: nothing for an item whose memory does not block, and the item's own misses for the rest. The same rule as `SongLookup.askAgain` (`SongLookup.kt:142-153`, which forgets "lyrics not found", an identity that is not found, unsure or old, "no cover found", and "a genre MusicBrainz had none for", and keeps "a suggestion, a no, a tempo, a quality and a mood"), but for one item. **Not verified in the code, and the first task reads it into a test:** for each item whether the memory after a shown-and-declined suggestion is one the step treats as "done, do not make it again".

| Item (the no) | Memory that may block (to verify) | Forget on the way back |
| --- | --- | --- |
| `NAME`, `ALBUM`, `YEAR`, `TRACK` | `IdentityMemory` (`IdentityMemory.kt:48-`), the differences are judged from a found identity (`SongLookup.kt:~90`, `judge`) | a miss (`NotFound`, `Unsure`, an old identity without editions) as `askAgain` does; a found identity stays |
| `COVER` | `CoverMemory` (`CoverMemory.kt:11-28`: `NoneFound`, `KeptByOwner`…), `CoversFound` (the picture of a declined row is deleted with it, `Suggestions.kt:~415`) | `NoneFound` as `askAgain`; whether a "found" state without its picture stops the step: to verify |
| `LYRICS` | `PipelineMemory` (`Memory.NoLyrics`, `Failed`, taken back) | `NoLyrics` as `askAgain`; `Failed` and taken back are Retry's (D), not the way back's |
| `GENRE`, `MOOD` | `GenreMoodMemory`, per field (`remember(genre=…)`, `GenreMoodMemory.kt:99-100`) | that field only, to "new"; the other field stays |
| `BPM` | `TempoMemory` (the heard value; the owner's stays, `TempoMemory.kt:43-49`) | the heard value only; to verify that a method for it exists (`forget` at line 62 forgets the row) |

12. **What the app does next.** The song is requeued and one follow-up run is started, exactly as Retry does (`SongRetry.kt:51-52`: `queue.requeue(song)`, `scheduler.enqueueFollowUp(ExistingWorkPolicy.KEEP)`): **not at once in the app, not in the tap**; with the job's own constraints. Items the app does only while the phone charges (tempo, the alignment of lyrics, the hearing for genre and mood, the quality check: `sync_bpm`, `sync_quality`, `SPEC-status.md` 5) wait for the charger as for any song. Which items are charger-only is not verified per item here; the task derives it from the real due-lists. In the manual mode the result is a suggestion again (the song reads "1 suggestion" in the row); in "Just do it" the run writes as for any song. **The tap itself writes nothing and sends no write request** (`SPEC-write-grants.md` R4: only an owner's tap that writes may send it).
13. **Work left (CLAUDE.md "Work left").** A declined item is a thing the app sets aside; its way back to work is the button (8, 9) and the requeue (12) in the same task, so the song counts as work left (`SongQueue.queuedCount`) the moment the tap commits. Test: a song that arrives declined (a song with a no) gets the card and the button; after the tap the queue holds it.
14. **Triggers (CLAUDE.md "Triggers").** Who can cause the change "a no is gone": the owner's tap (this), Retry before this spec (no more, D), a song really gone (`goneFollow`, `IndexWiring.kt:30-42`; unchanged: a file that only left the scope keeps its noes). The app itself never deletes a no. The way back changes no media row: it starts no trigger job by that; its test shows that the media stamp, the index row and the list's "just became done" highlight do not change, and that after the follow-up the app does not suggest a declined item again on its own (the no is gone, so it does suggest the item again; the owner can decline again, which gives a new no, no loop).
15. **Ways a write can end (CLAUDE.md "Memories").** The way back writes only the queue database: **done** (rows deleted, memory forgotten, queued), **already gone** (nothing), **changed** (nothing), **gone** (nothing), **busy** (nothing), **database error** (rolled back: nothing, the text says so), **killed** (the transaction is atomic: before the commit nothing, after it the rows are gone and the requeue is missing; the next periodic run does not pick the song up, so the card's line is gone but the song is not queued: **the requeue is inside the same transaction** as the deletion (`SongQueue` is a table of the same database; to verify that `requeue` can run in a caller's transaction), and only the `enqueueFollowUp` (the WorkManager call) follows the commit; a kill between them costs one run's delay, never the way back). Test: the table.

| Key | Where | Today EN | Today DE | Proposed EN | Proposed DE |
| --- | --- | --- | --- | --- | --- |
| `song_declined_title` (new) | heading of the card | none | none | Declined by you | Von dir abgelehnt |
| `song_declined_text` (new) | one line under it | `song_sugg_declined` (after "Decline all" only): "Declined. The app will not suggest these again while the file says what it says now." | "Abgelehnt. Die App schlägt das nicht noch einmal vor, solange die Datei sagt, was sie jetzt sagt." | The app does not suggest these again while the file says what it says now. | Die App schlägt das nicht noch einmal vor, solange die Datei sagt, was sie jetzt sagt. |
| `song_declined_back` (new) | the button of each line | none | none | Suggest it after all | Doch vorschlagen |
| `song_declined_back_for` (new, %1$s = item) | spoken label of the button | none | none | Suggest %1$s after all | %1$s doch vorschlagen |
| `song_declined_done` (new, %1$s = item) | note after the tap | none | none | The app will look at %1$s again at its next run. | Die App sieht sich %1$s beim nächsten Lauf noch einmal an. |
| `song_declined_done_charger` (new, %1$s = item) | the same for charger-only items | none | none | The app will look at %1$s again the next time the phone charges. | Die App sieht sich %1$s noch einmal an, sobald das Handy das nächste Mal lädt. |
| `song_declined_gone` (new) | already gone | none | none | This answer was already gone. | Diese Ablehnung gab es schon nicht mehr. |
| `song_declined_changed` (new) | changed | none | none | The file changed meanwhile. Nothing was changed here. | Die Datei hat sich inzwischen geändert. Hier wurde nichts geändert. |
| `song_declined_busy` (new) | busy | `song_look_busy`: "The app is working on other songs right now. Try again in a moment. Nothing was changed." | "Die App arbeitet gerade an anderen Songs. Versuche es gleich noch einmal. Geändert wurde nichts." | The app is working on this song right now. Try again in a moment. Nothing was changed. | Die App arbeitet gerade an diesem Song. Versuche es gleich noch einmal. Geändert wurde nichts. |
| `song_sugg_gone`, `song_sugg_no_room` (existing) | gone, no room | texts in `values/strings.xml:736,739` | existing | reused as they are | reused as they are |
| `song_sugg_declined` (existing) | after "Decline all" | as above | as above | ends with "You can take it back under “Declined by you”." | endet mit „Unter „Von dir abgelehnt“ kannst du es zurückholen.“ |

### C. Low quality promises nothing

**How quality reaches the bar** (read): `barView` (`BarView.kt:53-78`) hands `qualityMet(qualityVerdict(song.file, deep))` to `checkBar`; `quality_met` is false only for a **red** light (`core/src/quality/mod.rs:242-245`), so yellow meets the bar. The light is the worst of the rules (`quality_verdict`, `mod.rs:168-`): red for a low bit depth (lossless), a low bitrate or sample rate (the file's metadata), a spectrum that ends far too early (`LowCutoff` from the check), ten or more damaged places, or a file that cannot be decoded (`Reason::Unreadable`); an unknown main fact lowers to yellow only (`mod.rs:~205-212`). `DeepCheck` is `NotChecked` until the charger check ran (`SPEC-quality-check.md` 3, 4). `Examined.Unsupported` (Opus, ALAC, WAV, or a file that threw: `SPEC-quality-check.md` 7, 8) is "cannot be checked": the light is the metadata's.

16. **A new state `MarkState.LOW_QUALITY`** for the item `QUALITY` when `qualityMet` is false. The mark carries no reason; the song view's quality card already lists the findings (`song_check_*`, `SPEC-quality-check.md` 3). It stays a gap (`BarView.gaps` names it, "Only gaps" keeps it, the row says it) and is drawn as today's dashed ring (it cannot be filled), with its own words. Each case:

| Case | Light | Mark of the item `quality` | Text |
| --- | --- | --- | --- |
| Metadata red (low bitrate, sample rate or bit depth), check not run yet | red | `LOW_QUALITY` | quality text (17) |
| Metadata red, check done (any result) | red | `LOW_QUALITY` | quality text |
| Metadata green or yellow, check not run yet | green or yellow | `MET` now; may become `LOW_QUALITY` after the charger check | none; the card's `song_check_not_yet` says it is not checked |
| Check finds a spectrum that ends too early (red) | red | `LOW_QUALITY` | quality text |
| Check finds 1 to 9 damaged places | yellow | `MET` | none (the card says "Damaged: n places") |
| Check finds 10 or more damaged places, or the file cannot be decoded | red | `LOW_QUALITY` | damaged text (17), the app cannot repair a file either |
| Cannot be checked (Opus, ALAC, WAV, check threw) and metadata not red | green or yellow | `MET` | none; `song_check_cannot` stays |
| Cannot be checked and metadata red | red | `LOW_QUALITY` | quality text |
| The owner switched quality off the bar | | no mark | none (`settings_sub_quality`) |

17. **The texts.** The mark's own sentence (legend, the line under the item, the quality card, the summary's long form) is the owner's text: "Sound quality is low. The app cannot change that; only a better file can." The song view picks the damaged variant for the two damage rows of the table (the reasons are in `QualityView.reasons`, `SongStateBuilder.kt:107`). The strip's spoken text is the short form. The summary's short piece goes after "declined by you" (5).
18. **It never says "yet" and never "in this version".** The item is not in `fillable_items()` and will not be: the spec says so and a test over the strings pins that no quality text contains "yet" or "noch nicht" (a test over the resource files, not a promise in prose).
19. **Memory and triggers.** The verdict is kept per stamp (`SPEC-quality-check.md` 5); nothing here writes it. The mark follows the verdict, so a song turns `LOW_QUALITY` when the check finds red (the list's "just became done" highlight must not play for a song that goes the other way: it only plays for songs that become done; test).

| Key | Where | Today EN | Today DE | Proposed EN | Proposed DE |
| --- | --- | --- | --- | --- | --- |
| `song_mark_low_quality` (new) | strip dot, spoken | `song_mark_missing_unfillable` | "Fehlt, in dieser Version nicht ergänzbar" | Sound quality is low | Klangqualität ist niedrig |
| `marks_low_quality` (new) | legend, line under the item | `marks_unfillable` | "Fehlt, das kann diese Version noch nicht ergänzen" | Sound quality is low. The app cannot change that; only a better file can. | Die Klangqualität ist niedrig. Das kann die App nicht ändern; nur eine bessere Datei hilft. |
| `song_bar_low_quality` (new) | summary's short piece | "quality cannot be filled in this version yet" (`song_bar_unfillable`) | "Qualität lässt sich in dieser Version noch nicht ergänzen" | sound quality is low | Klangqualität ist niedrig |
| `song_quality_cannot_change` (new) | line in the quality card for a red light | none | none | Sound quality is low. The app cannot change that; only a better file can. | Die Klangqualität ist niedrig. Das kann die App nicht ändern; nur eine bessere Datei hilft. |
| `song_quality_damaged_cannot_change` (new) | the same for the damage rows | none | none | The file is damaged. The app cannot repair it; only another copy can. | Die Datei ist beschädigt. Das kann die App nicht reparieren; nur eine andere Kopie hilft. |

### D. Retry for the whole song

20. **What is lost today and what is lost after this.** Today (`SongRetry.kt:40-52`): the memories of `pipeline`, `identify`, `cover`, `tempo`, `quality`, `genre-mood`, the covers the swipe found, the suggestions, the noes; the song is requeued. After: the same **except the noes** (line 50 goes, and the comment at lines 47-49 with it). The suggestions that wait are still dropped (`Suggestions.forget`, line 49): they are brought anew by the run; their ticks go. This reverses the Retry rows of `SPEC-suggestions.md` 9, 12 and the `pipeline-28` table ("Retry: all rows and noes of the song go" becomes "all rows go; the noes stay"), and `SPEC-suggestions.md` 181 ("Retry forgets it"). A consequence the owner should know: after Retry a song with a no still gets no suggestion for that item; the way back (B) is how it comes back.
21. **Retry takes the song's claim** like "Accept" and the way back: today it does not (`SongController.kt:732-736`: `withContext(io + NonCancellable) { … retry(it) }`), so a job writing the memory at the same moment can put a memory back after the forget. Busy: nothing changed, the text of `song_look_busy`'s kind. (Claude's addition, not asked; open question 7.)
22. **Where.** In the song view's menu "More" (`SongMenu`, `SongLookupParts.kt:55-85`; at the moment one entry, "Look for suggestions"), as a second entry, shown only when it is offered. The button leaves the lyrics card (`SongParts.kt:540-546`, `SongScreen.kt:260`, `SongRoute.kt:89`, the parameter `onRetry`). A confirm dialog before it runs, because it is destructive (open question 6).
23. **When it is offered:** whenever a miss or a failure is remembered for any item **at the view's stamp**, or the song is left alone: `Memory.NoLyrics`, `Failed`, taken back (`PipelineMemory`, also `takenBack` at `SongStateBuilder.kt:136`); `Recalled.NotFound`, `Unsure` (`IdentityMemory`); `CoverRecalled.NoneFound`; a genre or mood field with "nothing heard" or "cannot be heard" (`GenreMoodMemory`, `FieldState`); the existing lyric lines (`NothingFound`, `Failed`, `TakenBack`, `SongStateBuilder.kt:131-133`). **Not offered** for "cannot be checked" of the quality (a format the core cannot decode stays so; `SPEC-quality-check.md` 7). Which tempo and cover states count as a miss is not verified; `tempo` has no miss state in what was read (`TempoMemory` keeps a heard value, no failure). Replaces `canRetry` (`SongStateBuilder.kt:130-137`, `SongState.kt:118-133`) with a value computed from the stores in one function (`RememberedMisses`), so the card and the menu read the same.
24. **How it differs from "Look for suggestions".** "Look for suggestions" (`SongLookup.kt:93-153`) runs **in the app, now**, for this one song, in the owner's tap; it forgets only the misses of `askAgain`, keeps suggestions, noes, tempo, quality and mood, **leaves a failed or taken-back song alone** (`LeftAlone`, line 99-100, text `song_look_left_alone`: "…Retry brings it back."), and **writes in "Just do it"** (`song_look_written`). Retry runs **later, through the job** (requeue and follow-up, `SongRetry.kt:51-52`), forgets everything above, brings a left-alone song back, and writes nothing at the tap. In "Just do it" Retry writes nothing; the run it starts does, as for any song. Recommendation (open question 1): keep two entries, with a line under each that says which is which.
25. **The confirm dialog says what is lost.**

| Key | Where | Today EN | Today DE | Proposed EN | Proposed DE |
| --- | --- | --- | --- | --- | --- |
| `song_retry` (existing) | menu entry (was the button in the lyrics card) | Retry | Nochmal versuchen | Look again from the start | Noch einmal von vorn suchen |
| `song_retry_hint` (new) | line under the entry | none | none | Forgets what the app found and could not find for this song. | Vergisst, was die App zu diesem Song gefunden und nicht gefunden hat. |
| `song_look_hint` (new) | line under "Look for suggestions" | none | none | Looks now, with what the app remembers. | Sucht jetzt, mit dem, was die App behalten hat. |
| `song_retry_title` (new) | dialog | none | none | Look at this song again from the start? | Diesen Song noch einmal von vorn untersuchen? |
| `song_retry_text` (new) | dialog | none | none | The app forgets what it found and what it could not find, and the suggestions that wait for this song. Then it looks again at its next run. What you declined stays declined. | Die App vergisst, was sie gefunden und nicht gefunden hat, und die Vorschläge, die für diesen Song warten. Danach sucht sie bei ihrem nächsten Lauf noch einmal. Was du abgelehnt hast, bleibt abgelehnt. |
| `song_retry_confirm` (new) | dialog button | none | none | Look again | Noch einmal suchen |
| `song_retry_cancel` | dialog button | `song_undo_cancel` "Cancel" (reused) | "Abbrechen" | reused | reused |
| `song_fact_not_recognised_text` (existing) | not recognised | "No recording at MusicBrainz matches the title, artist and length. Retry asks again." | "Keine Aufnahme bei MusicBrainz passt zu Titel, Künstler und Länge. „Nochmal versuchen“ fragt erneut." | No recording at MusicBrainz matches the title, artist and length. “Look again from the start” in the menu asks again. | Keine Aufnahme bei MusicBrainz passt zu Titel, Interpret und Länge. „Noch einmal von vorn suchen“ im Menü fragt erneut. |
| `song_look_left_alone` (existing) | Look: left alone | "The app leaves this song alone for now. Retry brings it back." | "Die App lässt diesen Song vorerst in Ruhe. Mit „Nochmal versuchen“ kommt er zurück." | The app leaves this song alone for now. “Look again from the start” brings it back. | Die App lässt diesen Song vorerst in Ruhe. Mit „Noch einmal von vorn suchen“ kommt er zurück. |

(German "Künstler" in `song_fact_not_recognised_text` becomes "Interpret", the word of `bar_item_artist`; the word list of decision 5 settles it for good.)

### E. The row

26. **One line, a lead and at most one tail.** The lead is as today and may be cut with an ellipsis; the **tail is never cut** (a separate `Text` in a `Row` after a `Modifier.weight(1f, fill = false)` lead; today's single `Text` with `maxLines = 1` cuts the end, `ListParts.kt:722-731`, which would cut the new part). The lead is chosen as now (`ListParts.kt:693-717`): the suggestions' note in the manual mode (`row.countSuggestions && row.suggestions > 0`), else the lyrics' state (`row.lyrics`), else "Meets the bar" (`row.meetsBar`), else "Missing: …". The tail is the first of: **other gaps** (gaps that the lead does not name: not the lyrics when the lyrics' state is the lead, not the items that wait when the suggestions' note is the lead; quality counts as a gap), then **declined** (D items), else none.
27. **The row model.** `SongRow` (`ListState.kt:19-40`) gets `declined: Int` (the number of `DECLINED` suggestion items, title and artist one) and `moreGaps: Int` (computed by the builder from the standing, `ListStateBuilder.kt:263-275`, not by the composable); the composable only chooses by the table. `lyricsOf` (`ListStateBuilder.kt:237-`) is unchanged: it returns null when the lyrics are met, settled by a waiting suggestion or a no.

| # | Situation | Lead | Tail | EN example | DE example |
| --- | --- | --- | --- | --- | --- |
| 1 | Met all | Meets the bar | none | Meets the bar | Erfüllt die Messlatte |
| 2 | Met all, one declined | Meets the bar | declined | Meets the bar · 1 declined | Erfüllt die Messlatte · 1 abgelehnt |
| 3 | Lyrics queued, nothing else | Lyrics: queued | none | Lyrics: queued | Songtext: eingereiht |
| 4 | Lyrics queued, cover and mood missing | Lyrics: queued | 2 more missing | Lyrics: queued · 2 more missing | Songtext: eingereiht · 2 weitere fehlen |
| 5 | Lyrics nothing found with date, cover missing | Lyrics: nothing found · asked again on 12 Dec | 1 more missing (never cut) | Lyrics: nothing f… · 1 more missing | Songtext: nichts gef… · 1 weiterer fehlt |
| 6 | Lyrics failed, one declined | Lyrics: failed | declined | Lyrics: failed · 1 declined | Songtext: fehlgeschlagen · 1 abgelehnt |
| 7 | Missing cover and mood | Missing: cover, mood | none | Missing: cover, mood | Fehlt: Cover, Stimmung |
| 8 | Missing cover, one declined | Missing: cover | declined | Missing: cover · 1 declined | Fehlt: Cover · 1 abgelehnt |
| 9 | Only quality low | Sound quality is low | none | Sound quality is low | Klangqualität ist niedrig |
| 10 | Quality low and cover missing | Missing: cover | low quality | Missing: cover · low quality | Fehlt: Cover · Qualität niedrig |
| 11 | Manual: 2 suggestions, mood missing without one | 2 suggestions | 1 more missing | 2 suggestions · 1 more missing | 2 Vorschläge · 1 weiterer fehlt |
| 12 | Manual: 2 suggestions, nothing else, one declined | 2 suggestions | declined | 2 suggestions · 1 declined | 2 Vorschläge · 1 abgelehnt |

(Rows 9 and 10: quality is named by the item "quality" in `Missing:` today; the lead 9 is a new short form and 10 puts it in the tail so the list does not say "Missing: quality", which promises a fix. A tail is exactly one of: more missing, low quality, declined; the first that applies wins; order of precedence in 26 with low quality between more missing and declined.)

| Key | Where | Today EN | Today DE | Proposed EN | Proposed DE |
| --- | --- | --- | --- | --- | --- |
| `row_declined_tail` (new, plural) | tail | none | none | · %1$d declined | · %1$d abgelehnt |
| `row_more_missing_tail` (new, plural) | tail | none | none | · %1$d more missing | · %1$d weiterer fehlt / · %1$d weitere fehlen |
| `row_low_quality_tail` (new) | tail | none | none | · low quality | · Qualität niedrig |
| `row_low_quality` (new) | lead, quality only | `row_missing` with "quality": "Missing: quality" | "Fehlt: Qualität" | Sound quality is low | Klangqualität ist niedrig |
| `row_meets`, `row_missing`, `row_lyrics_*`, `row_suggestions` | lead | as today (`values/strings.xml:219-226`, `772-775`) | as today | unchanged | unchanged |

## Testing Strategy

Tests first, each seen red for the right reason; the list of those not seen red goes into the report of the task.

- **State, no Compose** (`BarStandingTest`, `BarViewsTest`, `ListStateBuilderTest`, `SongStateBuilderTest`, `SongRetryTest`): rules 1 to 7, 16 and 20 to 23; the order of `standingOf` (met beats declined; a no that no longer holds reads missing); title and artist as one item with two marks; the list's folding and "Only gaps" with a declined and a low-quality song.
- **Real stores, no fakes of what a store answers** (CLAUDE.md "Test inputs", "Reads that decide"): the way back over the real `QueueDatabase` (Robolectric) with the real `Declined`, `Suggestions`, the memories and `SongQueue`; the fake of the system is the library's, as it behaves (stamp gone, changed, busy claim). A test per item of rule 11's table runs the **real step** with fakes for LRCLIB, MusicBrainz, the cover archive, the hearing and the tempo measure: after the way back and one run the song has its suggestion again; where it does not, the table gets its forget.
- **Every answer the source can give** for the reads that decide (CLAUDE.md): the stamp read answers gone, same, different, throws; the delete answers 0, 1 or several rows; a no without a value, with a value, for two values; the song's row missing from the index (the view's stamp unknown: nothing is deleted on that word).
- **Ways to end** (rule 15) and **who holds the stamp** (rule 10): one row of each table is one test.
- **Triggers:** the way back and Retry change no media stamp and no index row; the app's own run does not delete a no (a run over a declined song, ten times, leaves the no); the declined card does not appear for a song without a no.
- **Work left:** a declined song gets a button; after the tap the queue holds the song; Retry offers itself for each remembered miss and for no other state; both entries are in the menu.
- **Background work in tests** (CLAUDE.md): every test that starts a run, the claim or a view model's first build waits for its end, no sleeping.
- **Compose and native graphics** (CLAUDE.md "layout that depends on text widths"): the row for every line of rule 27's table in English and German at font scale 1.0 and 2.0, with a long title and a long German lead ("Songtext: nichts gefunden · neue Suche am 12. Dez."): the tail is whole, the lead is cut; the strip with the new segment; the dialog of marks with all five states; the card "Declined by you" with a long item name.
- **Resources:** `StringsTest` (both languages carry the same keys); a test that no quality string contains "yet", "noch nicht", "this version" or "dieser Version" (rule 18).
- **On the phone** (owner's steps 2, 3 and 8 of `docs/user-view-release-8.md`, with the screenshots read before the owner is told; the display off after the test): in Ask first decline one item; read row, strip, legend, summary, card; take it back; a song with a red quality light; a song with queued lyrics and a missing cover.

## Boundaries

- **Always:** one fact is told one way in strip, legend, song view, summary and row (a declined item is "declined by you" everywhere, never "missing"); a no is deleted only by the owner's tap on that item, or when the song is really gone; nothing is deleted on the word of a stamp or a view that may be behind.
- **Ask first:** a way back that runs in the app at once; any text that promises a repair; a new write path.
- **Never:** Retry or the way back deleting a no of another item; a text with "yet" or "in this version" for quality; a tap on the way back that writes the file.

## Success Criteria

1. The tests pass; `scripts/check.sh task` is green.
2. Pixel 9, Ask first, one item declined: the strip shows the fourth mark, the legend names it, the song view says "declined by you", the row says "Meets the bar · 1 declined", the song is under no "Only gaps"; no place says "cannot be filled".
3. The button "Suggest it after all" brings back that item only: its suggestion is there after the next run, the other declined item is still declined.
4. A red-light song says "Sound quality is low. The app cannot change that; only a better file can." and stays under "Only gaps".
5. A song that failed, not recognised, or with no cover found offers "Look again from the start" in the menu, with a dialog that says what is lost; after it the declined items are still declined.
6. A song with queued lyrics and a missing cover shows both on its row, whole, also at font scale 2.0 in German.

## Open questions for the owner

1. **One control or two for "Look for suggestions" and Retry?** Recommendation: two entries in the menu, one line under each (rule 24), because the first runs now with what the app remembers and the second forgets and runs later; merge only if the phone steps show the owner mixes them up.
2. **The strip's mark for "declined"** (two halves with a gap, a minus in the dot): drawing and icon to approve. Recommendation: as written in rule 3, drawn first in the drawings folder.
3. **The way back runs at the next run, not at once in the app.** Recommendation: next run (rule 12), so that the tap writes nothing in "Just do it" and the song counts as work left; "at once" would be a second "Look for suggestions".
4. **One tail only on the row** (rule 26). Recommendation: yes; the strip and the song view carry the rest.
5. **Damaged files:** the same mark as low quality with their own sentence (table 16, `song_quality_damaged_cannot_change`). Recommendation: yes; "only a better file" is wrong for a file another copy would fix.
6. **A confirm dialog before Retry** (rule 22). Recommendation: yes; it is the one control that forgets.
7. **Retry takes the song's claim** (rule 21; Claude's addition). Recommendation: yes, else a running job can put a memory back right after the forget.
8. **The title of the card and the word "Retry"** wait for the word list (decision 5); the German "Songtext", "Interpret" and "Stimmung" follow today's strings. Recommendation: keep the proposals; the word-list pass renames.
9. **What `SongParts.kt:380` and `SongTempo.kt:162` draw for a settled cell** is not verified; the first app-shell task reads them and the owner sees the result in the screenshots.

## Tasks (in dependency order, tests first; app-shell-100 to 119 are reserved for this spec, library-63 and pipeline-52 are the next free numbers of those modules plus 20)

| Task | Size | What | After |
| --- | --- | --- | --- |
| app-shell-100 | S | `MarkState.DECLINED` and `shownOn`; tests `BarStandingTest.aDeclinedItemIsDeclinedNotMissing`, `…metBeatsDeclined`, `…aNoThatDoesNotHoldReadsMissing`, `…titleAndArtistAreOneNo`, `…aDeclinedSongStillMeetsTheBar`, `…declinedIsNoGap` (rules 1, 2) | |
| app-shell-101 | S | `MarkState.LOW_QUALITY` from the verdict; tests `BarViewsTest` over the nine rows of table 16 (rule 16), `…lowQualityStaysAGap` | 100 |
| app-shell-102 | S | Strip segment, dot, legend lines, `words`, spoken texts EN and DE, `ic_declined` (rules 3, 4, A table, C table); native-graphics test of the strip and the dialog | 100, 101, owner's drawing |
| app-shell-103 | S | `barSummary` (rules 5, 17) and the quality card's line; tests `SongTextsTest.summaryOrder` and the string test of rule 18 | 100, 101 |
| app-shell-104 | S | `SongRow.declined`, `moreGaps` and the pure row resolver (lead, tail) of rules 26, 27; tests for all twelve rows of the table | 100, 101 |
| app-shell-105 | M | `RowNote` with the tail that is never cut, texts EN and DE; native-graphics test at font scale 1.0 and 2.0, long German lead | 104 |
| library-63 | S | `Declined.takeBackIn` (item and `file_said`, all values, returns the count) and the requeue inside a caller's transaction; tests: deletes only that item, only that `file_said`, never another song; 0 rows is a count of 0; rolled back with the rest | |
| pipeline-52 | S | One-item "ask again" next to `SongLookup.askAgain` for the table of rule 11, for the view's stamp only; the test per item runs the real step (red first: before it the suggestion does not come back where the memory blocks) | library-63 |
| app-shell-106 | M | `TakeBack` in `shell/owner`: claim, stamp comparison, one transaction, the results (done, already gone, changed, gone, busy, no room); the table of rule 10 and the ways to end of rule 15 as tests; no write request, no media change (rule 14) | library-63, pipeline-52 |
| app-shell-107 | M | The card "Declined by you" and its button, the controller, the result notes EN and DE; tests: the card for every declined item, none without; the work-left test of rule 13 | 100, 106 |
| app-shell-108 | S | After the commit: `enqueueFollowUp`; the text for charger-only items; test that a kill between commit and enqueue leaves the song queued | 106 |
| app-shell-109 | S | Retry no longer deletes the noes (`SongRetry.kt:50`, its comment), `SongRetryTest` changed with it; update `SPEC-suggestions.md` 9, 12, 181 and the pipeline-28 table (the spec first, in this task's first commit) | |
| app-shell-110 | S | `RememberedMisses` replacing `canRetry` (rule 23), over every memory state; tests: each miss offers it, each of the other states does not | 109 |
| app-shell-111 | M | Retry moves to the menu, the confirm dialog, the claim (rules 21, 22, 25); the button leaves the lyrics card; tests incl. `Busy`, the work-left test, the "Just do it" case (nothing written at the tap) | 108, 110 |
| app-shell-112 | S | The texts that name Retry (`song_fact_not_recognised_text`, `song_look_left_alone`) and the hints; strings test | 111 |
| app-shell-113 | S | `StringsTest` parity, the "no yet" test, German proofread (umlauts, "die App") | 102, 103, 105, 107, 112, owner's texts |
| app-shell-114 | S | Update `SPEC-app-shell.md` (strip, row, legend), `SPEC-quality-check.md` 4 and this spec's status after the owner's answers | 113 |
| app-shell-115 | S | The phone: steps 2, 3 and 8 with screenshots read; findings into `tasks/todo.md` | 114 |

app-shell-116 to 119 are free. Each task ends with `scripts/check.sh task` green and a read of the diff before the commit.
