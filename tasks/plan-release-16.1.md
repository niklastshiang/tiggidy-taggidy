# Plan: Release 16.1

## Why songs are queued again (`SPEC-why-again.md`)

Confirmed by the owner on 2027-01-01 ("Beides bauen"). Built in a cloud container without the Android SDK: CI is the check. Order: the spec, the tests seen red, the code. The update sheet plans its part on a branch of its own (app-shell-340 to 344); the thread that brings the branches together joins the files.

- [x] **library-101**: songs the job can do nothing for stay out of the queue (rules 1, 2). Accept: a second run over them counts nothing; each way back of the table brings them back.
- [x] **library-102**: the run says why its songs are in it (rules 3, 5). Accept: one reason per song, read once per stretch; a failed read stops nothing.
- [x] **app-shell-350**: the reasons on the card, in its view and in the notification, in eleven languages (rule 4). Accept: nothing is cut in any language, with large letters too.
- [ ] On the phone: the two steps of the spec.

| Risk | What is done about it |
|---|---|
| A song that is kept out never comes back | the table of the ways back, with tests; other work queues it as before |
| A translation reads oddly | nobody who grew up with the nine younger languages has read them; corrections come as issues |
