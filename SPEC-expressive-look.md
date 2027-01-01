# Delta spec: a louder look — the list, the song view and, lightly, the settings

Status: approved by the owner on 2026-12-03 ("passt"), with Claude's five choices below and the
settings' drawing. Built in release 2.
Intent: `docs/intent/expressive-look.md` (confirmed by the owner on 2026-12-03). Evaluation:
`docs/evaluation-expressive-look.md`. Drawings: `docs/drawings/expressive/` (five screens,
approved by the owner on 2026-12-03, "Neues Design gefällt mir"; the settings' drawing with the
spec, "passt").

Changes the shipped module `app-shell` only: how the list, the song view and the settings look
and move. For release 2, after undo.

What does not change: what any screen does, which texts it says, what a tap does, the order of
the songs, the bar and its marks' meaning, the setup, the dialogs, the notification. No bottom
sheets (owner, 2026-12-03; backlog).

## What changes

### Shared building blocks (`shell/theme`, `shell/parts`)

1. **Type.** Three new roles on top of today's: *hero* (the list's and the settings' title 45 sp
   weight 800; the song's title 52 sp weight 820; both in `primary`), *card title* (22 sp weight
   720, the week's cards) and *section title* (20 to 24 sp weight 720, in `primary`). The
   font is Nunito since release 12 (`SPEC-rounder-font.md`; before, the platform's). A hero title that does not fit in two lines, or only with a word broken in two, shrinks in steps to 34 sp, then
   ends with an ellipsis; this is tested in native graphics mode (CLAUDE.md).
2. **Shape.** Corners follow the drawings: 32 dp for the week's cards, 36 dp for the progress
   card and the lyrics card, 28 dp for cards and outer row corners, 6 dp for the inner corners
   of segmented rows, 44 dp at the bottom of the song's cover. `Shapes` is built in one call,
   never with `copy()` (a bug of material3 1.5.0 resets the larger sizes).
3. **Segmented rows.** One composable of our own: every row has its own surface
   (`surfaceContainer`), rows of a group are 3 dp apart, the group's first and last row have
   28 dp (the list: 20 dp) outer corners, the others 6 dp. Used by the list's older and existing
   songs, the song's tags, the settings' bar switches and requirements. Built by hand, not with
   `SegmentedListItem`: the rows hold the bar's segments and switches, which the ready-made item
   has no slot for. (Claude's choice 1.)
4. **Buttons.** *(Replaced by `SPEC-buttons.md`, release 16.)* The main action of a card is 56 dp high with 28 dp corners ("Show all lines",
   "Retry", "Take back change"); secondary ones 48 dp. On press the corners go to 16 dp and back
   with the fast spatial spring.
5. **Special shapes.** A nine-lobed cookie, built with `androidx.graphics.shapes`
   (`RoundedPolygon`, `Morph`; version 1.0.1 arrives with material3, no experimental annotation
   in its classes, seen in the artifact on 2026-12-03), not with material3's `MaterialShapes`.
   Two uses only: the "done" mark on a week card, and the placeholder of a song without a cover
   in the song view.
6. **Loading indicator.** (Since release 15 it is a turning record, `SPEC-record.md`; what follows is how it was before.)
   material3's `LoadingIndicator` (still
   `@ExperimentalMaterial3ExpressiveApi` in 1.5.0, seen in the artifact) behind one composable
   of our own, `TiggidyLoading`, the only place that opts in. It is shown where the app waits
   without knowing how long: the first scan before the count is known (today a wavy line
   without progress), and beside a song's lyrics line while that song is being aligned. Where
   the app knows how far it is (the scan's count, the progress card), the wavy line stays.
   (Corrected on 2026-12-03: the app has no round progress indicator to replace.) Built on
   2026-12-05: on the scan screen at 48 dp, saying what the line said ("Progress: 0 of 0"); in
   the song view at 32 dp in the lyrics card's colour, before the bar mark, saying "Being aligned
   now". To know its song, the service's progress names the song's URI (`AligningNow.uri`).
7. **Motion, the rule.** Every animation below runs only for an event the owner sees: a tap, a
   screen opening, a song becoming done while the list is on screen. A rebuild of a screen's
   state from the background moves nothing with animation. When the system's "remove
   animations" is on (animator duration scale 0), every one of them is skipped and the end
   state is shown at once. Springs come from `MaterialTheme.motionScheme` (expressive): spatial
   for bounds and shape, effects for colour and alpha.

### The list

8. **The top (the loud one, owner's choice).** The title "Your songs" as hero type on two
   lines; the filter chip filled (`secondaryContainer`, 48 dp, weight 650); the icons as today,
   "Take back the last run" included; its place is kept when it is not shown, so that the title
   breaks the same way with and without it.
9. **The progress card** in `primary`: the song's number in 72 sp ("1/3"), "Aligning lyrics"
   and the title (26 sp) beside it, a wavy progress line 6 dp thick (`LinearWavyProgressIndicator`,
   no experimental annotation in 1.5.0), Cancel as a tonal 48 dp button. Its numbers and its
   behaviour are today's.
10. **The current week as large cards.** The songs of the newest group *when it is the current
    week (day, month: the current one, as the grouping is set)* are cards: cover 108 dp with
    26 dp corners, the title as card title, the artist 15 sp, the segments 10 dp high, the line
    below 13 sp. Every other group and the existing songs are compact segmented rows (cover
    52 dp, title 16 sp, segments 6 dp; the artist keeps its own line, other than in the drawing,
    so that the strip and its line stay the 48 dp target they are today). Inside the existing
    songs' card the rows take `surfaceContainerHigh`. With the filter on, the same rule holds
    for what is left.
11. **Group headers:** section title (the current group 24 sp, others 18 sp), the count as a
    tonal pill.
12. **A song becoming done.** When a rebuild shows that a song which did not meet the bar now
    does, and the list is on screen, and the song's row is composed: the newly met segments fill
    one after the other (60 ms apart, spatial spring), the card's surface goes to
    `primaryContainer` and the cookie mark morphs in from a circle; after 4 s the surface goes
    back, the mark stays as long as the song is in the current group (after release 12 in every
    row, `SPEC-song-status.md` 1). A song that already met
    the bar when the list was opened shows the mark without motion. This is the one exception
    to "the background moves nothing": the owner's event is the song becoming done.
    (Who can cause it: `pipeline` through the run signal, and the song view's Retry. A rebuild
    that changes nothing about a song animates nothing; tested.)
13. **A press on a row or card:** it scales to 0.98 and its corners grow by 4 dp while pressed,
    with the fast spatial spring.
14. **Rows that change place** when the owner toggles the filter or the fold move with
    `Modifier.animateItem()` (no experimental annotation in foundation 1.13.0, seen in the
    artifact), for 700 ms after the tap. A rebuild from the background places rows without
    animation (7): the placement is then a snap. Since release 14 they move with the default
    effects spring, an exception to 7's "spatial for bounds": the spatial one took 325 ms to 99 %
    of the way and went beyond it, this one takes 165 ms and does not (computed from the two
    springs; the owner found the opening of a week a little too long, 2026-12-30).

### The song view

15. **Colours from the cover.** The view's colour scheme is generated from the song's cover;
    without a cover, or when the cover has no colour, the app's scheme is used (the chosen
    colour source, Material You included). Light and dark both. The scheme applies to the song
    view only; going back restores the app's.
    Decided by the owner on 2026-12-04 from the spike (`spikes/cover-colours/RESULTS.md`): **a
    quantiser of our own, and every cover scheme as strong as the app's own colours.** The
    cover, scaled to 112 x 112, votes for a hue: every pixel that has a colour (OKLCH chroma
    from 0.04, lightness between 0.18 and 0.96) with its chroma, in 36 bins of 10 degrees; the
    strongest bin with its two neighbours gives the hue, rounded to whole degrees. A cover with
    fewer than 1 % coloured pixels has no colour (3 % missed one of the spike's covers;
    confirmed by the owner on 2026-12-04). The scheme is `schemeFor(hue)`, the generator of the own colour: the hue is
    the cover's, the strength the app's.
    Built in Kotlin beside `schemeFor` (`shell/theme`), not in the Rust core as choice 2 had
    it: the cover is decoded in Kotlin and the OKLCH arithmetic is there (Claude's choice 7).
    The hue is found off the main thread when the view opens: from the row's small cover when
    the song was opened from the list (it is there at once, so the view comes in already in its
    colours), else from the decoded cover; the colours are then simply there, without an
    animation of their own.
    Who can change the view's colours: opening the view, and the cover swipe (SPEC-cover 12)
    settling on a candidate, but for one that came in by itself (SPEC-cover 13). A rebuild of the song's state (a run, Retry, "Take back change")
    does not find the hue again (tested).
    **The swipe** (owner, 2026-12-06, at the drawings of app-shell-37: "Seitenfarben ändern sich,
    wenn sich Cover auch ändert"): the scheme follows the candidate shown. When the pager settles
    on a candidate, its hue is found as above from the picture shown (the archive's 500 px
    thumbnail, the file's cover, the cover before the app, a picture from a file).
    Only another picture changes the colours (owner, 2026-12-07: "Die Farbe sollte sich nur ändern,
    wenn tatsächlich ein Bild gewechselt wird"): the page that loads does not. The colours move to
    the new scheme with the motion scheme's default effects spec, not while the finger drags. Swiping back to "In the file" gives the file's scheme again.
16. **The cover** full width as today, its bottom corners 44 dp; the back button 56 dp. The
    cover starts at the very top of the screen, under the status bar (owner, 2026-12-03: "die
    Leiste oben … zeigt nicht das Cover an. Sieht seltsam aus"); a thin veil in the background
    colour keeps the clock readable and becomes the background once the cover has scrolled
    away. The other screens stay inside the safe area. Without
    a cover: the cookie shape in `primaryContainer` with the note symbol and "No cover yet".
17. **Title and bar:** the title as hero type, the artist 22 sp, the segments 14 dp high, the
    line below as today's text. When the view opens, the met segments fill one after the other
    (as in 12).
18. **Lyrics as the second act:** the card in `primaryContainer`, 36 dp corners; the first line
    26 sp weight 750, the next two 22 sp, the unfolded rest 18 sp; time stamps as pills; "Show
    all lines" as a main button. The card stands above the tags. Every state the card has today (nothing found, failed, taken back, waiting, being
    aligned, instrumental) keeps its text and its Retry, in the new sizes. The full text opens
    as it does today.
19. **Tags as segmented rows;** a missing item of the bar is a row in a tinted container
    (a warm tone, `gapContainer` in the app's colours) with what the screen says about it today
    and a pill "Gap" (filled when the app can still fill the item, outlined when this version
    cannot; a screen reader hears what the mark said before). A met item keeps its check. Album
    artist and other fields outside the bar stay plain rows. The drawing's heading "Tags" is
    not built: it would be a new text (owner's to decide).
20. **Undo and quality cards** keep their content; buttons as in 4. The quality card keeps its
    three tints.
21. **Opening a song:** the row's cover grows into the view's cover and back, built by hand
    (owner, 2026-12-03: "Übergang von Hand bauen"): the cover is drawn from the row's measured
    place to the view's full width, its corners animated alongside. Not with
    `SharedTransitionLayout` / `sharedElement`: those need the screens inside an
    `AnimatedContent`, and the shell's own stack with its approved back gesture
    (SPEC-app-shell) would have to be rebuilt around them. The back gesture stays as it is.
    With a song without a cover the placeholder grows.
    As built (app-shell-34, `shell/parts/CoverFlight.kt`): the cover on its way is drawn by the
    shell over both screens; the row and the view do not draw theirs meanwhile. *The way in:* the
    place with the slow spatial spring (brought to rest within a thousandth of the way; Material's
    own threshold would end in a jump of some 10 px), the view's alpha with the effects spring,
    the list still drawn under it. *The way back* is driven by the back's own exit animation
    (200 ms, no spring), so that the cover and the leaving screen are one movement (Claude's
    choice 6); it starts where the screen shows the cover at that moment, shrunk by a gesture or
    not. No way back when the cover has been scrolled off the screen or the row is no longer
    there: the back is then as before. Until the view has decoded its own cover it shows the
    row's small one, so that the end of the way in is not a blank tile.
    Who can start it: the owner's tap on a row and the owner's back from that song. A song opened
    in any other way starts nothing, a rebuild starts nothing (tested); with "remove animations"
    on at the moment of the tap or the back, nothing flies.

### The settings, lightly

22. The title as hero type with a 56 dp back button; section titles as section titles; the bar's
    switches and the requirements as segmented rows; the other cards with 28 dp corners;
    buttons 48 or 56 dp. Structure, order, texts and behaviour are today's. No motion beyond 4.

### Texts

23. New texts in both languages: "No cover yet" / "Noch kein Cover" (16), the pill "Gap" /
    "Lücke" (19), and the progress card's label without its count, "Aligning lyrics" /
    "Songtexte synchronisieren" (9; the count stands beside it as "1/3", and a screen reader
    hears today's sentence "Aligning lyrics · 1 of 3"). Every other text is today's.

## Claude's choices, for the owner

1. Segmented rows are built by hand (3), not with material3's `SegmentedListItem`.
2. **Colours from the cover: a spike first** (`spikes/cover-colours/`), because there is no
   public Compose API for it. It compares (a) Google's `material-color-utilities` as a
   dependency (licence, size, maintenance read on the day), (b) `androidx.palette` plus tones of
   our own, (c) a small quantiser and tone curve of our own in the Rust core, on twenty real
   covers: contrast of every text pair, how the result looks next to the cover, the time on the
   Pixel 6. The owner picks from its RESULTS.md. Everything else in this spec does not wait for
   it.
3. The large cards follow the grouping (10): with "day" the songs of today are large, with
   "month" those of this month. With a month of 60 new songs that is a long run of large cards;
   the alternative is "at most the newest 12 are large".
4. The "done" highlight lasts 4 s (12) and is not repeated when the list is opened again.
5. The setup does not change; its type and shapes stay as approved.
6. The cover's way back (21) follows the back's exit animation instead of a spring of its own;
   two clocks for one movement would let the cover arrive before or after its screen has left.
   (2026-12-04; confirmed by the owner the same day.)
7. The quantiser lives in Kotlin (15), not in the Rust core. (2026-12-04; confirmed by the
   owner the same day.)

## Testing Strategy

- **Unit tests (Robolectric, Compose test rule):** which songs are cards and which rows, for
  each grouping and with the filter on; the texts and content descriptions of every state are
  the ones before this change (the existing screen tests keep running, adjusted only where a
  node moved); touch targets of every button at least 48 dp; "No cover yet"; both languages.
- **Motion:** with the test clock: a rebuild that turns a song to "meets the bar" starts the
  fill, a rebuild that changes nothing starts no animation, a rebuild while the list is not on
  top starts none; with animator duration scale 0 the end state is there in the first frame.
  Each test is seen red against inert plumbing first.
- **Native graphics mode:** the hero titles with a long title in German (shrinks, then
  ellipsis), a week card with a long title and artist, a tag row with a long value; nothing
  overlaps, nothing is cut without an ellipsis.
- **Contrast:** every text pair of the app's schemes (light, dark, the gap container, the
  progress card in `primary`) checked by a test against 4.5:1 (3:1 from 24 sp); for cover
  schemes the spike says how this is guaranteed.
- **On the Pixel 6:** every changed screen opened in both themes and both languages and its
  screenshot read, with Material You once; a song becoming done watched in the list; a song
  opened and closed; "remove animations" on; TalkBack reads every row as before.
- Coverage as CONSTRAINTS.md says (95 % when this was built, 85 % since ADR 0011); a composable that
  only draws is not excluded for being hard to test.

## Success Criteria

1. The owner looks at the list and the song view on the phone and finds them as loud as the
   setup (the intent's criterion).
2. Every screen does and says what it did before: the existing behaviour tests pass.
3. A song becoming done is seen moving in the list; nothing else moves without a tap.
4. With "remove animations" on, nothing moves.
5. The song view takes its colours from the cover and stays readable on every one of the
   spike's twenty covers; without a cover it has the app's colours. (Readable on any cover: a
   test holds every text pair at 4.5:1 for each of the 360 hues a cover can give, both
   themes.)
6. The list of some 700 songs scrolls without dropped frames that the owner notices (a phone
   step; a macrobenchmark is not asked for).

## Boundaries

- **Always:** the motion rule (7); labels stay on every control; 48 dp targets; the drawings
  are the reference for sizes and colours.
- **Ask first:** any new dependency (the spike's outcome); any experimental API beyond the
  loading indicator; a change of a text; a change to the setup.
- **Never:** code or assets from PixelPlayer (proprietary today); a change of what a tap does;
  animation on a background rebuild other than 12.
