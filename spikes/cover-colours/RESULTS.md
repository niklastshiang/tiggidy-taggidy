# Spike cover-colours: three ways from a cover to the song view's colours

Run on 2026-12-04 on the PC (Robolectric's native graphics decode the covers and run
androidx.palette), over twenty covers from the owner's music (outside git; chosen by
`work/pick.py` for the darkest, lightest, greyest and most colourful ones and a spread of hues).
The time was measured on the owner's Pixel 6 the same day with the app in this folder
(`README.md`).

**Decided by the owner on 2026-12-04: (c), and every cover scheme as strong as the app's own
colours** ("nehmen wir c. Alle Cover sind kräftig").

For the owner to choose from (SPEC-expressive-look, 15, Claude's choice 2). To look at:
`work/report.html`, each cover beside a small song view in each way's colours, light and dark.

## What was already there

The app makes its schemes itself: `schemeFor(hue, dark)` turns the approved violet scheme to any
hue in OKLCH and moves lightness until its text pairs reach 4.6:1 (SPEC-app-shell, the own
colour). So "tones of our own" in (b) and (c) are not new code: both only have to find **one hue**
in the cover. Only (a) brings tones of its own.

## The three ways

Every way sees the cover scaled to 112 x 112.

| | (a) material-color-utilities | (b) androidx.palette | (c) a quantiser of our own |
|---|---|---|---|
| What it does | Google's quantiser and score pick a seed; Google's scheme (tried: *tonal spot*, Android's default, and *fidelity*) makes every role | the "vibrant" swatch, else the dominant one, gives the hue; `schemeFor` makes the roles | every pixel with a colour votes for its hue with its chroma, in 36 bins; the strongest bin with its neighbours gives the hue; `schemeFor` makes the roles |
| New dependency | `com.materialkolor:material-color-utilities` 6.1.0 (2026-11-26): MIT, the generated code Apache-2.0; 261 kB as an `.aar`; generated from Google's Kotlin source, published by one maintainer (979 stars). Google publishes no Maven artifact of its own; its Java code reaches Android apps only inside MDC-Android. Upstream's last commit: 2026-12-01. Pulls `poko-annotations` (7 kB) | `androidx.palette:palette` 1.1.0 (2026-10-21), Google, Apache-2.0, 29 kB | none; about 40 lines (here in Kotlin; SPEC names the Rust core as its place) |
| Both licences fit GPL-3.0-or-later | yes | yes | – |

Facts about the libraries were read on 2026-12-04 from the projects' repositories, Maven Central
and developer.android.com.

## Contrast

Every text pair the app's own tests hold to 4.5:1 (`SchemeForTest`): ten that Material pairs
itself (onSurface on surface, …) and six the louder look uses on its own (onSurface,
onSurfaceVariant, error and "good" on `primaryContainer`; `primary` on the background and on
`surfaceContainer`). Forty schemes per way (twenty covers, light and dark).

| Way | Covers with one of Material's pairs below 4.5 | Covers with one of the louder look's pairs below 4.5 | Lowest |
|---|---|---|---|
| (a) tonal spot | 0 | 20 of 20 | 2.87 |
| (a) fidelity | 0 | 20 of 20 | 1.00 |
| (b) palette, own tones | 0 | 0 | 4.65 |
| (c) own quantiser, own tones | 0 | 0 | 4.65 |

- (a) keeps Material's own pairs and nothing else. The lyrics card (`primaryContainer`) is where
  it breaks: onSurfaceVariant on it falls to 3.4 with tonal spot in 36 of 40 schemes, error to
  2.9, "good" to 3.4; with fidelity the container takes the cover's own tone and onSurface on it
  reaches 1.0 (unreadable). With (a) the song view would have to change which roles it puts on
  that card (onPrimaryContainer for every text), and error and "good" would need colours made
  per scheme.
- The own tones hold on any hue: `schemeFor` over every tenth of a degree, both themes, has its
  lowest pair at 4.597 (`work/every-hue.txt`). That is the guarantee the spec asks for: no
  cover can produce a scheme the app's tests have not covered in kind. A test over the whole
  circle belongs to app-shell-36.

## What each way picks

| Cover | (a) | (b) | (c) |
|---|---|---|---|
| 01: black, a grey drawing | Google's fallback blue | none: the app's scheme | none |
| 03: a black-and-white photo | nearly white, hue of the noise (197) | none | none |
| 10: black, a small green leaf | nearly black `#060003`, hue of the noise (345): a pink scheme | green | green |
| 13: white, a green leaf | nearly white, hue of the noise | mint | the leaf's green |
| 14: black, a small green shape | nearly black `#010000`, hue 29: a red scheme | bright green | none (too few coloured pixels) |
| 08: grey, coloured letters | red | green | red |
| 11: white, an orange splash, a red mouth | red | sand | sand |
| 12: a yellow title on dark teal | teal | yellow | yellow |
| 18: dark grey, a dark red curtain | dark blue-grey | yellow (the candles) | dark red |
| 19: magenta and purple, a yellow title | purple | yellow | magenta |
| 17: pastel lilac | lilac | pink | lilac |
| 09: ochre and black, yellow tape | ochre | yellow-green | yellow-green |
| the other eight (red, orange, blue, teal ones) | the same hue within 10 degrees in all three | | |

- **(a) has no notion of "this cover has no colour".** On four of twenty covers (03, 10, 13, 14) its seed
  is a nearly black or nearly white pixel whose hue is noise, and the scheme takes that hue at
  full strength; on a fifth (01) it is Google's fallback blue. It would need a guard of our own in front of it, which is most of (c).
- **(b) goes for the accent**, the most vivid small thing (the yellow title, the candles); on 08
  that is a green letter. Lively, and on 08, 18 and 19 not the colour one would name the cover
  by.
- **(c) goes for the colour there is most of**, weighted by how colourful it is. It misses 14,
  where the colour is under 3 % of the cover; the threshold is one constant.
- **What the own tones cannot do: strength.** `schemeFor` keeps the violet scheme's chroma, so a
  pastel cover (17) and a loud one (20) get equally strong schemes, only the hue differs. (a)'s
  fidelity follows the cover's strength and pays for it with the contrast above. Scaling the
  chroma down for quiet covers would be a small addition to `schemeFor`; not tried here.

## Time on the Pixel 6

The spike's debug build (not optimised), each way over the twenty covers five times, the scaling
to 112 x 112 and both schemes included; decoding a cover file took 2.1 ms (median) besides.

| Way | First call | Median | Slowest |
|---|---|---|---|
| (a) tonal spot | 129 ms | 242 ms | 375 ms |
| (a) fidelity | 139 ms | 277 ms | 400 ms |
| (b) palette, own tones | 12 ms | 18 ms | 29 ms |
| (c) own quantiser, own tones | 37 ms | 60 ms | 72 ms |

All three belong off the main thread; none is slow enough to decide between them. (c) is slower
than (b) because every pixel is converted to OKLCH.

## The share of coloured pixels, tried afterwards

With 1 % instead of 3 %, cover 14 gets its green (hue 139) and nothing else changes: 01 and 03,
the two black-and-white covers, still have no colour. app-shell-36 takes 1 % (Claude's choice;
the owner did not answer this one).

## Recommendation

**(c), the quantiser of our own with the app's own tones.** No new dependency, the contrast is
guaranteed by the generator the app already ships and tests, covers without a colour fall back
to the app's scheme by themselves, and its picks were the ones closest to how the covers read.
(b) is the alternative when the accent is wanted rather than the main colour; it costs 29 kB.
(a) is the most "Material" answer and the most work: a dependency kept by one person, a guard for
colourless covers, and other roles on the lyrics card.

Open, for the owner:
1. The way: (c), (b) or (a).
2. With (b) or (c): should a quiet cover get a quieter scheme (chroma follows the cover), or
   are all cover schemes as strong as the app's own colours?
3. With (c): the share of coloured pixels below which a cover has "no colour" (3 % here; cover
   14 would need a lower one, not tried).

## What app-shell-36 takes from this

- The hue as whole degrees, so that a cover can only produce one of 360 hues per theme and a
  test over those covers every scheme there can be.
- The quantiser in Kotlin beside `schemeFor`, not in the Rust core: the cover is decoded in
  Kotlin, the OKLCH arithmetic is there already, and the core would need both again
  (SPEC-expressive-look, 15).
