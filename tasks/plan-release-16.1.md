# Plan: release 16.1

## The Wrap-Up is announced a week before (`SPEC-wrap-up.md`, rule 13)

Asked for by the owner on 2027-01-02: "Die Info zum Wrap-Up sollte maximal eine Woche vorher kommen".

- [x] **app-shell-370**: no card in the log before 14 June; the news of release 15.0 no longer sends anybody to it. Accept: 13 June nothing, 14 June the card, 5 July still, 6 July nothing; eleven languages.
- [ ] With the release: the README ("The log has an interim result until then") and, if it is worth a point, "What is new".
- [ ] Step 1 of the spec was **not tried on a phone**: it needs the clock on 13 and 14 June, and the clock of the shared test phone must not be moved (2027-01-02). `WrapSpanTest` and `WrapUpControllerTest` hold both days.

## Why songs are queued again (`SPEC-why-again.md`)

Confirmed by the owner on 2027-01-01 ("Beides bauen"). Built in a cloud container without the Android SDK: CI is the check. Order: the spec, the tests seen red, the code. The update sheet plans its part on a branch of its own (app-shell-340 to 344) and joins its part here when it is merged.

- [x] **library-101**: songs the job can do nothing for stay out of the queue (rules 1, 2). Accept: a second run over them counts nothing; each way back of the table brings them back.
- [x] **library-102**: the run says why its songs are in it (rules 3, 5). Accept: one reason per song, read once per stretch; a failed read stops nothing.
- [x] **app-shell-350**: the reasons on the card, in its view and in the notification, in eleven languages (rule 4). Accept: nothing is cut in any language, with large letters too.
- [x] On the phone: the two steps of the spec; the steps in full are in PR 60. Done on 2027-01-02 on the Pixel 6.
- [x] **library-103**: the notification makes up for a value it held back (`SPEC-status.md`, review fix F13; found in the phone test of 2027-01-02). Accept: the last value inside a second is posted when the second is over; nothing is posted after the run.

| Risk | What is done about it |
|---|---|
| A song that is kept out never comes back | the table of the ways back, with tests; other work queues it as before |
| A translation reads oddly | nobody who grew up with the nine younger languages has read them; corrections come as issues |
