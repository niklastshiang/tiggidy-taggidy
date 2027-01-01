# Plan: Release 16.0

The part of the Wrap-Up. The updater, the review and the buttons plan theirs on branches of their own (app-shell-300 to 324); the thread that brings the branches together joins the files. It goes onto `main` after 15.0 and only with the owner's yes.

## "Did you know?" in the Wrap-Up (`SPEC-did-you-know.md`)

Confirmed by the owner on 2026-12-31. Built in a cloud container without the Android SDK: CI is the check. Order: the spec, the tests seen red, the code.

- [x] **app-shell-330**: the list of facts with its sources (`docs/wrap-up-facts.md`) and the texts in eleven languages. Accept: each genre two sources; numbers, names and places are the same in every language.
- [x] **app-shell-331**: which fact a page says (rules 3 to 7). Accept: every row of the table of rule 5 at both ends, the misleading names, the tie.
- [x] **app-shell-332**: shown on the three pages and their pictures, 12 seconds (rules 1, 8 to 10). Accept: nothing cut in any language, with large letters, on a small screen, in both shapes of picture.
- [x] **app-shell-333**: a review with the skills `code-review-and-quality` and `accessibility-engineering`.
- [x] On the phone (Pixel 6, 2027-01-01, 3b3040a as a test app beside the real one): the three pages say the fact of their numbers, a page without one has no line; nothing cut with normal and the largest letters and lying on its side, nor in the six pictures to share; 12 seconds with a fact, 8 without, a held finger stops them; no crash.
- [ ] TalkBack on one of them: heading and text are one element in the accessibility tree, but nobody has heard it yet.
- [x] **app-shell-334**: seen there, from release 15: with songs of eight decades or more the page shows the last seven and its title counts only those, while the oldest song below can be from an earlier one. The title counts them all now.
- [x] **app-shell-335**: a backup that is not saved because the app may not read the songs says so, and no longer blames the place (found in the phone test of the updater).

| Risk | What is done about it |
|---|---|
| A fact is wrong | two sources, their differences written down, the text says only what both carry |
| A page gets too full | it is drawn in every language and size; the picture of the page gives way, its numbers do not |
| A translation reads oddly | nobody who grew up with the nine younger languages has read them; corrections come as issues, as for release 11 |
