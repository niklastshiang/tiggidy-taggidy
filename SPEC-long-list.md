# Delta spec: long list — search, folding, A–Z

Status: approved by the owner on 2026-12-07 ("Ja, freigegeben"), with Claude's choices below.
Built: app-shell-44 to -47 (2026-12-07). Intent: `docs/intent/release-4.md`
(confirmed by the owner on 2026-12-07). Release 4.

Changes the shipped module `app-shell` (SPEC-app-shell, "The list", whose "Out of Scope" named
search and sorting; SPEC-expressive-look 8 to 14). What does not change: the index, a row, the
filter, the notices, the progress card. The list holds some 730 songs on the owner's phone.

## What changes

### Search

1. **Where it looks:** title, artist and album, and the file name when the song has no title (the
   row shows it then). Every word typed must occur in one of them, in any order, also inside a
   word: "park numb" finds "Numb" by "Linkin Park".
2. **How it compares:** without case and accents; ß as ss. "beyonce" finds "Beyoncé", "fur" and
   "für" both find "für". Letters with a stroke count as their plain ones (ø, ł, đ), æ and œ as two
   letters, the Turkish ı as i, every form of the apostrophe as the keyboard's.
3. **While one types:** the list follows every letter. It searches the songs already read; nothing
   is read again.
4. **What it shows:** one list of all hits, new and existing songs together, without groups and
   folds, in the order chosen (9), with their number above. Notices and the progress card are
   hidden as long as a word is typed; blanks alone search for nothing. The filter "Only songs that
   miss something" holds here too. Without a hit: "No song matches “<text>”", and with the filter
   on that it is on.
5. **Opening and closing:** a search button in the top bar opens the field and the keyboard. Back
   or the cross closes it and the list is where it was. The text stays when a song is opened from
   the hits and left again, and when the screen is built again; a new start of the app begins
   without it. What was typed is not stored.

### Groups that are done fold themselves

6. **Which:** by time, a group (week, day or month) of new or existing songs in which every song
   meets the bar is folded to its header, which says so in words: "12 songs · all meet the bar", no
   check mark (owner, 2026-12-07, on the drawing; after release 12 the mark says it and the words are for
   screen readers, `SPEC-song-status.md` 2). A tap unfolds and folds it. A
   group in which a song misses something is open and cannot be folded; the current week, day or
   month is never folded. The one fold over all existing songs stays.
7. **When:** groups fold at one moment only, when the list comes to the front. A group that
   becomes complete while the owner looks at it stays open until then. Who can make it complete:
   the job, the service, the owner's change in a song, a setting of the bar, another app; none of
   them folds a group under the owner's eyes (tested). A folded group that gets a song that misses
   something opens at the next build.
8. **What the owner opened** stays open until the app's process ends; it is not stored.
8a. **A tap shows at once** (owner, 2026-12-30: opening a week takes "ne Spur zu lang"). The rows of a
    folded group are kept with it, so a tap on its header only shows or hides them; it reads
    nothing and starts no build of the list. A build that was under way during the tap shows
    the group as the owner left it. The rows below are at their new place in about half the
    time they took before (`SPEC-expressive-look.md` 14).

### A–Z

9. **The switch** "By time" / "A–Z" stands with the filter above the list and holds for the whole
   list. "By time" is the list as it is. The choice is kept across starts. The filter is called "Only
   gaps" there, as drawn; TalkBack reads its long name.
10. **The order in A–Z:** by artist, then title (owner); a song without an artist by its title, or
    its file name. New and existing songs stand together. The comparison is that of the app's
    language (ä next to a), without case; "The Beatles" stands under T.
11. **Letters:** a header per letter, the first of what the song is sorted by; an accent counts as
    its letter. After Z come the Cyrillic letters, in the order of the Ukrainian alphabet
    (`SPEC-languages.md` 4, release 11). Digits, signs and other scripts stand under "#" at the end. No group is folded and
    no song has the large card of the current week.
12. **The letter bar** at the right edge, only in A–Z and not while searching: one entry per
    letter that has songs. A tap or a drag goes to the letter's header, and a drag shows the
    letter large beside the finger. The touch area is 48 dp wide and no row's own control lies
    under it. When the height is too small for every letter, a dot stands for those between two
    others; all can still be reached by dragging, and the one the list is at is always written.
13. **The filter** holds in A–Z; a letter without a song left is not shown.
14. **Switching** goes to the top of the list. Opening a song and coming back keeps the place.

### For all three

15. **TalkBack:** every header is a heading; a folded group says that it is folded; the letter bar
    is one control that goes to the next or the previous letter; the number of hits is announced
    when it changes.
16. All texts in English and German. The screens are drawn for the owner before they are built:
    the list with the switch, the open search with and without hits, a folded week, A–Z with its
    bar, light and dark.

## Claude's choices, for the owner

- A group folds only when the list comes to the front (7), and the current week never does (6): a
  song that was just finished is not hidden at once.
- Every word must occur (1), rather than any of them.
- "The" is not skipped (10): which words to skip depends on the language.
- Other scripts stand together under "#" (11); since release 11 Cyrillic has its own letters.

## Tech Stack

Kotlin, in pure classes next to `ListStateBuilder`. Comparison and letters with the platform's
`android.icu.text.Collator` and `java.text.Normalizer`, the letters of 11 by the app itself
(`AlphabeticIndex` gives every other script letters of its own). What the bar says of a
song is remembered from one build of the list to the next: asking for 800 songs took 6 s on the
emulator, too long for a tap on the switch or a header. No new dependency.

## Testing Strategy

- **State:** 1 and 2 at their edges (a word across two fields, a blank text, ß, Turkish i); 4 with
  the filter; 6 to 8 over a series of builds and returns to the front; 10 and 11 with umlauts,
  digits, a Japanese artist, no artist, no title; property: the same songs in every order, each
  once.
- **Compose:** opening, typing and closing the search; the text after a song and after a rebuild;
  the fold; tap and drag on the bar; the bar in a low window. In native graphics mode: the top bar,
  the switch and the headers are whole in both languages at 412 dp.
- **On the phone:** typing and dragging over the owner's 730 songs.

## Boundaries

- **Always:** every song is in the list exactly once, whatever the order.
- **Ask first:** sorting by another field; grouping by artist or album; searching the lyrics.
- **Never:** send what is typed anywhere, or store it.

## Success Criteria

1. The tests pass; `scripts/check.sh task` is green.
2. On the Pixel 6 the owner finds a song they name in a few seconds, by search and by A–Z.
3. Typing and dragging over all songs show no stutter the owner notices.
4. Finished weeks are folded when the list is opened, and none folds while it is looked at.
