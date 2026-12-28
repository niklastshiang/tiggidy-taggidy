# Spec: cover steps — larger minimum sizes for covers

Status: the sizes were chosen by the owner on 2026-12-28 from a card ("500, 800 und 1000 px"); the rest is Claude's working out.
Delta to `SPEC-app-shell.md` (*Settings*, cover quality), `SPEC-tags-bar.md` (the cover item) and `SPEC-cover.md` (rules 3 and 11).
For release 10. Modules: `app-shell`, `cover`, `pipeline`.

## Why

Counted on the owner's Pixel 9 Pro XL on 2026-12-28, 1,522 covers: 239 are under 500 px on the shorter side, 1,025 under 800 px,
1,129 under 1000 px, 43 over 1200 px. The most frequent sizes are 500 (653 covers), 1200 (232), 800 (97) and 1000 (74). The old
steps 500, 600 and 800 told little apart: hardly a cover lies between 500 and 800 px.

## Rules (tested)

1. **The steps** are 500 × 500 ("Schon okay"), 800 × 800 ("Ganz nett", the default) and 1000 × 1000 ("Riesig"); before: 500, 600
   and 800. The names stay. The upper limit stays, too: a cover over 1200 px or 1 MB is made smaller (SPEC-cover 6), whatever the
   step.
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

The step is kept in the column `misses` of the table `cover`, which a done cover does not use: no new database version, which
`SPEC-more-tags.md` raises in the same release.

## Tasks

- [x] **app-shell-159**: the sizes of the steps.
- [x] **cover-7**: the step a cover was done for, and the songs due for a larger one.

## Not seen on a phone yet

- [ ] The three buttons with "1000 × 1000", both languages, font scale 1 and 2.
- [ ] After the update: how many songs become due, how the first run gets through them, and how many covers are really larger.
