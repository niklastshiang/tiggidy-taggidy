# Intent: release 12, songs that are there twice

**Confirmed by the owner on 2026-12-28** ("passt") on the drawing `docs/drawings/release12/duplicates.png` and the text with it. There was no
interview: the owner had asked for the idea for release 12. Spec: `SPEC-duplicates.md`.

- **Outcome:** the app finds songs that are on the phone twice and shows them; the owner decides which file stays.
- **User:** as before; whoever collected music over years and from several sources.
- **First version:** a card above the suggestions, "3 songs are there twice"; a page with the pairs; for each pair the files side by side, with a
  recommendation where one is clearly better; "Keep both", after which the app does not ask again, or the others go to Android's trash. The log
  says so and brings them back while they are in the trash.
- **What counts as twice:** the same sound, the same length and the same version. Live, acoustic, remix, remaster, radio edit, explicit and
  clean are never duplicates of each other. The same song on two albums is shown apart, with no recommendation.
- **New for the app:** until now it never took a music file away. It still does not by itself: a file goes only by the owner's tap and a question.
- **Afterwards:** the sound of Opus files, once the core decodes them.
- **Distribution:** release 12.
- **Success:** on the phone, a song copied as MP3 beside its FLAC is found after a run at the charger, goes to the trash, and comes back from
  the log.
- **Out of scope:** deleting for good, choosing for the owner, merging tags of two files, duplicates that are not on the phone.
- **Open:** nothing; the strictness was measured (`spikes/duplicates/RESULTS.md`).
