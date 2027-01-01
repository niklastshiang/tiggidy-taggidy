# Drawings of the screens (app-shell-7)

The source of the six screens the owner approved on 2026-12-02, copied from the private design
canvas (https://claude.ai/artifact/FSBoy6ZTysr7Xzz5Vgvhww). They are the reference for the Compose
screens (SPEC-app-shell, success criterion 7): layout, sizes in dp (the files use CSS px at
412 × 915), colours, texts.

| File | Screen |
|------|--------|
| `Setup.dc.html` | A setup step; the seven steps' texts are in the script at the end |
| `Scan.dc.html` | The first scan |
| `Main.dc.html` | The list, existing songs folded, with the progress card |
| `ListUnfolded.dc.html` | The list with notices, the filter on, existing songs unfolded |
| `Song.dc.html` | A song; `lyrics` and `quality` in the script switch its states |
| `Settings.dc.html` | The settings |

Each file holds both palettes (`pal(d)` in its script: light and dark). The files only render on
the canvas; here they are read as text. The song titles are sample data, the lyric lines
placeholders, the covers plain tiles. Every text is a first wording.

## The louder look (`expressive/`)

Five screens for `SPEC-expressive-look.md`, copied from the private design canvas
(https://claude.ai/artifact/FvNWhmGhNyxzqez3kDRrXv) on 2026-12-03: `ListQuiet.dc.html` and
`ListLoud.dc.html` (the owner chose the loud top), `Song.dc.html` (colours from the cover),
`SongNoCover.dc.html`, `Settings.dc.html`. The owner approved the first four on 2026-12-03 and the
settings' drawing with the spec on the same day. Motion is not drawn; it is in the spec.

## Release 3: the cover swipe, the song view's new lines, AcoustID (`release3/`)

Copied from the private design canvas (https://claude.ai/artifact/Jf5S5MK3FKnL8u1AzzvxeD) on
2026-12-06 for app-shell-37 (SPEC-cover 12–14, SPEC-identify "app-shell"). The owner approved them
the same day ("2–4 passt") with one change, now in the drawing and in SPEC-expressive-look 15: the
view's colours follow the cover shown while swiping.

| File | Screen |
|------|--------|
| `Song.dc.html` | The song view; `state` switches the page shown: `file` (opened: "In the file", the card how the song was recognised, "Cover replaced"), `archive` (swiped to a cover from the archive, "This cover is used when you leave"), `fileTile` (the file tile, the song not recognised), `cov` (the COV tile, recognised by its sound) |
| `SongArchive.dc.html`, `SongFileTile.dc.html`, `SongCov.dc.html` | The same, one state each (they import `Song`) |
| `Settings.dc.html` | The bar's new sub-lines ("The app fills it when it is empty") and the section "AcoustID", not connected; it sits between "Work" and "Lyrics models" |
| `AcoustId.dc.html` | The section's other states: waiting for the approval, connected, the link expired or declined, the paste dialog with a key AcoustID refuses |

Each takes `dark` for the dark scheme (the canvas shows both rows). The covers are plain tiles,
the song is the earlier drawings' sample, every text a first wording in English.

### Licences (`release3/licences/`)

Copied from the private design canvas (https://claude.ai/artifact/H4yCrQvUCECTVW8TEaNZiK) on
2026-12-07; approved the same day ("Ja, so bauen"). As built, the Android libraries are one row per
group (`androidx.activity`), not one per artifact. `Main.dc.html` is the end of the settings with the new section
"About", `Licences.dc.html` the list (the libraries are a sample of the real ones),
`LicenceText.dc.html` one library with its text, `NoText.dc.html` one that publishes none.

### The cover's two buttons (`release3/cover-buttons/`)

Copied from the private design canvas (https://claude.ai/artifact/GL4M3SdtxGsJvGVxkcNwuR) on
2026-12-07; approved the same day ("Ja, so bauen"). In place of the two tiles at the end of the
swipe, "Picture from file" and "Search on COV" are buttons under the cover, and the swipe has
pictures only. `Main.dc.html` is the song view; its `state` gives the others: `Archive` (swiped to
another cover), `Own` (a picture picked from a file), `Cov` (back from COV, with a line saying how
to go on), `NoCover` (no cover, not recognised). Title, facts and lyrics are as in `Song.dc.html`.

## Release 4: long list, "E", BPM, lyrics clean-up, the models' bar (`release4/`)

Copied from the private design canvas (https://claude.ai/artifact/ELe4JQ8CcBXnjR1DBsvgKD) on
2026-12-07 for app-shell-42. The owner liked them the same day ("Ansonsten gefällt es mir sehr gut")
except for the check mark on finished weeks; it is now a line of text ("12 songs · all meet the bar").

| File | Screen |
|------|--------|
| `Main.dc.html` | The list; `state`: `time` (the switch, a folded and an unfolded finished week), `hits` and `none` (the open search), `az` (letters and their bar, the finger on L). "Only songs that miss something" is shortened to "Only gaps", so that the switch and the filter share a row; a screen reader hears the long text |
| `SearchHits.dc.html`, `SearchNone.dc.html`, `ListAZ.dc.html` | The same, one state each (they import `Main`) |
| `Song.dc.html` | The song view with the "E", the lyrics card's clean-up, the BPM with a deviation and "Explicit"; `state` `sheet` is the clean-up's sheet (`CleanSheet.dc.html`). The cover's line and buttons stay as built and are left out |
| `SongTags.dc.html` | The other states of BPM and "Explicit" |
| `Settings.dc.html` | The BPM's new sub-line, the row "Clean up lyrics", the models with a bar that moves and one that waits |
| `CleanUp.dc.html` | The clean-up of all songs; `state`: `pick`, `run` (`CleanUpRun`), `done` (`CleanUpDone`), `empty` (`CleanUpEmpty`) |
| `Setup.dc.html` | The setup's model step with its bar |

## Release 5: genre, mood, names (`release5/`)

Copied from the private design canvas (https://claude.ai/artifact/1aqQrdgfa7niJuGFwJKweh) on
2026-12-09 for app-shell-56; approved by the owner the same day ("Zeichnungen freigegeben"). Each board
takes `dark` for the dark scheme and `lang` (`en`, `de`); the canvas shows the English boards light and dark
and the German ones beside them. The covers are plain tiles, the songs placeholders.

| File | Screen |
|------|--------|
| `Main.dc.html` | The song view: Genre and Mood with their source line, the names card ("May have a wrong name"); `state`: `found` (from MusicBrainz), `heard` (heard while charging), `none` (why there is none) |
| `SongHeard.dc.html`, `SongNone.dc.html`, `SongDe.dc.html` | The same, one state each, the last in German (they import `Main`) |
| `List.dc.html` | The list; `state`: `notice` (the notice after the update, "Genre and mood"), `filtered` (the songs that may have a wrong name, with how to go on) |
| `ListFiltered.dc.html`, `ListDe.dc.html` | The same, the filter, and the notice in German |
| `Settings.dc.html` | The bar's sub-lines for subgenre, mood and BPM, and the section "Genre and mood models" with its two models and their licence; `state`: `loading` (the bars), `consent` (the dialog with size and licence) |
| `SettingsConsent.dc.html`, `SettingsDe.dc.html` | The dialog, and the settings in German |
| `Setup.dc.html`, `SetupDe.dc.html` | The setup's last step (8 of 8), the genre-mood models |
| `cover-dots.png` | The dots under the cover (SPEC-cover rule 12, variant B, chosen on 2026-12-08) |

`canvas.json`, the canvas's layout, stays out of the repository as in earlier releases.

## Release 7: suggestions, the manual mode, what is new (`release7/`)

Drawn on 2026-12-15 as plain HTML pages that open in any browser; approved by the owner the same day ("prima").
`overview.png` shows all of them. Songs and artists are invented, the covers plain tiles; the window's catcher is a
placeholder until the release.

## Release 8: the strip's mark for "declined" (`release8/`)

Drawn by Claude on 2026-12-22 during the build (app-shell-116, `SPEC-standings.md` rule 3), read as an image before it was built;
the owner sees it in screenshots afterwards and may change it (plan of release 8, accepted deviation 2). `declined-mark.html`
holds the drawing as inline SVG (light and dark: the strip, the legend lines, the dot at 22 dp and enlarged), `declined-mark.png`
its render. The segment is two short filled halves with a gap in the outline colour, the dot a filled circle with a minus, the
icon `ic_declined` that minus (24 grid, `M7 12h10`, stroke 2.4, round cap).

## Release 9: the settings as tiles, a bar at the bottom (`release9/`)

Drawn by Claude on 2026-12-28 as one plain HTML page that opens in any browser; **approved by the owner on
2026-12-28** (`docs/intent/release-9.md`), the log's board drawn after it at his wish. `settings-tiles.html` holds eight boards (settings from the top and scrolled, two opened tiles,
the list, the suggestions and the log with the bar, the settings dark), `settings-tiles.png` is its render. The idea of tiles with a picture
of the present setting and of the floating bar comes from Mornye (https://github.com/mornyeapp/Mornye); the pictures are drawn
anew, nothing of its code or graphics is in the file. Songs and artists are invented, every text is a first wording.

## Release 10: album artist, disc number, loudness (`release10/`)

Drawn by Claude on 2026-12-28 (`SPEC-more-tags.md`), after the owner had chosen the three tags; he sees it with the pull request.
`more-tags.html` holds six boards (the bar's page with the three off and on, the song with gaps and filled, the log, the bar dark),
`more-tags.png` is its render. The "neu" beside the three names marks them in the drawing only, the app does not show it. Songs and
artists are invented.

`new-songs-badge.html` and its render `new-songs-badge.png` (Claude, 2026-12-28, `SPEC-new-songs-badge.md`; the owner sees it with the
pull request) show the bar six times: the number of new songs in the pill, at the corner, "99+", light and dark.

## Release 12: backup (`release12/`)

Drawn by Claude on 2026-12-28 (`SPEC-backup.md`), **approved by the owner the same day** ("So bauen") for pictures 1 to 6. Pictures 7 and
8, the AcoustID key with its password, follow his addition of that day; he sees them with the pull request. `backup.html` holds eight
boards (the tile, its page, the first start, the preview, after the restore, the files that do not fit, the key, the password),
`backup.png` is its render. Folders and numbers are invented.

## Release 13: a look into the studio (`release13/`)

Drawn by Claude on 2026-12-30 (`SPEC-studio-view.md`), **approved by the owner the same day** ("Ja, so bauen"). `studio.html` holds the boards, `studio.png` is its render.
The built view differs in one point: the measurements come before the lookups, because the job works in that order. Songs and artists are invented.

## Release 13: folders (`release13/`)

Drawn by Claude on 2026-12-30 (`SPEC-folders.md`), **approved by the owner the same day** ("Ja, mit beiden Richtungen"). `folders.html`
holds five boards (the two switches, the sheet, the exceptions, one folder taken in while `Music` is off, dark), `folders.png` is its
render. The line "1 Ordner ausgelassen" became "ausgelassen: 1 Ordner" in the app, so that it holds in every language. Folders and
numbers are invented.

## Release 13.0: a song's standing at a glance (`release13/`)

Drawn by Claude on 2026-12-29 (`SPEC-song-status.md`), **approved by the owner the same day** ("Ja, so bauen"). `song-status-list.png` shows the list before and
after, `song-status-quality.png` the marks and the quality card before and after the measurement. Songs and artists are invented.

## Release 15: the record (`release15/record*.dc.html`)

Copied from the private design canvas (https://claude.ai/artifact/WJaMAJf5yb61u7kykn8HzG) on 2026-12-31 for app-shell-290
(`SPEC-record.md`). `record.dc.html` holds the three proposals, of which the owner chose A; `record-places.dc.html` shows them in the app.

## Release 16: the app updates itself (`release16/`)

`auto-update.png` for `SPEC-auto-update.md`: the card above the songs, the page "About" with the section "Updates", and the card of a newer version. Approved by
the owner on 2026-12-31 ("So bauen, für v16"). Every text is a first wording.

## release16/buttons.png

The three weights of a button, today and new, each with a case of the app (`SPEC-buttons.md`). Approved by the owner on 2026-12-31.

## release16/update-sheet.png

The sheet of a new version, all its changes, the download, the end of it, and the news after an update (`SPEC-update-sheet.md`). Approved by the owner on 2027-01-01. Texts of release 15.0.
