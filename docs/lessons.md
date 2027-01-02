# Lessons

Read through: 7a4309d1 (2027-01-02, before release 16.1, with pull request 65, by the subjects of the commits of its pull requests; before that 5f63a243, 2027-01-01, before release 16.0, in the same way, d52e20db, 2026-12-31, before release 15.0, in the same way, 7caead0, 2026-12-30, before release 14.0, by the subjects and the messages of the fixes, 76f5b554, the same day, before release 13.0, f379484c, the same day, before release 12.1, bd9f2a16, the same day, before release 12.0, by the subjects and the messages of the fixes; before that 66376675, 2026-12-29, d7a887bd, the same day, before release 11, 2b5d7655, the same day, before release 10, cf870484, 2026-12-28, f0c4f98, the same day, before release 9, 15da14c, 2026-12-23, read on 2026-12-28 by the subjects and, for the fixes of 2026-12-23, their sections in the specs, 80e448c, 2026-12-20, 37e02d9, 2026-12-15, 6fc1627, 2026-12-11, cd2e08d, 2026-12-08, 32db81b and c7ac7d0, the same day, and dea5732, 2026-12-05). The commits up to 2026-12-01 were read by their subjects
only; the entries below come from the two days whose work is on record in `tasks/todo.md`.

<!-- Before every release, read the commits since the one named above and look for work that
was done twice: a fix of a fix, a check that was red for a reason seen before, a correction by
the owner. Write one entry per finding, then move the line above to the newest commit read.
A lesson seen a second time becomes a rule in CLAUDE.md, and its entry says so. A lesson that
names nothing of this project is proposed to the owner for `house-rules`. -->

## What is held back for being too soon is the last word when nothing follows

