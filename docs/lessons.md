# Lessons

Read through: acf7693 (2026-12-03). The commits up to 2026-12-01 were read by their subjects
only; the entries below come from the two days whose work is on record in `tasks/todo.md`.

<!-- Before every release, read the commits since the one named above and look for work that
was done twice: a fix of a fix, a check that was red for a reason seen before, a correction by
the owner. Write one entry per finding, then move the line above to the newest commit read.
A lesson seen a second time becomes a rule in CLAUDE.md, and its entry says so. A lesson that
names nothing of this project is proposed to the owner for `house-rules`. -->

## A rule that reacts to "the file changed" must know the app's own changes

- **Seen:** 2026-12-02, 4acf9da, eea8f39, f05f345; and again 2026-12-03, d2dee2b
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
