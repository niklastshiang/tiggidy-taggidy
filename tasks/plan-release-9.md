# Implementation Plan: release 9, settings you can see

Begun on 2026-12-28, stacked on release 8 (`claude/project-thread-8444ve`), which is still being tried on the phone. Intent:
`docs/intent/release-9.md`; spec: `SPEC-settings-tiles.md`. The release number is raised with the release, not here.

- [ ] **app-shell-151**: the settings' content split into pages (`SettingsPlace`, `PlaceContent`), each a destination.
- [ ] **app-shell-152**: the page of tiles, their lines and pictures.
- [ ] **app-shell-153**: the bar at the bottom, the button beside it, the places in the navigator.
- [ ] **app-shell-154**: Suggestions as a place; the chip goes.
- [ ] **app-shell-155**: the log.

Built in a cloud container without the Android SDK: `scripts/check.sh` could not run there, CI is the check. Nothing of it has
been on a phone.

## Added by the owner on 2026-12-28 ("ja, das nehmen wir beides auf")

Each gets its drawing and delta spec, approved by the owner, before it is built.

- [ ] **D3, idea 3** of `docs/user-view-release-8.md`: assigning a song that was not recognised oneself, by picking another match or
      entering the name.
- [ ] **C4**: excluding folders and songs; it gets a place in the settings' tiles.

Offered the same day and not chosen, so kept for later: sorting the list by where the songs stand, and working only with
the screen off (the owner's idea of 2026-12-18).

## For release 10 (owner, 2026-12-28)

"v10 für Geschwindigkeit und weitere Tags und bessere Texte": speed, more tags, and the wording in the app (he added
"Formulierungen in der App": not the songs' lyrics).

## Open phone and eyes steps

- [ ] The tiles, their pictures and the opened pages, light and dark, with the owner's own colour.
- [ ] The bar over a long list, over A–Z and with the keyboard; the pill's movement; gesture back from each place.
- [ ] The log over the owner's real undo data: speed of the first read, the words, a song that is gone.
- [ ] Font scale 2 on the four places.
