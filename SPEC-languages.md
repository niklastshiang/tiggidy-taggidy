# Spec: languages — the app in eleven languages

Status: the languages chosen by the owner on 2026-12-28 from a card ("Neun Sprachen"); the rest are Claude's choices, marked as
such. His wish of the same day: "Bitte für v11 die üblichsten Sprachen aufnehmen aus Europa und was sonst noch relevant ist".
Release 11, built on release 10. Delta to `SPEC-app-shell.md` (decision 7) and `SPEC-long-list.md` (rule 11). Where another spec
says "in English and German", it now means every language below.

It is about the words of the app. The lyrics, the tags and the genres are written as before.

## Rules

1. **The languages:** English (the default), German, French, Italian, Spanish, Polish, Romanian, Dutch, Portuguese, Turkish and
   Ukrainian. Portuguese is the European one (Claude's choice, told to the owner); a Brazilian phone gets it too.
2. **Which one is shown** is Android's choice by the phone's languages. The app also has its entry in Android's "App languages",
   so it can be set apart from the phone; the build makes that list from the folders (`generateLocaleConfig`). The app has no
   switch of its own.
3. **The words:** the texts address one person informally in every language. Each concept of `docs/wording.md` has one word per
   language, in the table there. `SPEC-music-tone.md` holds too: the joke is one that works in the language, not a literal one.
4. **A–Z:** Cyrillic letters are headers of their own after Z and before "#", in the order of the Ukrainian alphabet
   (Ґ after Г, Є after Е, І and Ї after И, Й after them). Й and Ї are letters, Ё stands under Е. Latin letters with a mark stay
   with their plain letter in every language, also in Polish, Romanian and Turkish (Claude's choice): one order for a library with
   artists from everywhere. Other scripts stay under "#".
5. **Letter case:** a name inside a sentence is in lower case in every language but German; a capital follows the language's rule
   (Turkish i and İ).
6. **Every language is complete:** the same keys, the same placeholders, and for each plural exactly the forms Unicode's CLDR gives
   the language. A new text comes in all eleven languages in the same commit.
7. **Mistakes:** the settings, under "About", have a row "Report a mistake in the texts" that says an AI wrote or translated them.
   It opens GitHub's form (`.github/ISSUE_TEMPLATE/translation.yml`) in the browser with the language and the app's version
   filled in; nothing is sent before the person sends the form. Corrections come as issues (owner, 2026-12-28); there is no
   translation service. The form exists once this is on `main`; until then the link opens an empty issue.

## Not in scope

- Languages written from right to left, and languages other than these.
- The project's pages, the release notes and the app's code: English, as before.

## Checks

- `StringsTest`: 6, that no text was left in English, and that no folder is missing from the table of plural forms.
- `WordingTest`: a text that names another text's button holds that button's name, in every language. The banned words are English
  and German.
- `AlphabetTest`, `NamesTest`: 4 and 5.
- In native graphics, in every language, at font scale 1 and 2: the bar at the bottom (`PlacesBarTest`), the tiles and buttons of the
  settings (`SettingsTilesPictures`), the setup's questions (`SetupStepsLayoutTest`), the settings' search
  (`SettingsSearchLayoutTest`), and backup, duplicates and "About" (`PagesInEveryLanguageTest`).
- `SettingsListTest`: whatever can be tapped in the settings is found by the search, in every language.
- `SettingsRouteTest`: 7.

What no test can say is whether a sentence sounds right. No native speaker has read the nine new languages.

## For the eyes, on a phone

- [ ] The app's entry in Android's "App languages" lists the eleven languages, and choosing one changes the app and its
      notifications.
- [ ] The setup's battery step names Android's choice "Unrestricted" as Android itself does in each language. The words are
      Claude's and not compared with a phone: Sans restriction, Senza limitazioni, Sin restricciones, Bez ograniczeń, Fără
      restricții, Onbeperkt, Sem restrições, Kısıtlanmamış, Без обмежень.
- [ ] The list, a song, the suggestions and the notifications, once in Polish (long words) and once in Ukrainian.
- [ ] A–Z with Cyrillic artists: headers and the letter bar.
- [ ] The row "Report a mistake" opens the form with language and version filled in (once it is on `main`).