- **Seen:** 2027-01-02, on the Pixel 6 (#65): the notification said "0 of 17" for minutes while the card said "3 of 17".
- **What happened:** at most one posting a second was kept by dropping what came inside the second. Three quick songs were followed by a long one, so the dropped value was the newest for as long as that song took.
- **Next time:** whatever limits how often something is shown keeps the last value and shows it when the time is over; its test ends with a pause, not with a next value.
- **Became a rule:** not yet.

## A switch that needs a permission starts its work before the permission is there

- **Seen:** 2027-01-01, on the Pixel 6 (881400c): turning on "Install updates by themselves" started the daily job at once, a moment before anyone could give Android's permission on its own page. The job
  ended for want of it, and the next one was a day away.
- **What happened:** the spec had a rule for the switch and one for the permission, and no test ran the two in the order a person does.
- **Next time:** a switch that leads to one of Android's pages has a test in that order: the switch on, the work begins, the permission comes.
- **Became a rule:** not yet.

## The sign for waiting made the wait longer

- **Seen:** 2027-01-01 (#59): a turning record was put where the list loads, and in the emulator the cold start went from 8 to 10 seconds to 12 and more than 30.
- **What happened:** every frame of an animation costs work, and at a cold start it takes the cores from the very thing it waits for. The emulator draws with the CPU, so it showed what a phone may hide.
- **Next time:** what is shown during a start is drawn once; a change to the start has its time compared before and after.
- **Became a rule:** not yet.

## A lower priority was taken for free

- **Seen:** 2027-01-01, on the Pixel 6 before release 16.0 (#59, taken out by #63): the timing of lyrics got Android's background priority so that the app opens sooner, and a song then took 11:13 minutes
  instead of 5:03.
- **What happened:** the cost was reasoned about and not measured. With that priority the cores stayed at a low clock even with the phone left alone, and the app opened no sooner for it.
- **Next time:** a change to the priority or the threads of the models has the time of one song measured on the phone before and after, with the phone left alone, before it goes to `main`.
- **Became a rule:** not yet.

## The error of a full phone was made up in a test

- **Seen:** 2027-01-01, in the review before release 16.0: the fake installer failed with "ENOSPC", which is what a write into a file says. Android's installer has other words, so a full phone would have
  counted as a refusal and the version would never have been tried again.
- **What happened:** the text was taken over from the test of the download. It is the rule "Test inputs" once more.
- **Next time:** where the other side's words are not defined, the code asks for the fact (the free space) and does not read the words.
- **Became a rule:** 2026-12-18, `CLAUDE.md` ("Test inputs").

## A page that counts is drawn with next to nothing, and on the day after

- **Seen:** 2026-12-31, twice in the Wrap-Up: the owner saw on his phone how odd the ring looks with three improvements (84a0fe3), and the review before the release
  found that on 1 January a December with every song in it would be named the strongest of two months.
- **What happened:** the drawings, the pictures and the tests were made with a full year. Every phone begins with a handful of songs, and time goes on without a new one.
- **Next time:** a page that counts has its pictures and tests with one, with three and with a full set, and with a "today" in a month without anything.
- **Became a rule:** not yet.

## Tests that come after the code have to be made red afterwards

- **Seen:** 2026-12-31: the tests of the Wrap-Up came after its code, and the owner asked about it.
- **What happened:** to know that they test anything, the code was broken in 50 places (ae0b8bf, 8e8c438); two breaks had turned nothing red. That cost two rounds of CI and a repair.
- **Next time:** spec, test, code. Where the tests run only in CI, the test is pushed alone and read there before its code follows, and a test that stays red with the code is looked at itself
  (1d7317b, 6b308f1).
- **Became a rule:** not yet; it is the order of the skill `test-driven-development`.

## Branches built side by side give the same number twice

- **Seen:** 2026-12-30, twice: four task numbers when the pull requests of release 13 were brought together, and `app-shell-250` when those of release 14 were.
- **What happened:** each thread read the plan, took the next free number and could not see that another did the same an hour before.
- **Next time:** each thread gets a range of its own when it starts, and whoever brings the branches together looks for doubles first.
- **Seen again:** 2026-12-31, twice: `app-shell-300` to 302, and the notification id 9, which the Wrap-Up and the updater had both taken. Git merged that without a
  conflict, and one notification would have replaced the other. `NotificationIdsTest` now fails on it.
- **Became a rule:** 2026-12-30, `CLAUDE.md` ("Numbers in parallel").

## A new store of the owner's is unknown to everyone who writes, counts or promises

- **Seen:** 2026-12-30, five times in the review of release 14: the pasted texts (`owners_lyrics`) were not known to the last look before the job's
  write, to the suggestions, to the count of songs that wait for the app, to the status card and to "Start over".
- **What happened:** the spec listed every way the timing can end. It did not list who else writes the same item of the file, who counts work and
  who tells the owner what comes next. Near to "What a new feature takes out of a store is missed by whoever looks it up there".
- **Next time:** the spec of a new store has a table of everyone who writes, suggests, counts, forgets or announces the same item, each with a test.
- **Became a rule:** not yet.

## A condition that stops everything needs more than one witness

2026-12-30: with release 13 a run took one host that could not be found for "no internet" and asked nobody any more. The songs behind waited, the next run began with the same
song, and so on for ever, with every other service up. The test held exactly that ("tried once a run"), because the fake network was away for all. The review before the release
found it, not a test and not two rounds on the phone. A flag that stops a whole run says in its spec what proves it, and has a test in which only one of the things it
speaks for is away.

## A test of a look measures what is drawn

2026-12-30: the owner saw on his phone that the text was very thin. The font was a file with an axis for the weight, and
`Font(file, weight)` without the axis named draws the file's default, 200, whatever weight is asked for. No test saw it: they asked which
weight a style has, not how wide it is drawn. The first tag of 12.0 stood on that commit, and the release was built twice (ecc4e7df). A new font, colour or
shape gets a test that compares two drawn results that must differ, and the picture is laid beside the drawing.

Settled on 2026-12-31: `SongDeclinedYearTest.aDeclinedYearOfASongThatHasOneHasACardAndAWayBack`, red in CI twice, was no fault of the test. The
note after "Suggest it after all" depended on whether another build of the view judged the song between the commit and the read; the tap judges
itself now (SPEC-standings, "Judged at once for every song").

## A squash merge takes the floor guard's reasons along

2026-12-30: release 12.0 was green in its pull request and red on `main` (38e44c34). Two commits of the branch gave their reasons for tests that were taken out
(`Tests-removed:`, the heading "News" that the new page "About" no longer has); the squash wrote a message of its own without them, and the floor guard on `main`
reads only that. The tests, the build and the journeys were green there. A commit on `main` cannot be mended, and a tag needs a green one, so another commit had
to follow. Before a squash merge: `git log main..HEAD --format=%B | grep -E '^(Test-deleted|Tests-removed|Exception-approved):'`, its lines go into the
squash's message, and the message is tried: `git merge --squash <branch>` in a worktree on `main`, then `python3 scripts/floor_guard.py --message <file>`
there. (With `--base` on the branch it also reads the branch's messages and is always content.)

## A finished page is laid beside its drawing

2026-12-30: the approved drawing of the duplicates had space between the title and the card and a button "Zurückholen"; the app had neither, and the owner saw the
card's faults himself (582bb191, 12aaa60d, bd9f2a16). The tests asked whether the texts are there, not where. Before a page counts as built, its picture is
compared with the drawing: every word, the space, and the lines at which icons and texts begin beside the neighbours.

## Where the tests run only in CI, a commit is read once more before it is pushed

2026-12-28 and 2026-12-29: the parts of release 12 were built without the Android SDK, and CI found one after the other what a compiler or a
formatter says in seconds (043ddda0, b71684cf, b25531ae, 16127353), and tests that expected the screens of before (747cc493, ab786f67, 96422498).
Every round costs about 11 minutes. Before the push: ktfmt over the changed files, every use of a changed name and a changed screen searched in the
tests, and the database's version looked up in them.

## Work on two branches takes the same number

2026-12-28 and 2026-12-29: backup and duplicates both took database version 26, and releases 11 and 12 both had a task `app-shell-174`. Whoever begins a branch
beside another looks for the highest number on all open branches, and the merge looks for doubles.

## A commit is there when the branch shows it

2026-12-29: the floor guard refused a merge's commit, and the checklist already said "merged". After every commit and push, HEAD is compared with the
remote branch before anybody is told.

## A test run that ran nothing is not a passed one

2026-12-29: the message of 3579bd8b says the tests of the texts passed. Gradle had reported them as up to date and run none, because
the texts were no declared input of the throwaway project. Run with `cleanTest` afterwards, they passed. A check outside `scripts/check.sh`
is run so that it cannot be skipped, and the number of tests it ran is read before "passed" is written down.

## Translate a text once it is settled

2026-12-28 and 2026-12-29: the news of release 10 went into nine languages, and then again (4091249d, 3a9a253c), and its texts in three
more rounds (cf084d87, 3579bd8b, 9d04b035), because the release under this branch was still changing its words. Every text exists eleven
times now: a catcher and the points of the news are settled in English and German first, and translated then.

## A figure of a quantised model belongs to the CPU it was measured on

2026-12-29: 15 of 132 wrong texts passed on one computer and 6 on another, with the same model and songs. The first has no VNNI, where
ONNX Runtime saturates 8-bit products; the phone is a third case. An accuracy run names the CPU and whether it has VNNI, and is compared
with the old way run on the same computer. A spike's program is built at the commit it was written for: the core it measures moves on.

## A rule that reacts to "the file changed" must know the app's own changes

- **Seen:** 2026-12-02, 86efa49, 6f416e6, a8f4032; and again 2026-12-03, 50a530e; and a third
  time 2026-12-03, a3660b9 (the copy written back after a failed write changed the stamp, and
  the song read as new in every run; found by a reviewer, the test doubles' stamps did not move);
  and a fourth time 2026-12-08, b6b765f (the run that waits for the charger planned its own
  successor with the same condition, already met: 225 starts in 20 seconds on the emulator)
- **What happened:** the fix for the lost tags (86efa49) left index rows that the old reader had
  written, which needed a read version (6f416e6). Songs replaced by retagged files stayed "done",
  which needed "a changed song is looked at again" (a8f4032). That rule then also fired on the
  app's own write: one extra pass per song, and without power the song read "queued" although it
  was finished; the spec had accepted the extra pass without seeing the second effect (50a530e).
  Four commits, each found on the phone, none by a test.
- **Next time:** when a rule is triggered by a change of state (a file's stamp, a row, a
  setting), write down in the spec who can cause that change, the app itself included, and add
  the test "the app's own action does not trigger it" with the rule.
- **Became a rule:** 2026-12-03, `CLAUDE.md` ("Triggers").

## A force push leaves the push run of CI without a base

- **Seen:** 2026-12-28, a2c3509 (the branch of a merged pull request was started again from `main` under its old name)
- **What happened:** `check.yml` gives the floor guard `github.event.before`, the state before the push. After a
  force push that commit is on no branch any more, so the runner's checkout does not have it and the guard ends
  with "no merge base" (exit 2) after every other check has passed. A re-run gets the same base and fails again.
- **Next time:** work after a merge gets a new branch name instead of a force push over the old one.
- **Became a rule:** not yet.

## A new module is tried on a phone that comes from the release before

- **Seen:** 2026-12-07, d3813c4 (pipeline-19)
- **What happened:** `identify` and `cover` passed their tests and the emulator, both with songs new
  to the app. On the owner's phone, updated from release 2, 30 of 35 songs were already "done"
  with their lyrics and were never handed to the new modules: the release would have done next to
  nothing for the one person who uses it.
- **Next time:** a module that gives existing songs something new has a test that starts from the
  state the last release leaves behind (songs done, no row in the new tables), and its spec says
  how those songs come to it.
- **Became a rule:** not yet.

## A state that goes along with a file goes along in every write path

- **Seen:** 2026-12-06, 18c1be7 (the lyrics memory was left behind by the write of the tags), and
  again 2026-12-07, 2d42305 (pipeline-20: `identify`'s and `cover`'s were left behind by the undo
  and by the alignment service)
- **What happened:** every memory is kept per file stamp, and the app's own write changes the stamp.
  Each new memory was moved in the write path it was built with; the other paths (the service, the
  owner's change, the undo) were forgotten. This is the rule "Triggers" from a third side.
- **Next time:** a new memory is added to the one list of things that move with a file, and its test
  runs over every path that writes: job, service, owner's change, undo.
- **Seen again:** 2026-12-15, e3e9c4e (pipeline-28 moved the suggestions and noes along every path that moves or
  ends a stamp) and then the review of phase 2 found more: bb2807d (the undo moves rows), 813ffa4 (a cover's
  bookkeeping was not kept with its suggestion), 5964a71 (the owner's change ends a waiting suggestion for that
  item); 2026-12-16, 9f39efa (rows followed only after the write returned, so a second holder told CHANGED could
  drop rows about to move, and a death in between left them behind); 2026-12-18, 6c73a41 (second review of
  identify-17: rows deleted in the window between the move of the rows and the follow of the identity).
  The rule "Memories" was followed in the design this time; the gaps the reviews found were mostly in the
  windows between two steps and in what the rows carry, not in a path nobody had listed.
- **Next time (2):** the table of paths gets the order of two holders as well (the index before the follow and
  the follow before the index, as TagDiffersAlongTheStampTest runs them), and a row moves inside the song's claim.
- **Seen again:** 2026-12-28, by the review of release 10: "Look for suggestions" writes with a chain that has no measuring steps, so
  the memories of the tempo (before release 10, too) and of the loudness stayed behind. `FollowingExtras` moves them.
- **Became a rule:** 2026-12-08, `CLAUDE.md` ("Memories"); release 4's plan has "One place that moves
  the memories to the new stamp".

## A choice from a service's answers is measured over many real answers with a known truth

- **Seen:** 2026-12-08, c1d5317 (identify-11)
- **What happened:** the choice from AcoustID's answers was tested over five saved answers, fetched by
  track id, and each was clean. Real answers also hold what single files were wrongly reported as.
  On the phone one of nine songs got another song's title and cover; over 200 songs with known
  recordings it was 7 of 193. The measurement took ten minutes and would have shown it on the day
  the rule was written.
- **Next time:** a rule that picks from an outside service's answers is run over some 200 real ones
  whose right answer is known (the owner's tagged music) before it counts as done, as
  "Files from elsewhere" asks for writes.
- **Became a rule:** not yet.

## A new part of a screen is looked at on the phone before the owner is told

- **Seen:** 2026-12-02, 13d8323 and f689b42 (the back gesture jerked), 2b07404 and 44c5d64 (the
  hue picker's track had no height, only the thumb showed); and again 2026-12-02, 1407d43 (the
  setup's last step said "waiting for Wi-Fi" through a finished download) and aa8858b (every
  text carried Material's letter spacing, which the drawings do not have)
- **What happened:** all four passed their Compose tests under Robolectric, which measures no
  real text and draws nothing a person sees. Three were found by the owner on the phone, one in
  the phone check; each cost a second commit and the owner's time.
- **Next time:** after `scripts/run.sh`, open the changed screen on the phone, take a screenshot
  and read it, in light or dark as the phone is, before reporting. A layout that depends on real
  text widths gets a test in native graphics mode, as the cover buttons did (e1b6ef7).
- **Seen again:** 2026-12-11, 6a97f1c and 34b5d88: the launcher icon was drawn with two windings in one
  path, and under VectorDrawable's nonZero rule the crossings were holes. The emulator's screenshot
  looked right; the owner's phone showed the holes. The rule stands: a drawing is read on the phone.
- **Became a rule:** 2026-12-03, `CLAUDE.md` ("Run the real program").

## A packaged library can bring behaviour of its own

- **Seen:** 2026-12-02, 7736f50
- **What happened:** `onnxruntime-android` merges a content provider into the app that starts a
  telemetry client at every start. The ADR, the spike and the model module had only looked at the
  native library. It was found by chance, in a log line of the fresh install.
- **Next time:** when a packaged library (an AAR) is added or updated, read its manifest and the
  merged manifest for components and permissions it brings, and write the result into the ADR.
- **Became a rule:** not yet.

## A subagent's tests are seen red, or the report says which were not

- **Seen:** 2026-12-02, most tasks of app-shell (recorded per task in `tasks/todo.md`); and again
  2026-12-03, app-shell-15 to -19 and library-12
- **What happened:** subagents wrote tests first but often ran them only green, or saw them fail
  only at compile time. In app-shell-1 one such test passed without the wiring it was meant to
  hold; a mutation found it. Since the briefs ask for it, the reports list the tests not seen
  red, and those are few and named.
- **Next time:** every brief asks for each test to be run red for the right reason and for a list
  of those that were not; a test that cannot fail without the feature is said to be one.
- **Seen again:** 2026-12-18, review of the work on the write grants: 202297b (a mutation that wrote the year
  without its padding went unseen by the five new ID3v1 tests), e818eaa (three conditions of pipeline-32 passed
  every test under the mutation that removes them), 16c8c1c (the two tests the author wrote simulated the accept's
  answer by hand and were never red) and 1d6849e (a guard had no test; red with the guard removed); also
  2026-12-15, 6e78692 (one test had its expected list corrected after the fix and was not run red in that form).
  Each finding came from a second look (a review or a check asked for), not from the first run.
- **Became a rule:** 2026-12-03, `CLAUDE.md` ("Subagents").

## A statement about earlier work is checked before it is made

- **Seen:** 2026-12-02 (the owner was told the spike had looked into re-timing LRCLIB's lyrics;
  `retime.py` only measures run times; corrected in `tasks/todo.md`); and again 2026-12-03 (the
  signing key was listed as missing, it exists since 2026-11-28; Opus was listed as a step
  before the release, the owner had put it after V1 on 2026-11-29)
- **What happened:** three statements made from memory of the project, each wrong, each
  corrected a message later.
- **Next time:** before telling the owner what exists, what was decided or what a spike found,
  open the file that says so.
- **Seen again:** 2026-12-18, b8993e2 (the Pixel 9's block of background writes was written down as "stock Android
  17" and ADR 0007 opened again on it) corrected the same day by c2372b2 (the fingerprint is the stock one, the
  system is GrapheneOS build 2026121001; whether stock Android behaves the same is not measured); ca54e50 and
  06bcf34 then had to straighten out two builds of the same phone (2026121001 and 2026121601) across the plan,
  the ADR, SPEC-library and the spike's RESULTS.md. This time the statement was about a device, not about the
  project's files.
- **Became a rule:** 2026-12-03, `CLAUDE.md` ("Facts about this project").

## A rule that undoes something reads the state it finds first

- **Seen:** 2026-12-03, 862ebdf and 9f7e8cb
- **What happened:** the copy before every write came with the rule "a row found at the start
  means the write did not end: write the copy back". The row is also there when the write went
  through and the process died before the row was deleted, and when another app changed the
  file afterwards; in both cases the first build would have put older content over a healthy
  file. The spec had named one cause of the state, not all of them. Found by reading on the
  same day, before it reached a release.
- **Next time:** a rule that restores, deletes or overwrites lists in its spec every way the
  state it reacts to can come about, and acts only after it has read what is there now. This is
  the "Triggers" rule seen from the other side.
- **Seen again:** 2026-12-18, 6cfe63d (found by running the old behaviour: a write with a grant over a damaged
  file ended WRITTEN with the damaged file as its safety copy, and the next settling deleted the original copy
  of the file before; the repair now runs first, under the song's claim) and 2011be6 (the pass asked for its
  charging run before the repair of a half-written file, so a run could read or write a file whose copy was still
  waiting to go back); 2026-12-19, d1c2dfa (the repair deleted row and copy of a song in the trash, because the
  stamp's default query leaves trashed rows out), 15dc7ec (the undo sweep forgot every step of a song on a
  missing stamp) and 76a4186 (a media store that was only partly filled made the repair delete row and copy of
  a damaged file that exists). See also "Next time (2)" of the entry on a question the spec marks "not measured".
- **Became a rule:** 2026-12-21, `CLAUDE.md` ("Reads that decide"; owner: "Ja, regeln aufnehmen").

## A draft that waits for the owner is a file

- **Seen:** 2026-12-03 (the README for release 1)
- **What happened:** the README draft in Stickler's shape was written in a session and handed
  to the owner in the conversation. The next session found it nowhere and wrote it again.
- **Next time:** a text that waits for the owner's reading is committed, or kept as a file that
  the task list names, before the session ends.
- **Became a rule:** not yet.

## A write is tried on files from elsewhere before the release, not only on built ones

- **Seen:** 2026-12-03 (tags-11 from the review, tags-12 from the phone)
- **What happened:** every test file of the tag writer was built by the tests themselves, so it
  held only what the builders knew of. Twice in one day a real property of files from other
  programs broke the write: v2.4-only frames in a v2.3 tag (found by reading), and a `COMM`
  frame with zero bytes as its language (found when the sixth song from the web was aligned
  for five minutes and then not written). The second was found only because the screenshots
  needed free-licensed songs.
- **Next time:** a module that writes into files others made keeps a small set of real files
  from several sources (free-licensed, or the owner's own outside the repository) and runs its
  write over each before a release; what breaks becomes a built fixture.
- **Seen again, the rule held:** 2026-12-18, 4215eb3 (a run over copies of real files found that a file with an
  ID3v1 tag next to the ID3v2 one still read the old year, so the write's check refused it) and 2b49b33 (copies of
  real FLACs with YEAR=0: the fill added a DATE and kept the 0). Both were found before a release, not by the
  owner. 6829730 says the real-file check over copies was not re-run after its change.
- **Became a rule:** 2026-12-03, in `CLAUDE.md` ("Files from elsewhere") and as a line of the
  release checklist, because it was seen twice.

## A change to the checks is run the way CI runs them, and made to fail once

- **Seen:** 2026-12-03, e00befe (a failed unit test was to be named in the log; it was not,
  because `check.sh` runs Gradle with `--quiet` and the change had set the default level); and
  again 2026-12-04, 32f620c (the new check of the release APK ended in a traceback in CI, run
  47352698364: without the owner's key the APK has another file name). Both fixed in 7b89079.
- **What happened:** each change was tried where it was written, with the owner's key at hand
  and without making a test fail, and only CI showed that it did not work there. Two red runs
  on `main`, and the first fault was seen only when a test failed in CI by chance.
- **Next time:** a change to `scripts/check.sh`, the hooks or the CI workflow is run once in the
  shape CI runs it (the `full` tier, `--quiet`, no signing key), and a check that reports a
  failure is made to fail once, so its message is read before it is pushed.
- **Became a rule:** 2026-12-05, `CLAUDE.md` ("Checks"), because it was seen twice.

## Motion is read frame by frame on the phone

- **Seen:** 2026-12-04, 038b375 (on the way back the cover flew a fifth of the width beside its
  row and jumped at the end) and f33fd39 (in a cover's colours the shell's ground showed behind
  the navigation bar)
- **What happened:** the cover's flight passed thirteen unit tests; under Robolectric a back
  without a gesture starts and commits in one frame, before the list's layer has moved, so the
  row's place read once was right there and wrong on the phone. Both faults were found on the
  phone (a screen recording read frame by frame; the screenshots for the showcase) before the
  owner was told, as the rule "Run the real program" asks; each still cost a second commit.
- **Next time:** an animation whose target moves while it runs is recorded on the phone and the
  recording read frame by frame in the same task, before the commit; a screen painted in new
  colours is looked at to its edges, behind the system bars included.
- **Became a rule:** not yet (the rule "Run the real program" covers the screenshot).

## A test of a binary format is built from the format, not from the code's reading of it

- **Seen:** 2026-12-05, 46a2ef0 (finding F of the second review)
- **What happened:** the guard read a `SYLT`'s description one field too early. Its unit test
  gave the `SYLT` a `USLT`'s body, the same misreading as the code, so the test passed and held
  the fault in place. A test whose bytes followed the frame's definition was red at once.
- **Next time:** a test for a parser of a file format takes its input from the format's
  definition or from a real writer (`lofty`'s own, another program's file), never from the
  shape the code under test expects.
- **Became a rule:** 2026-12-21, `CLAUDE.md` ("Test inputs"; owner: "Ja, regeln aufnehmen").

## A review finding is reproduced before it is listed as a fault

- **Seen:** 2026-12-05, 5587f0e (finding E of the second review)
- **What happened:** a reviewer that only read the code said that a raw AAC whose tag gets
  smaller reads shorter after the write and fails the check. The finding was listed as open for
  two days. A test showed that `lofty` takes the tag's size off before it estimates the
  duration; the fault did not exist.
- **Next time:** a finding about how a library behaves is reproduced with a test before it goes
  on the task list as a fault; one that was only read is listed as "suspected".
- **Became a rule:** not yet.

## A test that starts work in the background waits for that work to end

- **Seen:** 2026-12-04, 7b89079 (one unnamed test of 1274 failed in CI and passed in the next
  run); and again 2026-12-05, CI red at 817ab10 (`CoverFlightTest` with
  `UncaughtExceptionsBeforeTest`, an exception left behind by an earlier test); and again
  2026-12-08, CI red at c7ac7d0 (`ListWiringTest` left the list's first build running, 95b3ea6);
  and again 2026-12-10, after the rule, CI red at 0c33773 (`ModelDownloadWorkerTest` read what
  two WorkManager jobs had been given before the second was built, 5171d45: WorkManager runs a
  worker on its own executor, whatever the test sets; 22 of 100 runs failed)
- **What happened:** the second time the cause was found in a test report kept locally:
  `AlignmentServiceTest` started alignment loops and ended without joining them, so a loop
  threw into whatever test ran next (6552538). The first failure left no report, so its cause
  is not known; since 108d415 CI keeps the reports of a failed run.
- **Next time:** a test that starts a loop, a thread or a service keeps a handle to it and waits
  for it in `@After`. A failure that goes away on the next run is read in its report before the
  run is started again.
- **Seen again:** 2026-12-16, 925364a (tests that start a controller on an io pool or a database now cancel and
  join its scope); 2026-12-18, 476e5ea (CI run 50035800719: `drain()` of the test pool waited only for tasks queued
  before it, and `SettingsController.setWriteMode` hands on from inside a task; the product code was not at
  fault), 2d2c3ab (a test read the owner's changes before the controller judged them; red with a sleep, then 30
  runs green) and a8e161d (UI tests ran the real grant pass on a thread no test owns). The two entries below
  on static state and on a flow's dispatcher are further shapes of the same lesson.
- **Seen again:** 2026-12-28, cf870484: CI hung until its limit, twice. `ListWiringTest` never ended its controllers, and two of
  them blocked each other in a later test class. Found only by thread dumps out of the CI run. `ControllerScopeRule` ends
  them, and `RealControllersEndWithTheirTestTest` is red for a class that builds one without it.
- **Became a rule:** 2026-12-08, `CLAUDE.md` ("Background work in tests").

## Work that arrives by cherry-pick or rebase passes the task tier again

- **Seen:** 2026-12-05, af05fb3 (Kotlin 2.5.0) and the review fixes 2e46f28 to 05b9893
- **What happened:** the review fixes were written by subagents on branches made before the
  Kotlin update. Kotlin 2.5 warns about unused return values and the build treats warnings as
  errors, so after the cherry-picks the build broke three times (21 places, then 2, then 1, the
  last folded into b9ecf67). The pre-commit hook does not run on a cherry-pick or a rebase.
- **Next time:** after a cherry-pick or a rebase, `scripts/check.sh task` runs before anything is
  pushed. A toolchain update lands before subagents branch off, or after their work is in.
- **Became a rule:** not yet.

## A subagent's worktree shares the repository's git settings

- **Seen:** 2026-12-05 (the review fixes)
- **What happened:** a subagent in a worktree set `core.hooksPath` to an absolute path of its
  worktree. The setting is the repository's, so in the main checkout `scripts/check.sh` stopped
  with exit 2 until it was set back to `.githooks`.
- **Next time:** a subagent's brief says that it does not change git settings, and after it
  returns `git config core.hooksPath` still reads `.githooks`.
- **Became a rule:** not yet.

## A merge is checked for its second parent

- **Seen:** 2026-12-08, e48ad3a, mended by a0d8a95
- **What happened:** the commit that took release 3 into `release-4` had the right files but only one
  parent, so git did not know that `main` was in it; the next merge would have met every change
  again. It was found while planning, not by a check.
- **Next time:** after a merge, `git merge-base --is-ancestor <merged branch> HEAD` before the push.
- **Became a rule:** not yet.

## "Every song" is built from the list of ways a song is left out

- **Seen:** 2026-12-08, f75b38d (cover-5) and a5c6ba7 (cover-6)
- **What happened:** the owner wanted a cover for every song. cover-5 mended the way that had been
  seen, songs without a release. A song whose own release has no picture went on without one (6 of
  80 albums asked) until the owner asked whether anything was left.
- **Next time:** when a goal says "every" or "as many as possible", the spec first lists every end of
  the code at which a song is left out, and says for each whether it stays.
- **Became a rule:** not yet.

## A new arrangement is shown to the owner before it is finished

- **Seen:** 2026-12-08, 0d8136a, 3d8669b, 7e206ca, 4812132 (the cover's two buttons, four commits)
- **What happened:** the place of the buttons was the owner's idea; size, shape and corners were
  guessed, built, tested and committed one guess at a time, each with the whole task tier.
- **Next time:** for a question of looks, two or three variants as pictures first, then the one chosen
  is built with its tests. A small change the owner sees at once is committed when they like it.
- **Became a rule:** not yet.

## A setting of the phone is read before a check changes it

- **Seen:** 2026-12-08 (no commit: the dark mode was switched on for a screenshot and then off, and
  whether the owner's schedule had been active was not known any more)
- **Next time:** read the setting, change it, put back what was read. The app has its own way to be
  seen dark in a test in native graphics mode.
- **Became a rule:** not yet.

## A review of the fixes finds as much as the review before it

- **Seen:** 2026-12-08, a4f19f3, dc1b342, cb0d53f (first review of release 4) and b93231c (the second,
  over those fixes)
- **What happened:** the first review found that the memories did not follow a copy that went back. It
  was mended in the paths it named; the index, a run that is stopped and a process that dies were left,
  and the second review found them. The rule "Memories" was there and was read as a list of paths that
  succeed.
- **Next time:** for a state kept per file, list the ways a write can end (written, put back, stopped,
  killed) beside the paths that write, and test the table. Fixes of a review that touch writing are
  reviewed once more before the release.
- **Seen again:** 2026-12-11, 5abebd4, mended by e3b1b3f (the covers kept: a swipe during the restore, a
  stale stamp, an offline search, a change that was not one transaction, a row without its file), and
  2026-12-15, the review of those fixes: the opening still dropped the rows of another stamp, and a pick
  did not wait for the restore (app-shell-68, app-shell-69). The new memory had its test over every path
  that writes; nobody had listed who else holds the stamp at the same time, or how old it may be.
- **Became a rule:** 2026-12-15, `CLAUDE.md` ("Memories", its second half), because it was seen twice.

## A check on the phone reads only the folder it is about

- **Seen:** 2026-12-08 (no commit: checksums to compare the songs were taken over all of `Download/`, so
  the names of the owner's private files were listed in the session)
- **Next time:** name the folder the test wrote to; for "nothing else changed", only the music files.
- **Became a rule:** not yet.

## A decoder's errors are listed from the decoder, not from the files the tests build

- **Seen:** 2026-12-11, e750e28 (found on the phone during release 5's last checkpoint)
- **What happened:** SPEC-audio's "Damage" named the errors the tests' damaged files gave, and the
  decode loop ended at any other error as if the file had ended. A real damaged AAC file from a
  messenger gave `Unsupported("aac: program config")` after 0.07 s, so the song read as too short
  to hear, and tempo and alignment got the same 0.07 s without an error. The release 4 check over
  real files did not see it: it compared tags and the audio's bytes, not what the decoder made of them.
- **Next time:** a loop over a library's results lists every error the library can return (from its
  source or docs) and says for each whether it ends the loop or counts as damage; the check over
  real files also decodes each file once and reports the share that did not decode.
- **Seen again:** 2026-12-11, a21b49e (a WAV, which the core cannot decode, read as unreadable and red;
  found by the check over real files) and db18d91 (a FLAC at 32 kHz read as an MP3's edge; a file of
  unknown length decoded whole; found by the review), and 2026-12-15, quality-7 (the limit of db18d91
  counted seconds, so a file at 192 kHz without a length took 727 MB). The inputs were listed from the
  files the tests built: 44.1 and 48 kHz, a known length, formats the core decodes.
- **Became a rule:** 2026-12-15, `CLAUDE.md` ("Decoders"), because it was seen twice.

## A rewrite of the history rewrites the hashes the files name

- **Seen:** 2026-12-11, 6fc1627 (the address rewrite before the repository went public)
- **What happened:** the rewrite was checked for equal trees on every branch and tag, and for the old
  address gone, but not for what the files say about the history: 99 hashes named in the plans, the
  task list, the lessons, two ADRs and two test comments pointed nowhere afterwards. It was found
  only when the lessons' "read through" commit did not resolve. They were mapped back by tree, dates
  and subject; the commit messages still name the old hashes.
- **Next time:** before a history rewrite, keep the old-to-new map (fast-import's marks), and after
  it replace the hashes the files name in the same session; say to the owner that commit messages
  keep the old ones.
- **Became a rule:** not yet.

## Tests that run side by side write nothing another test reads

- **Seen:** 2026-12-11, CI red on `main` at c5cd379 (`genre_mood_hear`: "No graph was found in the protobuf"),
  the release commit of release 5; the same code was green on its branch before
- **What happened:** the tests of one binary run as threads of one process, and its helper wrote every stand-in
  model under a fixed name into one directory per process. One test truncated `effnet.onnx` while another
  loaded it. 30 runs on the PC did not show it; the CI report did.
- **Next time:** a test's files are its own (named by the test) or written in one step (a staged file renamed
  onto the path). A red run is read in its report before it is run again (CLAUDE.md, "Background work in tests").
- **Became a rule:** not yet.

## A file the checks fetch is cached in CI and fetched with patience

- **Seen:** 2026-12-11, CI red at e3b1b3f (run 48860603969): Maven Central answered 429 four times to
  the download of the ONNX Runtime for the host tests; the next run passed
- **What happened:** `scripts/onnxruntime.sh` keeps the library in `~/.cache` on a PC, but the workflow
  cached only Rust and Gradle, so every CI run fetched 90 MB from Maven Central. `curl --retry 3` gave
  up after 7 seconds. gitleaks was fetched the same way, without a retry.
- **Next time:** a file a check fetches from outside is cached in CI under a key of its version and
  hash, and fetched with a retry that lasts a minute or more. A new download in `scripts/` or the
  workflow gets both when it is added.
- **Became a rule:** not yet.

## A check is looked at for what it leaves behind: files and processes

- **Seen:** 2026-12-11, 27fe947 (3,241 files, 1.8 GB, left in the shared `/tmp` by the core's tests,
  found when it was full) and bc10694 (the temp directory per run of that fix made Gradle start a new
  daemon for every run, 13 of them; found by the release review)
- **What happened:** the tests had left their files for five releases, and the fix changed a property
  of the JVM that a daemon is known by. Both ran green: no tier looks at the temp folder or at the
  processes.
- **Next time:** a change to `check.sh` or to where tests write is run twice in a row, and after it
  the temp folder and the list of Gradle daemons are read: neither has grown. Tests remove what they
  write.
- **Became a rule:** not yet.

## A step that waits for the charger is counted as work left

- **Seen:** 2026-12-11, f200f61 (the heard genre of a song `identify` did not recognise queued no run)
- **What happened:** the job's "work left" did not know the step, so a song that arrived unplugged had
  no run waiting for the charger. Found by release 5's review and reproduced by a test; pipeline-25
  counted the songs to check from its first test.
- **Next time:** a step that runs only at the charger adds its due songs to `workLeft` in the same
  task, with a test that a song arriving unplugged queues a run.
- **Seen again:** 2026-12-16, 2af96ee (a song whose LRCLIB request failed ended skipped with nothing remembered,
  so no follow-up run for the charger was asked for; LyricsLater now counts it in `workLeft`); and 2026-12-19,
  R1 and R2 of the review of phase 7 (built as library-41 in 0981856 and app-shell-95 in c183d23): a song whose
  grant was taken but whose pass ended early stayed WAITING_FOR_GRANT, and a song set aside while the app was open
  had no pass and no run waiting for it. Each new state that sets a song aside was found without a way back to
  work only by a review.
- **Seen again:** 2026-12-28, by the review of release 10: a loudness that was measured and could not be written was no work any more.
  The test of that case called the step itself and never asked what is due; it asks now.
- **Became a rule:** 2026-12-21, `CLAUDE.md` ("Work left"; owner: "Ja, regeln aufnehmen").

## A test writes only below the repository's build folder

- **Seen:** 2026-12-17, the run 50023176308 on bea4969: 18 of 3135 tests red in CI, all of one class
  (`ModePictures`, since bdd7849)
- **What happened:** the brief named a folder outside the repository for the pictures to be looked at, and
  the test class wrote there by its absolute path. It exists only on the owner's computer, so every tier ran
  green there, the commit hook too, and the review did not look at the path.
- **Next time:** a test that draws writes to `app/build/pictures/`; whoever wants the pictures elsewhere copies
  them. Briefs say so, and a review searches the diff for absolute paths.
- **Became a rule:** not yet.

## Static state is shared by the test classes of one JVM, and their order is not fixed

- **Seen:** 2026-12-18, c433bc7 (13 UI tests failed together after a recompile changed the order of the
  classes); the fourth shape of "Background work in tests" (before: threads, files, the CI report)
- **What happened:** the lifecycle library's `AndroidViewModelFactory` keeps the first application it is
  given in a static for the life of the JVM, and Robolectric gives every test its own. Every later
  `MainActivity` test read the first test's stores, so the class that ran first decided what the others
  saw. A second leak sat beside it: a test started its activity twice and stopped it once, and `AppOpen`
  (a process count) stayed open for the next class. Neither showed in any single class.
- **Next time:** a test rule resets every static of the process that a UI test reaches (by name, failing
  loudly when the library renames it), and asserts after the test that it left none behind, so that the
  leaker is blamed. A change that touches such a rule is run with the two classes in both orders in one
  JVM.
- **Became a rule:** not yet (the rule "Background work in tests" is the nearest; a sentence is proposed to
  the owner).
- **A third leak of the same shape (2026-12-18):** `GenreServiceWiringTest` failed once in a full run: classes
  that write rows through `QueueDatabase.shared` (a static that keeps the first application) left their song
  rows (`SongWiringTest`, `AcceptAllNoticeTest`, `AppOpenTest`, `SuggestionTapTest`, `ListWiringTest`), and
  the next class read them. Found by a temporary suite that ran each candidate before it in one JVM (five orders
  failed every time); mended by `SharedDatabaseRule` (empties every table before and after) in every class that
  names the shared database, with `SharedDatabaseUsersUseItsRuleTest` as the wall.

## A question the spec marks "not measured" about the system's behaviour was shipped as a guess

- **Seen:** 2026-12-18, the first run of the grant pass on the Pixel 6 (GrantNoticeWiring, GrantTaker; commits of
  release 7)
- **What happened:** SPEC-write-grants had written, twice (point 10 of the first slice, question F), that "whether the
  system refuses a whole request for one gone URI is not measured". The code was built and reviewed with that
  sentence in it, and a fake media store that grants whatever it is asked. The first phone run measured the worst
  answer: Android 17's media provider checks every URI of a request and refuses the **whole** list with
  `IllegalArgumentException: Invalid Uri`; one gone song among 133 queue rows (97 of them gone, never cleaned out of
  the queue) stopped every grant, twice, silently, for ever, and no notification told the owner.
  A second gap sat beside it: the only call that could post the notice was the end of a run, so an owner who opened
  the app while the pass failed and left again was never told.
- **Next time:** a "not measured" about what the system does with a request the app sends is a phone step before the
  release, or the code is written for the worst answer (here: cut the request in halves, bounded, and look first which
  URIs exist) and the shared fake of the system behaves as the worst answer, so that every test of the path runs
  against it. A rule that waits on the app's own stale data (a queue row of a deleted file) needs the check that
  removes it, not only the code that tolerates it.
- **Review of the same day (the clean-up that was added in answer):** the first version of the check removed every
  queue row the media store did not show, in any state, on the word of one answer. The cases where a store answers
  with less and no error (a permission taken away, a scope, a scan after an update, the bin, a turn of the screen that
  stops the activity before it starts again) were each a way to delete a song's memory on a wrong "gone". Mended:
  the bin counts as there, none of five or more present is "cannot tell", a turn of the screen is no leaving. What
  is deleted, and what stays under its own rule, is a table in SPEC-write-grants rule 3.
- **Next time (2):** a clean-up that deletes on the word of a list lists first the answers the list can give without an
  error, and has a test for each; the shared fake that behaves as the system did on the phone did not by itself turn
  one old test red (run against the old taker, all of them stayed green): a failure the system showed once needs a
  test that sends it.
- **Seen again, the same spot:** 2026-12-18, a37cf36 (the queue clean-up as it was built after the first review);
  2026-12-19, d1c2dfa (the repair deleted on a missing stamp; the fake modelled the provider's documented trash
  rule only), 15dc7ec (the undo sweep, and a row that throws no longer ends the repair; the fake gained pending
  rows and a volume that throws) and 76a4186, the third review of R7 (a store only partly filled showed one other
  song but not yet this one; "gone" is now believed only with at least five other known songs on the volume and a
  sample of up to twenty held). Three reviews in a row found one more answer the media store can give without an
  error.
- **Next time (3):** the fake of the system is first made to give every answer the real one can (empty, partly
  filled, trashed, pending, unmounted, throwing, no cursor) and the clean-up is tested against each, before the
  clean-up is written; what the real system answers beyond that is a phone step.
- **Became a rule:** 2026-12-21, `CLAUDE.md` ("Reads that decide"; owner: "Ja, regeln aufnehmen").

## A flow built in a test kept its default dispatcher, and the test did not wait for it

- **Seen:** 2026-12-18, `SetupRouteTest.theReReadStopsWhenTheModelsAreReady` red in two of three full runs
- **What happened:** the test built its own `SetupFlow` without `io`, so `Dispatchers.IO` stayed. Its fifth
  "Continue" is the mode step, whose `confirmMode` stores the choice with `withContext(io)`: the click returned
  at once, the move to the next step happened later on an IO thread, and the next click met the same step. The
  step the test expected ("Get the lyrics models") was then not there. It showed in about 1 of 100 runs when the
  machine was idle (3 red in 30 runs of the class in one JVM) and every time with 100 ms of delay in the dispatcher.
  Order of test classes had nothing to do with it; the sibling flow in the same class had `io = Unconfined`.
- **Next time:** a flow, service or wiring that a test builds by hand gets every dispatcher it takes from the
  test (`Unconfined`, or a test dispatcher), not just the ones the first assertion needs; a test that is red once
  in a hundred is run 30 times in one JVM (a temporary `Suite` with the class repeated) before anything else is guessed.
- **Became a rule:** not yet.

## A test helper that runs git takes none of the hook's GIT_* variables, and a test reads the real config afterwards

- **Seen:** 2026-12-18, 4f68694 and, the same day, 53ddc90
- **What happened:** during a commit in a linked worktree git gives the pre-commit hook GIT_DIR, GIT_INDEX_FILE and
  GIT_WORK_TREE. The floor guard's test helper ran `git init` and `git config` on temporary repositories with those
  variables set, and wrote core.bare, user.name and user.email into the real repository's shared config. The first
  fix dropped the variables of the helper and of both floor_guard runs; 53ddc90 then also dropped them in the
  guard's own git calls on temporary repositories.
- **Next time:** a test that runs git on a temporary repository starts with every GIT_* variable removed, and a test
  that could touch the real repository checks that its config is unchanged (4f68694 added such a test). A change to
  a hook test is also run from inside a commit in a linked worktree, as the hook runs it. Close to "A subagent's
  worktree shares the repository's git settings".
- **Became a rule:** 2026-12-21, `CLAUDE.md` ("Git in tests"; owner: "Ja, regeln aufnehmen").

## A change to what the reader reads raises the index's read version in the same commit

- **Seen:** 2026-12-02, 6f416e6 (index rows written by the old reader needed a read version); and again 2026-12-18,
  4215eb3 followed by c4030fe (the reader now takes the ID3v2 year before the ID3v1 one, but a file's stamp does not
  change by a change of the reader: the index row, and TagDiffers over it, stayed on the ID3v1 year until
  INDEX_READ_VERSION went from 3 to 4)
- **What happened:** the first commit changed what the reader returns for a file with both tags and left the stored
  rows as they were; the version step came as its own commit. ee741af (a year of 0 is no year) did it in the same
  commit, with read version 5.
- **Next time:** a commit that changes what the reader returns for a file that is already indexed raises the read
  version in the same commit, with a test that a row of the old version is read again.
- **Became a rule:** 2026-12-21, `CLAUDE.md` ("Reader changes"; owner: "Ja, regeln aufnehmen").

## One bad row or one unreadable file does not end the loop that serves the others

- **Seen:** 2026-12-16, ce2475d (AcceptAllStore read its log without catching a failing read, so `unfinished()`,
  `state()` and the resume at the app's start could throw out of Application.onCreate); and again 2026-12-19, 15dc7ec
  (a row on a volume whose query throws blocked the rows after it in the repair of unfinished writes; now each row
  is settled inside its own catch, cancellation never swallowed)
- **What happened:** each loop over stored rows or each read at the start of the app was written for the readable
  case; a failing read was found by the review of the commit. 76a4186 shows the same family: the descriptor of a
  repair stayed open when its stamp read threw.
- **Next time:** a loop over rows, and any read that runs in `Application.onCreate`, says in its spec what one row
  that throws does (here: is logged by class only, and the rest go on) and has a test with a row that throws.
- **Became a rule:** not yet.

## A new way for a song to be handled again reopens the reason it was left alone

- **Seen:** 2026-12-15, 6f262e2 and 9645d65 (quality check)
- **What happened:** songs that failed or were taken back were never due for the damage and fake-quality check
  (6f262e2 made them due, read only, once per stamp). A song that failed may have failed because the process died
  in its step three times; its check can kill the process again and nothing counts an attempt for it, so it would
  die at every run. 9645d65 the same day settles such a song as "cannot be checked" for its stamp before the check
  begins, with a test for a death within the check.
- **Next time:** when a rule brings songs back that were left alone, the spec first lists why each was left alone
  (failed by an error, failed by a death of the process, taken back by the owner) and says how the new path is
  kept from repeating the cause.
- **Became a rule:** not yet.

## One state is said in the same words everywhere, by one definition

- **Seen:** 2026-12-23, three times for one state: 1b3e01d (the quality card said a damaged file twice), 8c763cc (the
  strip said "Klangqualität niedrig" while the card said "beschädigt") and 1fca385 (the card's own headline still said
  "Niedrig" above "Die Datei ist beschädigt"). The same day for an item the app cannot add: 1b3e01d and 78bd194.
- **What happened:** the strip, the row, the summary, the legend, the spoken text and the card each chose their words by
  themselves. Each round on the phone found the next place that told another story, and each fix mended the places
  that round had seen.
- **Next time:** a new or changed state gets one definition (`isDamaged`) and a list of every place that shows it, taken
  from the code before the first fix; one test runs over all of those places in both languages.
- **Became a rule:** not yet.

## A count of work holds only what the run can do now

- **Seen:** 2026-12-23, 9c8037f and, the same day, 2911ffc (after the first fix the run still counted songs it leaves
  alone when their tags or cover were due: "0 of 3 songs done"). Again 2027-01-01 (#60): songs whose lyrics wait for the service, and every song with lyrics off the bar.
- **What happened:** "x of y songs done" counted every queued song. The first fix took out the songs whose day to ask
  again had not come; songs that failed or whose write was undone stayed in as soon as other work was due for them,
  though the pipeline never does that work. Close to "A step that waits for the charger is counted as work left".
- **Next time:** the number shown and the choice of the next song come from one condition, and the test runs over every
  way a song can end without work being done.
- **Became a rule:** 2027-01-02, `CLAUDE.md` ("Counts of work").

## What a new feature takes out of a store is missed by whoever looks it up there

- **Seen:** 2026-12-28, twice in one review (f0c4f98): a song that was left out had lost its row in the queue, and "Undo the
  last run" and the log, which ask the queue for a song by its URI, called it gone from the phone. The spec of leaving
  out promised the undo in its own rule 5; no test ran it over the real queue.
- **What happened:** the rule was written, the refusal of the writes was tested, and the one path that still needs the song
  was tested with a hand-made list of songs instead.
- **Next time:** a change that deletes rows lists everyone who reads that table (one search for its class), says for each what it
  shall answer now, and a rule that begins with "stays possible" has a test over the real store.
- **Became a rule:** not yet.

## A new tap of the owner has to be tried while a run holds the song

- **Seen:** 2026-12-23 (review fix F3: "Start over" and "Suggest it after all" during a turn), and again 2026-12-28, f0c4f98: a
  match chosen while the run had the song was forgotten when the run let go, by the very mending of F3.
- **What happened:** the first fix drops everything remembered when a tap came during a turn. The new tap leaves something
  to remember, and nobody ran it through `RestartDuringATurnTest`.
- **Next time:** every new tap that changes what is remembered for a song gets its case in `RestartDuringATurnTest`: before the
  run takes it, during, and after.
- **Became a rule:** 2026-12-28, `CLAUDE.md` ("Taps during a run").
