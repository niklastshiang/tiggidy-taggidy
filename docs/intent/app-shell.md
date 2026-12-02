# Intent: app-shell

Confirmed by the owner on 2026-12-02 (interview). The spec is `SPEC-app-shell.md` (approved
2026-12-02), with `SPEC-quality.md`, `SPEC-tags-bar.md` and `SPEC-library-existing-songs.md`.

The interview corrected two guesses. The app is not only a setup screen and a "did my new songs
get their lyrics?" list: it is a check against the owner's whole bar, for every song, with a look
inside each one. And the bar is not fixed: the user picks in the settings what matters to them,
and what they drop is neither counted nor filled in.

- **Outcome:** An app where the owner sees at a glance whether their songs meet their bar, and can
  open any song to see what is in it and in what quality.
- **User:** The owner, after the first setup; they open the app to check, not to work. Other users
  through F-Droid later, with their own bar.
- **First version:**
  - **The list.** New songs on top, grouped by calendar week by default (day or month in the
    settings). Below them the songs found at the first setup (every song in `Music/` and
    `Download/`), a part the user can fold into one line, e.g. "724 songs · 310 meet the bar ·
    most common gap: mood"; a tap unfolds it. Each song shows which items of the bar it meets.
  - **The bar.** By default: title, artist, album, year, track number, cover (square, about
    1000 px or more), subgenre, mood, BPM (added by the owner in the interview) and synchronised
    lyrics. The user picks in the settings what matters to them (owner: "Generell soll man in den
    Einstellungen wählen können, was einem wichtig ist"). An item they drop no longer counts for
    "meets the bar", and the app does not fill it in either (no mood model, no alignment when
    lyrics are dropped). An item the app cannot fill yet shows as missing, greyed.
  - **A song.** The cover on top, the tags below it, the song's quality below them: one traffic
    light from thresholds on the file's facts (format, bitrate, sample rate, …) that says whether
    the song is all right, with the details in a part that unfolds. The real check (upscaled
    transcode, damage) is later and shows as "not checked yet" until then.
  - **Actions.** Only "Retry" for a song with "nothing found" or "failed", instead of waiting 7 or
    30 days.
  - **First start.** A guided setup, one step per screen: the four permissions, each with one
    sentence on what it is for and the GrapheneOS hints; the battery setting "Unrestricted"; the
    consent to the model download (441 MB, Wi-Fi). Then the app reads every song once, with
    visible progress, and lands in the list. A skipped step shows later as a notice in the list,
    not as a block.
  - **The look.** Material 3 Expressive; the screens are drawn first and approved by the owner
    before they are built (as agreed for the setup screen on 2026-11-29).
- **Afterwards:** Editing tags, lyrics and the cover by hand, and rejecting a wrong LRCLIB match
  (owner: "Später soll man das ändern und anpassen können"). Choosing the folders that are scanned,
  and excluding folders inside them (owner, 2026-12-02). The real quality check with `quality`.
- **Distribution:** As the app: GitHub Releases with Obtainium, F-Droid later (ADR 0002).
- **Success:** On the Pixel 6, a fresh setup runs through every step and ends in the list with the
  owner's 724 songs and their bar; a new download appears in the current week and gets its lyrics
  without a tap; "Retry" takes effect at once; dropping an item in the settings changes which songs
  meet the bar.
- **Out of scope:** Editing anything by hand in V1. No player, no downloader. No check for upscaled
  transcodes or damage in V1. Choosing or excluding folders in V1.
- **Open:**
  - ~~BPM: no module detects it.~~ Decided 2026-12-02 (owner): a module of its own, `tempo`,
    after V1, after `genre-mood` (`CAPABILITY-MAP.md`). Until then V1 shows BPM as missing.
  - ~~The traffic light pulls part of `quality` into V1.~~ Decided 2026-12-02 (owner): `quality`
    is split; the file's facts against thresholds in Rust in V1, damage and transcode later
    (`CAPABILITY-MAP.md`).
  - Which thresholds, and whether the user can change them in the settings.
  - Where the progress of a running alignment shows in the app (the notification exists).
  - ~~The songs found at the first setup: worked on, or only shown?~~ Decided 2026-12-02 (owner):
    worked on too, always after the new songs: LRCLIB lookups in the normal job, alignment only
    while charging and when no new song waits; a setting "Also work on existing songs", on by
    default. Correction found while writing the spec (2026-12-02): `library` already queues the
    existing songs once as the backlog, new songs first (SPEC-library, scope rules); only the
    setting is new, a delta spec for `library`.
  - Reading every song's tags at the first setup: how long it takes for 724 songs, and where the
    list's facts are kept between starts.
