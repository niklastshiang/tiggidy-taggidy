# Spec: cover steps — larger minimum sizes for covers, and the upper limit as a setting

Status: the sizes were chosen by the owner on 2026-12-28 from a card ("500, 800 und 1000 px"), and so was
that the upper limit is a setting whose tick is off at first ("Obergrenze soll einstellbar sein, aber Haken ist am Anfang weg"); the
rest is Claude's working out.
Delta to `SPEC-app-shell.md` (*Settings*, cover quality), `SPEC-tags-bar.md` (the cover item) and `SPEC-cover.md` (rules 3, 6 and 11).
For release 10. Modules: `app-shell`, `cover`, `pipeline`.

## Why

Counted on the owner's Pixel 9 Pro XL on 2026-12-28, 734 songs, all with a cover: 80 covers are under 500 px on the shorter side,
359 under 800 px, 408 under 1000 px; 19 are over 1200 px and 6 over 1 MB. The most frequent sizes are 1200 (225 covers), 500 (193),
800 (44) and 1000 (38). (A first count of 1,522 covers held old versions in a hidden folder of Syncthing, which the app does not see.)
The old steps 500, 600 and 800 told little apart. Making large covers smaller concerns few songs and takes something away, so it is
the owner's to ask for.

## Rules (tested)

1. **The steps** are 500 × 500 ("Schon okay"), 800 × 800 ("Ganz nett", the default) and 1000 × 1000 ("Riesig"); before: 500, 600
   and 800. The names stay.
2. **What was chosen before** is stored by the step's name and stays: "Ganz nett" now asks for 800 px, "Riesig" for 1000 px. The
   older names "SHARP" and "EPIC" still read as "Riesig". Nothing is written back. Who never chose has the default and gets 800 px.
3. **A cover done for a smaller step is work again.** `cover` remembers with "done" the step it was done for. A song whose cover is
   done is due again when all of this holds: it has a cover, that cover does not reach today's step (the shorter side, or the 2 % of
   SPEC-tags-bar), and it was done for a smaller step than today's. Without this rule such a song was marked as missing its cover
   and never worked on (the lesson "Work left" of CLAUDE.md). Rows from before release 10 do not know their step and count as done
   for none.
   - It is looked for once per larger step: a better picture is written; with nothing better the song is remembered as "no cover
     found" and asked for again after 30 days as every such song (SPEC-cover 4). A cover the app had put in for a wrong one keeps
     its line in the song view ("It was the one of …") and is not asked for again. Without an answer of the archive the song stays due.
   - "No cover found" is not looked at again for a larger step: nothing better than the cover in the file was there, whatever the
     step.
   - A cover the owner chose, a stand-in and one of another release stay as they are (SPEC-cover 4, 5, 13), and so do covers the
     switch "Improve existing covers" leaves alone.
4. **Who can change the step:** the owner in the settings, and the update to release 10. The app's own write cannot make its song due
   again: it is remembered with the step of that moment, also when the best picture there was is below it. The step moves along with
   the file's stamp in every write, as the rest of the memory does. A change of the step starts no run; the next one finds the songs.
   A smaller step makes no song due.
5. **In "Ask first"** what is found for such a song is a suggestion, as every cover.
6. **Large covers are made smaller only when the owner turns it on.** The page "Cover" has the switch "Make large covers smaller",
   **off at first, also after the update** for everybody, and below it the longer side: 1200 px (chosen at first), 1500 or 2000 px. The
   sizes can be tapped only while the switch is on; the one chosen is kept while it is off.
   - **Off:** no cover is made smaller, whatever its pixels or bytes: not one in a file, not one from the archive (its 1200 px version
     is still asked for first, SPEC-cover 3), not a picture the owner picks. Covers made smaller before stay as they are; "Undo change"
     gives the old one back as before.
   - **On:** a cover whose longer side is over the size is scaled to it, a JPEG at quality 90. For new covers and picked pictures that
     holds always, for covers that are there while "Improve existing covers" is on.
   - **The limit of 1 MB is gone.** It would be a second, hidden limit beside the one the owner chooses; a cover is judged by its pixels
     only and is never encoded again for its bytes. The archive's pictures are still read up to 10 MB (SPEC-cover 3).
   - A picture that is neither JPEG nor PNG is still made a JPEG, since only those two are written; without a limit it is scaled to
     3000 px at most, for it has to be decoded in full.
7. **A cover settled before is made smaller when the limit asks for it.** With "done" and with a stand-in the limit they were settled for
   is remembered beside the step (none: 0). Such a song is due when its cover is over today's limit and was settled for none or a larger
   one; one remembered as "no cover found" is due when its cover is over the limit. Then only the cover in the file is made smaller: the
   archive is not asked, the line about a replaced cover or a stand-in stays. A cover that cannot be made smaller is remembered for the
   limit and not looked at again. The owner's own choice and a cover of another release are left alone (SPEC-cover 5, 13).
8. **Who can change the limit:** only the owner in the settings. The app's own write is remembered with the limit of that moment and is
   not due again. A change of the limit starts no run. A larger limit, or turning it off, makes no song due and brings no large cover back.

The step and the limit are kept in the columns `misses` and `last_day` of the table `cover`, which a done cover and a stand-in do not
use: no new database version, which `SPEC-more-tags.md` raises in the same release.

## Tasks

- [x] **app-shell-160**: the sizes of the steps.
- [x] **cover-7**: the step a cover was done for, and the songs due for a larger one.
- [x] **app-shell-161**: the switch "Make large covers smaller" and its three sizes; the swipe names the size chosen.
- [x] **cover-8**: the limit from the settings, no limit of bytes, and the songs due for a limit.

## Not seen on a phone yet

- [ ] The three buttons with "1000 × 1000", both languages, font scale 1 and 2.
- [ ] The switch "Make large covers smaller" and its sizes; turned on, one of the 19 covers over 1200 px is made smaller, and undone.
- [ ] After the update: how many songs become due, how the first run gets through them, and how many covers are really larger.
