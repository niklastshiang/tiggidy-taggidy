# Delta spec: a rounder font

Status: chosen by the owner on 2026-12-28 ("vielleicht auch eine weniger harte Schrift"; "Nunito" on a card with a comparison of
Roboto, Nunito, Rubik and Google Sans on the list and the settings). Release 12. Changes `app-shell` only.

## What changes

1. **Every text of the app is set in Nunito,** titles, buttons and dialogs included. Notifications stay in the system's font,
   which Android sets. Sizes, line heights, weights and the spacing of the titles stay as they are.
   The first build of release 12.0 drew every text in the file's thinnest weight, 200, titles too: the fonts were listed by weight, but
   their place on the file's axis was not named, and then Compose draws the file's own default. Seen by the owner on his phone on
   2026-12-30 ("sieht die Schrift auf dem Handy sehr dünn aus"); he chose the drawing's weights, 400 for plain text ("lieber wie im Entwurf").
2. **The font is in the app:** the variable file from Google Fonts, unchanged (277 KB, version 3.602, SIL Open Font License 1.1).
   Nothing is loaded from the network. The licence is on the page "Licences".
3. **Languages:** the file has every letter of the app's languages and of those planned for release 11 (French, Italian, Spanish,
   Polish, Romanian, Dutch, Portuguese, Turkish, Ukrainian), read from its character table on 2026-12-28. A song title in a script it lacks
   (Japanese, Arabic) is drawn in the system's font for that script, as before.
4. **Widths:** Nunito runs a little wider than Roboto. What is measured (the bar's names, the hero titles, a row's note) is
   measured in Nunito too. No text is cut that was not cut before.
5. **The thickness is the owner's choice** (owner, 2026-12-30, release 12.1): "Text thickness" / "Schriftstärke" on the page "Look", between
   the colours and the grouping, in three steps. Medium ("Mittel"), the default, draws the weights the screens ask for, 400 for plain text
   (owner, the same day, on a picture of 200, 300 and 400: "lieber wie im Entwurf"); light ("Fein") is 100 less, bold ("Kräftig") more,
   each for every text, so a title stays thicker than the text below it. Bold is 200 more for plain text, less for what is heavier already, and 100
   more for the heaviest title (850), whose place on the font's axis ends at 1000 (owner, 2026-12-30, release 14: "Ja" to about 20 % more instead of
   10; up to release 13.0 it was 100 for every text, and Nunito's own axis hardly grows between 400 and 500). It changes at once, is kept over a restart and goes into a
   backup (`text_thickness`). The Easter egg is a picture and stays medium. The names of the steps are *Claude's choice*.
6. **Each button shows its thickness before it is chosen** (owner, 2026-12-30, release 14: "sollte eine kurze Darstellung bekommen, wie es
   danach aussieht"; "A" on a card with `docs/drawings/release14/thickness-preview.png`): a large "Aa" at the weight of plain text stands above
   the name, and both are drawn in the button's own thickness, whichever one is chosen. "Aa" is a picture of the letters: it is the same in
   every language and a screen reader does not read it out. The search in the settings shows the same buttons.

## How

`shell/theme/Nunito.kt` lists every weight the screens use; Compose draws only listed weights. Each names its place on the axis
(`wght`), or the file's default, 200, is drawn. `TextThickness` holds one family per step. The theme's type scale names the chosen
family, so `Text` inherits it. Three styles are built outside the scale and name it themselves: the bar's names, the hero
title, the search field; they read it from `LocalNunito`.

## Testing Strategy

- The type scale, a plain text, and the hero title carry Nunito; every weight written in the sources is in the family.
- Every weight is wider than the one before it and than the file's default, in each of the three steps, and each step is wider than the
  one before: so the weight that was asked for is the one that is drawn.
- Each button's name and its "Aa" are in the button's own family, with every step chosen in turn; each "Aa" fills more of its picture than the thinner one;
  in German and English at font scale 1 and 2 no name is cut. A screen reader finds the name only.
- The chosen step is stored, reaches a text and a title at once, and arrives through a backup.
- `PagesInEveryLanguageTest` looks at its pages at font scale 2 in bold. Every test was run once with bold as the default (2026-12-30): one text
  was cut, the Italian "Ci sono suggerimenti in attesa" at font scale 2 in the studio view, and is "Suggerimenti in attesa" now.
- The existing layout tests in native graphics, German and at font scale 2, run in Nunito as they are.
- On the phone: the list, a song, the settings and the search, light and dark, before the release.

## Out of scope

A choice of fonts in the settings; the widths of Roboto Flex.
