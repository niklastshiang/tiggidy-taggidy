# Delta spec: "Did you know?" in the Wrap-Up

Status: confirmed by the owner on 2026-12-31 ("prima", to a draft with four sample texts), after his idea of the same day: "Das Wrap-Up könnte ja noch informativ sein und den Leuten was beibringen, z.B. über das Genre oder so".
Release 16. Changes `app-shell` (three pages of `SPEC-wrap-up.md`). Everything marked *Claude's choice* is for his eyes. It goes onto `main` after release 15.0.

## What it is

1. Three pages of the Wrap-Up carry one thing worth knowing that belongs to the owner's own songs, under the page's numbers: **Sound** (a genre), **Pulse** (the tempo) and **Decades** (a decade). It has the small heading "Did you know?" and one or two
   sentences. It is no page of its own, and a page's own numbers never make room for it.
2. **A fixed list, checked by hand.** The app carries the texts; it invents nothing, asks no model and needs no internet. The list is `docs/wrap-up-facts.md`: every fact with its sources and the day they were read, for a genre two sources that do not copy each
   other. Where two sources differ, the text says only what both carry. The sentences are our own, not copied from a source.
3. **No fact, no line.** A genre, a tempo or a decade without a fact leaves the page as it is without this spec.

## Which one

4. **Genre:** the first of the page's genres (up to five, the strongest first) that has a fact. A genre is looked up by its name without regard to capitals and hyphens, and if it has no fact of its own by the end of its name: "Deep House" and
   "Tech-House" have that of House, "Pop Punk" that of Punk. So every text names the genre it speaks of and is true of the whole family. A name whose end misleads is on a list in the code: "Lovers Rock" is reggae, "Indian Classical" has no piano, "G-Funk" is hip hop.
5. **Tempo**, by the median:

   | Median BPM | Says |
   | --- | --- |
   | 60 to 99 | the pulse of an adult at rest |
   | 100 to 119 | the beat of chest compressions |
   | 120 to 129 | how fast people walk |
   | 160 to 210 | how fast runners step |
   | every other | the metronome |

6. **Decade:** the one with most songs among those the page shows (the last seven), the earlier one if two have as many; from the 1950s to the 2020s.
7. The same songs give the same text: it is chosen, not drawn by lot (*Claude's choice*, so that the interim result and the picture agree).

## How it is shown

8. The text stands in the page's ink with a line at its left and no ground of its own, so that the contrast of rule 10 of `SPEC-wrap-up.md` holds. A screen reader hears heading and text as one. It comes in last.
9. A page with a fact stays **12 seconds** instead of 8, because there is more to read (*Claude's choice*). A finger held on the page still stops it.
10. It is on the shared pictures too. Nothing is cut, in any language, at any size of letters.
11. **Languages:** each text is in all eleven. A test holds the numbers, names and places of every language against the English text. It cannot judge the language itself: nobody who grew up with the nine younger languages has read them.

## Not in scope

A page of its own, facts about an artist or a song (they need a source per artist, and so the internet), more than one fact a page, a link to the source in the app.

## Tests

| Rule | Tests |
| --- | --- |
| 2, 11 | `WrapUpFactsTest` (the list, the texts of every language) |
| 3 to 7 | `WrapUpFactsTest` |
| 1, 3, 8 | `WrapUpFactsShownTest` |
| 9 | `WrapUpClockTest`, `WrapUpFactsShownTest` |
| 10 | `WrapUpPicturesTest` |

## On the phone, before the release

1. The three pages with the owner's songs: the fact fits what is in front, and there is time to read it.
2. TalkBack on one of them.

On the Pixel 6, 2027-01-01: 1 is right. 2 in part: heading and text are one element in the accessibility tree, so they should be read in one go; nobody has heard it (the focus could not
be moved there over adb).
