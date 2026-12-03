# Evaluation: a louder look for the list and the song view

For the intent `docs/intent/expressive-look.md` (confirmed by the owner on 2026-12-03). This is
the evaluation the intent asks for before any drawing or spec: today's screens against Google's
Material 3 Expressive guidance and against the owner's model, PixelMusic. It ends in a list of
changes per screen and a recommendation for each experimental part; the owner decides on each.

All outside facts were read on 2026-12-03 by two research agents; what they could not read is
listed at the end. Nothing here is built yet.

## Summary

1. **Motion is the largest gap, not type.** The theme sets `MotionScheme.expressive()`, and no
   screen calls an animation: not the list, not the song view, and not the setup either. The
   setup is loud through one type jump, one tilted shape, empty room and one full-width button.
2. **The list and the song view are quiet because everything has the same weight.** Each has one
   large text (30 and 32 sp) and then 12 to 18 sp; corners are 16 to 24 dp throughout; the most
   used colour is the muted `onSurfaceVariant`; rows sit on the plain background.
3. **Almost everything PixelMusic does to look loud is stable API.** Tinted containers per row,
   animated corner radii, springs, emphasised type, colour from the cover, the lyrics' current
   line. Experimental in material3 1.5.0 are only the loading indicator, the ready-made
   `MaterialShapes` and the bottom sheets.
4. **Google's own research carries a warning that fits this app.** A playlist that replaced the
   song list with large album art looked modern and lost usability. That supports the owner's
   density decision: large cards for the current week only, compact rows for the rest.
5. **PixelMusic is GPL-3.0**, as this app is. Ideas and layout are free to take; code could be
   taken with its notices. Recommendation: take the ideas, write the code here (its code sits on
   a material3 alpha and on internal colour utilities).

## Today's screens

Counted in the source (`shell/setup`, `shell/list`, `shell/song`) and read off the screenshots of
2026-12-03.

| | Setup | List | Song view |
|---|---|---|---|
| Largest type | 88 sp (one number), 34 sp title | 30 sp title | 32 sp title |
| Everything else | 12 to 24 sp | 12 to 18 sp | 12 to 18 sp |
| Corners | 20, 32, 52 dp, a tilted shape | 10 to 24 dp | 16 to 24 dp |
| Most used colour | `primary`, `onSurfaceVariant` | `onSurfaceVariant` (16 uses, next: 5) | `onSurfaceVariant` (13 uses, next: 5) |
| Surfaces | background, one filled button | rows on the background; one container for existing songs | cards in `surfaceContainer` |
| Animation calls | none | none | none |

The setup shows one thing per screen with room around it. The list shows many equal things.
That, more than any single size, is the difference the owner sees.

## What the guidance says

- **Emphasised type** is for "select pieces of text", to divide content and draw the eye; the
  `Typography` of material3 1.5.0 has 15 `*Emphasized` styles, stable.
- **Shape:** the corner scale runs 4, 8, 12, 16, 20, 28, 32, 48 dp and full. Today's list and
  song view stop at 24; the scale's upper half is unused.
- **Colour:** lists in Expressive sit in a surface container, a selected item in
  `secondaryContainer`. Google's research credits "high-contrast containment" and larger buttons
  for its usability gains (46 studies, more than 18,000 participants; key elements found up to
  four times faster).
- **Motion:** `MotionScheme.expressive()` is "recommended for prominent UI elements and hero
  interactions", `standard()` for "utilitarian UI elements and recurring interactions". Spatial
  springs for bounds and shape, effects springs for colour and alpha; small things fast, full
  screens slow.
- **Lists:** `SegmentedListItem` with `ListItemDefaults.segmentedShapes(index, count)`: one
  container per row, a small gap, larger corners on the first and last row. Stable.
