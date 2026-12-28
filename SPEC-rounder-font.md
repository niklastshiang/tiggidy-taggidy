# Delta spec: a rounder font

Status: chosen by the owner on 2026-12-28 ("vielleicht auch eine weniger harte Schrift"; "Nunito" on a card with a comparison of
Roboto, Nunito, Rubik and Google Sans on the list and the settings). Release 12. Changes `app-shell` only.

## What changes

1. **Every text of the app is set in Nunito,** titles, buttons and dialogs included. Notifications stay in the system's font,
   which Android sets. Sizes, line heights, weights and the spacing of the titles stay as they are.
2. **The font is in the app:** the variable file from Google Fonts, unchanged (277 KB, version 3.602, SIL Open Font License 1.1).
   Nothing is loaded from the network. The licence is on the page "Licences".
3. **Languages:** the file has every letter of the app's languages and of those planned for release 11 (French, Italian, Spanish,
   Polish, Romanian, Dutch, Portuguese, Turkish, Ukrainian), read from its character table on 2026-12-28. A song title in a script it lacks
   (Japanese, Arabic) is drawn in the system's font for that script, as before.
4. **Widths:** Nunito runs a little wider than Roboto. What is measured (the bar's names, the hero titles, a row's note) is
   measured in Nunito too. No text is cut that was not cut before.

## How

`shell/theme/Nunito.kt` lists every weight the screens use; Compose draws only listed weights. The theme's type scale names the
family, so `Text` inherits it. Three styles are built outside the scale and name it themselves: the bar's names, the hero
title, the search field.

## Testing Strategy

- The type scale, a plain text, and the hero title carry Nunito; every weight written in the sources is in the family.
- The existing layout tests in native graphics, German and at font scale 2, run in Nunito as they are.
- On the phone: the list, a song, the settings and the search, light and dark, before the release.

## Out of scope

A choice of fonts in the settings; the widths of Roboto Flex.
