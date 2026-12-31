# Review of the repository with the skills not used before (2026-12-31)

The owner asked for it: run the skills of `.claude/skills/` that had left no trace in the repository over everything on `main`
(23ebbd5). Which ones these are is read from the commits and documents, where no skill is named by itself; a use that left no trace
would not be seen. Left out, because it is being built elsewhere: the Wrap-Up, the turning record, the updater.

## What was looked at

| Skill | Looked at | Outcome |
| --- | --- | --- |
| security-and-hardening | the manifest, intents, SQL, the backup's encryption, the downloads, keys and logs, all answers from outside, dependencies | three faults mended, one proposal |
| accessibility-engineering, frontend-ui-engineering | roles, spoken texts, live regions, touch targets, movement, large text | two faults mended |
| performance-optimization | memory and time of the lyrics alignment, answers read whole | one fault mended, one proposal |
| observability-and-instrumentation | the run's journal, the details page, what a failure says | one proposal |
| deprecation-and-migration, code-simplification | code without a caller, database steps, long functions | two pieces removed, two proposals |
| api-and-interface-design | the core's exports against what the app calls, answers of the services | one proposal |
| documentation-and-adrs, context-engineering | names and paths in specs and `CLAUDE.md` against the code | one line of the owner's file |
| ci-cd-and-automation, git-workflow-and-versioning | the workflows, pinned versions, time limits, the hooks | one fault mended |
| source-driven-development | the behaviour of Android and Compose the mends rely on | nothing of its own |

No use here: browser-testing-with-devtools (there is no web page) and idea-refine (there was no idea to refine).

## Mended, test first

The tests were seen red on ff935dd (ten, each for its own reason) and, for lyrics-29, before the packing. Not tried on a phone: what
TalkBack says, and which keyboard comes up for the key.

- [x] **lyrics-28**, **identify-24**: an answer of LRCLIB, MusicBrainz or AcoustID is read up to 16 MB. Until now a service (or whoever
      stands in for it) could fill the memory and end the app.
- [x] **cover-9**: a redirect of the Cover Art Archive that is no address, or not `https`, is an error of that one picture. Until now the
      first ended the song's turn with an exception, `http` counted against the archive as a network failure.
- [x] **app-shell-300**: "Connect AcoustID" and "Get the new version" no longer end the app on a phone without a browser.
- [x] **app-shell-301**: a screen reader hears how connecting AcoustID ended, and "Connected" once instead of twice; the keyboard does
      not learn a pasted key.
- [x] **app-shell-302**: the line that unfolds the pairs you keep is a button for a screen reader.
- [x] **lyrics-29**: the alignment's back-pointers take two bits instead of a byte. 20,000 frames (about 6.7 minutes) with 10,000 characters:
      105 MB instead of 398 MB at the peak, 1.4 s instead of 1.2 s (measured in the cloud, not on a phone).
- [x] Without a caller and removed: `Suggestions.dropRows`, `JOINED` in `SongGenreMood.kt`. The scan for secrets in CI has a time limit.

## Built after the owner's yes (2026-12-31)

- [x] **lyrics-30**: a text for which the alignment would need more than 256 MB is not timed, known before the models run (SPEC-lyrics, "Boundaries").
      The owner's own text is offered "Save without times", as every text that cannot be timed.
- [x] Every file Gradle downloads has its SHA-256 in `gradle/verification-metadata.xml`; `scripts/gradle_checksums.sh` writes it anew after an
      update. The sums were taken in CI; of the files that are also on Maven Central, 197 of a sample of 200 were downloaded again elsewhere and
      agreed, three were not on the mirror asked.
- [x] `scripts/advisories.py` asks OSV for known vulnerabilities of the libraries in the release build, in CI. On 2026-12-31: none.
      Both new checks were made to fail once in CI: an old log4j is reported, and a changed checksum stops the build.

## Found while at it

- [x] **app-shell-303**: `SongDeclinedYearTest` was red in CI now and then. The fault was the app's: the note after "Suggest it after all"
      depended on whether a build of the view came between the commit and the read (SPEC-standings, "Judged at once for every song").

## Proposed, not built

1. **Share a report of a problem**: the details page and the run's journal as a file the owner sends himself, without titles and keys.
   Recommended once other people use the app.
2. **Code only the tests call**: `NamesKept`, `stillToWrite`, `rewriteFirstByte`, `markDone`, `markSkipped`, `queuedCount`, `keptStamp`,
   `songsOfLastRunList`, `barNumbers`, `readVersionOf`, `dismissModeNote`, `colourChoice`; and the core's exports `parse_listing`, `is_better`
   (cover) and `hear_styles`. Recommended as a small pull request of its own, because tests move with it.
3. **Split the long screens** (`ListScreen` 343 lines, `SongScreen` 236). Not recommended now: no fault comes from it, and the branches in
   work touch the same files.
4. `CONSTRAINTS.md` names Gradle 9.7.1 in a remark, in use is 9.8.2. The owner said yes to the change (2026-12-31), but the floor guard refuses
   every changed number in that file and has no way to approve one. Left as it is: the remark steers nothing, and the guard stays as strict as it was.