- **Cautions from the same research:** the playlist case above ("No amount of expressive design
  will beat basic functionality"); removing text labels hurt; a strong minority preferred the
  calmer version; established patterns should be respected.

## What PixelMusic does

Repository `ianshulyadav/PixelMusic`, GPL-3.0, last release 1.8.11 of 2026-10-31, 489 stars. It
derives from PixelPlayerOSS (GPL-3.0); the original PixelPlayer is proprietary today and nothing
may be taken from there. It pins material3 `1.5.0-alpha25`, so it is no evidence of stability.

- **Rows:** each song is its own card in `surfaceContainerLow`, 22 dp corners, 8 dp gaps, no
  dividers, about 74 dp high. The playing row animates to a pill in `primaryContainer`, its
  cover to a circle.
- **Player:** the whole sheet in `primaryContainer` of a scheme generated from the cover; the
  title bold in a rounded variable font; three transport buttons 90 dp high whose corners
  animate.
- **Lyrics:** 22 sp base; the current line bold, in the accent colour, scaled 1.07; the
  neighbours scaled down, at 0.6 and 0.3 alpha and blurred; the list snaps the current line to
  a fixed place.
- **Motion:** springs for sheets and gestures, slide and scale between screens, shape morphing
  only on the play button. No shared element transitions.
- **Everything is a tinted container;** nothing sits on the plain surface.

## Changes proposed

Each is a proposal for the drawings, not a decision. "Stable" means no experimental annotation
in material3 1.5.0 or its animation libraries, as far as the sources below were read.

### The list

| # | Change | Axis | API |
|---|---|---|---|
| L1 | Songs of the current week as large cards: cover 96 to 112 dp with 28 dp corners, title 22 sp emphasised, the bar's segments thicker, the card in a tinted container | type, shape, colour | stable |
| L2 | Older and existing songs stay compact but become segmented rows: one container per row, a small gap, larger corners at the first and last row of a group | shape, colour | stable (`SegmentedListItem`, or the same by hand) |
| L3 | A song becoming done: its segments fill one after the other with the spatial spring, the row's container goes to `primaryContainer` for a moment, then settles. Only while the list is on screen and the change belongs to an event the owner sees (owner's rule) | motion | stable |
| L4 | Group headers ("This week") larger and in `primary`, with the count as a tonal pill | type, colour | stable |
| L5 | Top of the list and progress card, level "quiet": as today, the title at 34 sp like the setup | type | stable |
| L6 | Top of the list and progress card, level "loud": the title 45 sp emphasised, the progress card a full `primaryContainer` card with a wavy progress line and the song's number large, as the setup's 88 sp number | type, colour, motion | stable (`LinearWavyProgressIndicator`) |
| L7 | A press on a row answers: the row scales to 0.98 and its corners grow, with a spring | motion | stable |
| L8 | Rows that enter, leave or change place while the owner filters or folds move to their place (`animateItem`); an update in the background does not (owner's rule) | motion | `animateItem`: status not read, to verify |

L5 and L6 are the two levels the owner asked to choose between on the drawings.

### The song view

| # | Change | Axis | API |
|---|---|---|---|
| S1 | The cover as the main act: full width as today, with 32 to 48 dp corners at the bottom, the title over or right under it at 45 sp emphasised, the artist at 22 sp | type, shape | stable |
| S2 | The screen's colours from the cover (a tonal scheme generated from it), with the app's colours when there is no cover | colour | to decide: needs a colour quantiser; PixelMusic uses internal utilities, a public library would be a new dependency |
| S3 | Opening a song: the row's cover grows into the view's cover (shared element), back the same way | motion | stable since animation 1.10; no shape morph of the clip by itself |
| S4 | The lyrics as the second act: 22 sp lines instead of 16, the first lines large, time stamps as tonal pills; "show all" opens the full text | type, colour | stable |
| S5 | The bar's segments fill when the view opens, one after the other | motion | stable |
| S6 | The tag fields as segmented rows, a missing field in a tinted container with what fills it, so that the gaps are what the eye finds first | shape, colour | stable |
| S7 | Buttons (Retry, Take back change) at 56 dp with corners that change on press | shape, motion | stable |

There is no playback in this app, so PixelMusic's "current line" has no meaning here. The
backlog idea "the synced lyrics in Material 3 Expressive style" is S4; a karaoke view would be a
change of what the screen does and is out of scope.

## The experimental parts, one by one

| Part | What it would bring | Stability | Recommendation |
|---|---|---|---|
| `LoadingIndicator`, `ContainedLoadingIndicator` | The morphing-shape indicator for "looking up" and "aligning" | `@ExperimentalMaterial3ExpressiveApi` in 1.5.0; no signature change seen from alpha21 to 1.5.0 | Use it, behind one small wrapper of our own, so a change touches one file |
| `MaterialShapes` (35 ready shapes), `toShape` | Cookie and burst shapes for the cover placeholder, the empty list, the "done" mark | Experimental; the polygon plumbing was reworked in beta01 (2026-10-07) | Not from material3. The same shapes can be built with `androidx.graphics.shapes` (`RoundedPolygon`, `Morph`), which is its own library; its version and status are still to verify |
| Shape morphing | A placeholder shape that turns into the cover; the "done" mark that morphs in | As above | One place only (L3's done mark or the placeholder), through `graphics.shapes`, after the check |
| `ModalBottomSheet`, `BottomSheetScaffold` | The full lyrics, or the bar's explanation, as a sheet instead of a dialog | `@ExperimentalMaterial3Api`; changed in alpha21 and again in 1.5.0 (anchors, state, motion) | Not now. It also changes how a screen works, which the intent leaves out |
| `SplitButton` | Nothing this app needs | Unclear (deprecated layout, new API not found) | Not used |

Stable and usable without a decision: `MaterialExpressiveTheme`, `MotionScheme`, the emphasised
type styles, `SegmentedListItem`, the wavy progress indicators, `ButtonGroup` (already in the
settings), shared element transitions, springs and animated corner radii.

One known bug to keep in mind: in 1.5.0 `Shapes.copy()` resets `largeIncreased`,
`extraLargeIncreased` and `extraExtraLarge` (fixed in 1.6.0-alpha02); a theme that sets those
must build `Shapes` in one call.

## The owner's decisions (2026-12-03)

- The loading indicator: used, behind a wrapper of our own.
- Special shapes and morphing: yes, in few places, built with `androidx.graphics.shapes`, not
  with material3's `MaterialShapes`; the library's status is checked before the spec.
- Bottom sheets: not now; they go to the backlog.
- The song view takes its colours from the cover (S2), the app's colours when there is none.
  How (a library or code of our own) is settled in the spec.
- The drawings (four screens on the private design canvas
  <https://claude.ai/artifact/FvNWhmGhNyxzqez3kDRrXv>: the list with a quiet and with a loud
  top, the song with the cover's colours and without a cover) are approved ("Neues Design
  gefällt mir"). The top of the list is the loud one (L6).

## What must hold

- The owner's density decision: only the current week is large.
- The owner's motion rule: motion at an event the owner sees (a song becoming done, a song
  opened, a tap); a background update moves nothing with animation.
- The system's "remove animations" setting switches every one of these off. The research found
  no guidance on reduced motion, so this is our own rule, to be confirmed in the spec.
- Touch targets stay at 48 dp or more, text contrast as CONSTRAINTS.md says, in both themes and
  with Material You.
- Labels stay: no control loses its text for the sake of shape.
- A layout that depends on text widths gets a test in native graphics mode (CLAUDE.md).

## Not verified

- The Material 3 site (m3.material.io) could not be read by the tools (it renders with
  JavaScript): its pages on type, shape, colour, motion, lists and hero moments are missing
  here. The guidance above rests on Google's research article, the Compose reference and the
  Material Components documentation for Views.
- `animateItem`'s annotation; the dp value of `SegmentedGap`; whether some reference pages
  describe 1.6.0-alpha instead of 1.5.0.
- `androidx.graphics.shapes`: this project's Gradle cache holds `graphics-shapes` 1.0.1, a
  stable version number, which arrives with material3 (seen 2026-12-03). Whether `Morph` and
  `RoundedPolygon` carry an annotation there was not read.
- PixelMusic's row height on a device (74 dp is computed from its code); its claim that Google
  Sans Flex is under the OFL.

These are checked against the artifacts in this repository before the spec names an API.

## Sources (read 2026-12-03)

- Google Design, research on expressive Material:
  <https://design.google/library/expressive-material-design-google-research>
- Compose material3 release notes:
  <https://developer.android.com/jetpack/androidx/releases/compose-material3>
- Compose BOM 2026.11.01 (material3 1.5.0, animation 1.13.0):
  <https://dl.google.com/android/maven2/androidx/compose/compose-bom/2026.11.01/compose-bom-2026.11.01.pom>
- Reference: `MotionScheme`, `Typography`, `MaterialShapes`, `ListItemDefaults`,
  `SegmentedListItem`, `LoadingIndicator`, `ModalBottomSheet` under
  <https://developer.android.com/reference/kotlin/androidx/compose/material3/>
- Shared elements: <https://developer.android.com/develop/ui/compose/animation/shared-elements>,
  <https://developer.android.com/jetpack/androidx/releases/compose-animation>
- Material Components for Android, `docs/theming/Shape.md`, `docs/theming/Motion.md`,
  `docs/components/List.md`: <https://github.com/material-components/material-components-android>
- PixelMusic at commit `ca0efb08`: <https://github.com/ianshulyadav/PixelMusic> (`LICENSE`,
  `docs/PROVENANCE.md`, `docs/THIRD_PARTY_NOTICES.md`, `gradle/libs.versions.toml`, the UI
  sources named in the research)
