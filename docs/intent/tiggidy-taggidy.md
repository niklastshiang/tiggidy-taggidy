# Intent: Tiggidy-Taggidy

Confirmed by the owner on 2026-11-28 (interview). There is no spec yet; the evaluation in
`docs/evaluation.md` comes first.

The interview corrected two guesses. The app is about music files, not tagging in general. And
the songs arrive on the phone itself, not on a computer first, so the models have to run on
the phone.

- **Outcome:** An Android app that notices freshly downloaded songs which do not meet the
  owner's bar yet, and fixes them without being asked. The core is synchronised lyrics. When
  no synchronised lyrics exist, the app fetches the plain text and aligns it with the audio
  using a model, so that every line gets its timestamp. It also adds moods, a precise
  subgenre ("Hardstyle", not just "Electronic"), the basic tags and a good cover.
- **User:** The owner, whose songs land directly on the phone. Other users come through
  F-Droid, but the owner's case sets the bar.
- **Why now:** Missing synchronised lyrics bother the owner most, and no existing tool creates
  them when none can be found.
- **A song is done when:**
  - synchronised lyrics are embedded or sit next to it as an `.lrc` file (an instrumental is
    marked as one),
  - at least one mood tag is set,
  - the genre is a subgenre, not only the top category,
  - title, artist, album, year and track number are filled,
  - a square cover of roughly 1000 × 1000 pixels or more is embedded,
  - the file itself passes the quality check: not an upscaled transcode, bitrate not too low,
    not damaged.
- **First version:** Open; the evaluation decides what is feasible first.
- **Afterwards:** Possibly more systems than Android. If the phone turns out to be too weak for
  the models, the project becomes a PC app instead.
- **Distribution:** F-Droid or another free channel. No money for app stores at this point.
- **Interface:** Appealing, in Material 3 Expressive.
- **Stack wish:** As much Rust as possible beneath the interface, the way Mornye does it
  (Flutter in front, a Rust backend behind it), wherever that works. Added by the owner on
  2026-11-28, after the interview.
- **Interface and PC app:** Kotlin, no Flutter. The PC app is left out as long as the phone
  carries the models. Decided by the owner on 2026-11-28, after reading the evaluation.
- **Idea, not a requirement: progress as running lyrics.** While a song is being aligned, the
  app could show the lyrics falling into place line by line instead of only a progress bar
  (owner, 2026-11-28: "only an idea"). If it is taken up, the Rust core has to report
  intermediate results piece by piece, with separation and alignment interleaved, and early
  lines are provisional until the final pass. The spec decides.
- **Model licences:** Weights that allow only non-commercial use (Meta's MMS aligner,
  CC BY-NC 4.0) are acceptable if the model suits the task. The same holds for Demucs, whose
  weights have no clear licence according to its own repository, and for the Essentia models
  for genre and mood (CC BY-NC-SA 4.0). The owner does not mind the
  consequence: F-Droid would mark the app with an anti-feature, or the app would go out
  through another free channel. Decided by the owner on 2026-11-28, after the interview.
- **Constraint:** Everything runs locally on the device. Only free services that cost nothing
  are queried over the network. No server of the owner's, no paid APIs.
- **Success (of the evaluation):** A reasoned recommendation per topic: lyrics sources and
  alignment model, mood and genre detection, quality checks, detecting new songs, a framework
  for Material 3 Expressive, formats and tag standards, what F-Droid accepts, and open-source
  parts to build on. And a clear answer to the main question: do the models run acceptably on
  a phone, or does it become a PC app?
- **Out of scope:** No player and no downloader. No lyrics from Genius for now (owner,
  2026-11-28): its API has no lyrics, so it would mean reading its web pages. The app never replaces or repairs an audio
  file; when the quality is poor it only warns. The cover is the one thing it may replace.
  iOS and desktop are not targets for now. No product code during the evaluation.
- **Open:** Formats and tag standards, the framework, and whether anything can be shared with
  Stickler, which also analyses songs. All three are part of the evaluation.
