# Lessons

Read through: 8af19de (2026-12-03). The commits up to 2026-12-01 were read by their subjects
only; the entries below come from the two days whose work is on record in `tasks/todo.md`.

<!-- Before every release, read the commits since the one named above and look for work that
was done twice: a fix of a fix, a check that was red for a reason seen before, a correction by
the owner. Write one entry per finding, then move the line above to the newest commit read.
A lesson seen a second time becomes a rule in CLAUDE.md, and its entry says so. A lesson that
names nothing of this project is proposed to the owner for `house-rules`. -->

## A rule that reacts to "the file changed" must know the app's own changes

- **Seen:** 2026-12-02, 4acf9da, eea8f39, f05f345; and again 2026-12-03, d2dee2b; and a third
  time 2026-12-03, 862aa3b (the copy written back after a failed write changed the stamp, and
  the song read as new in every run; found by a reviewer, the test doubles' stamps did not move)
- **What happened:** the fix for the lost tags (4acf9da) left index rows that the old reader had
  written, which needed a read version (eea8f39). Songs replaced by retagged files stayed "done",
  which needed "a changed song is looked at again" (f05f345). That rule then also fired on the
  app's own write: one extra pass per song, and without power the song read "queued" although it
  was finished; the spec had accepted the extra pass without seeing the second effect (d2dee2b).
  Four commits, each found on the phone, none by a test.
- **Next time:** when a rule is triggered by a change of state (a file's stamp, a row, a
  setting), write down in the spec who can cause that change, the app itself included, and add
  the test "the app's own action does not trigger it" with the rule.
- **Became a rule:** 2026-12-03, `CLAUDE.md` ("Triggers").

## A new part of a screen is looked at on the phone before the owner is told

- **Seen:** 2026-12-02, 8acb173 and cb90ead (the back gesture jerked), 6a3b644 and bee1115 (the
  hue picker's track had no height, only the thumb showed); and again 2026-12-02, fc35704 (the
  setup's last step said "waiting for Wi-Fi" through a finished download) and bf8b7fe (every
  text carried Material's letter spacing, which the drawings do not have)
- **What happened:** all four passed their Compose tests under Robolectric, which measures no
  real text and draws nothing a person sees. Three were found by the owner on the phone, one in
  the phone check; each cost a second commit and the owner's time.
- **Next time:** after `scripts/run.sh`, open the changed screen on the phone, take a screenshot
  and read it, in light or dark as the phone is, before reporting. A layout that depends on real
  text widths gets a test in native graphics mode, as the cover buttons did (ed02f56).
- **Became a rule:** 2026-12-03, `CLAUDE.md` ("Run the real program").

## A packaged library can bring behaviour of its own

- **Seen:** 2026-12-02, aa17595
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
- **Became a rule:** 2026-12-03, `CLAUDE.md` ("Facts about this project").

## A rule that undoes something reads the state it finds first

- **Seen:** 2026-12-03, d4885ee and 642d47c
- **What happened:** the copy before every write came with the rule "a row found at the start
  means the write did not end: write the copy back". The row is also there when the write went
  through and the process died before the row was deleted, and when another app changed the
  file afterwards; in both cases the first build would have put older content over a healthy
  file. The spec had named one cause of the state, not all of them. Found by reading on the
  same day, before it reached a release.
- **Next time:** a rule that restores, deletes or overwrites lists in its spec every way the
  state it reacts to can come about, and acts only after it has read what is there now. This is
  the "Triggers" rule seen from the other side.
- **Became a rule:** not yet.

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
- **Became a rule:** 2026-12-03, in `CLAUDE.md` ("Files from elsewhere") and as a line of the
  release checklist, because it was seen twice.
