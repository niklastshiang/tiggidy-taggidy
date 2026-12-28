# Delta spec: a search in the settings, with the switches in what it finds

Status: chosen by the owner on 2026-12-28 for release 12 ("2 bis 4 vormerken", an idea seen in Mornye); on the same day he saw the drawing one can
try out and said "Sehr gut". Details marked *Claude's choice* are for his eyes on the phone. Changes `app-shell` only (`SPEC-settings-tiles.md`, whose
"Out of scope" named this search). Nothing new is stored, no dependency is added. Drawing: `docs/drawings/release12/settings-search.png`.

## The search

1. **A magnifying glass** beside the title "Settings" opens the field that the songs have, in the title's place, with the keyboard. The tiles stay until a
   word is typed. While it is open the bar at the bottom is away. The cross and "Back" close it and lead to the tiles.
2. **What it finds** stands under the names of the pages, and works there: a switch switches, a choice chooses, the slider slides, by the same code and with
   the same effect as on the page. A choice that does nothing now is off there as here, and says why. "Just do it" asks its question from here, too.
3. **What cannot be undone or needs a page** (deleting, downloading, connecting, the requirements, the folders left out) or leaves the app (the links on "About") is a row that leads to its page. There the
   thing found is scrolled to and has a ring for a moment, on pages that hold more than one; when the system removes animations the ring stands still and then goes.
4. The name of a page above what it holds opens the page. **Back** from a page leads to what was found, with the word still typed.
5. The search outlives a turned screen but not the process; what is typed is written nowhere and goes to nobody.
6. When nothing is found, a sentence says so and where songs are searched.

## What is searched

7. The words of the language the app is shown in: a setting's name, its choices, the name of its page, the text under it, and **words of its own**
   (`find_…` in `strings.xml`): what people call it though the app does not ("Wi-Fi", "storage"). They are never shown. A new language of the app translates them,
   by meaning and not word by word.
8. Every word typed must be found, in any order. Case, accents and signs do not count (`foldForSearch`, the songs' rule), so "loschen" finds "löschen" and the scripts
   of all languages of release 11 work. One or two letters count at the start of a word only, three or more anywhere in it.
9. **Order** (*Claude's choice*): the page with the best find first; the name counts more than a choice, that more than the page's name, then the words of its own, then the text
   under it. A page whose own name was typed comes before the others. On a page the order is the page's.
10. A setting that this app or phone does not have (AcoustID without the app's key) is not found. Names of folders and songs are not searched here.

## One list

11. **Every setting is written down once** (`SettingsList.kt`): its page, its name, its words, how it is drawn and what it does. The pages and the search
    both draw from there. A test goes through all pages and fails when something on one can be tapped that the search does not find there, so
    a new setting cannot be forgotten.

## Who can change what is found (CLAUDE.md, "Triggers")

The word typed and the language only. A setting that is switched stays where it is, also when the text under it changes: every text it can have is searched, not the one shown now.

## Testing Strategy

- `SettingsFindTest`: rules 8 and 9 on plain words; German, Turkish, Polish, Ukrainian.
- `SettingsListTest`: rule 11, in English and German; no setting twice; every setting has a name in both languages.
- `SettingsSearchTest`: rules 1 to 4 and 6 on the screen: a switch, a choice, the question of the mode, a way to a page and back.
- `SettingsSearchLayoutTest`: native graphics, English and German, font scale 1 and 2, nothing cut.

## Open phone steps

- [ ] The keyboard over a long list of finds; the slider and the switches while it is open.
- [ ] TalkBack: the number of finds is read out while typing; the headings lead to the pages.
- [ ] The ring, light and dark, with and without animations.
