# Delta spec: Wrap-Up

Status: confirmed by the owner on 2026-12-31 with the second drawing ("So bauen, mit Zwischenstand"; "Bei BPM den Median, nicht schnitt"). Intent:
`docs/intent/wrap-up.md`. Drawings: `docs/drawings/release15/`. Everything marked *Claude's choice* is for his eyes. Release 15. Changes `library` (a count of its
own) and `app-shell` (the pages, the ways in). Nothing here asks a service or writes into a music file.

## The span

1. A Wrap-Up belongs to a **21 June** and covers the year before it: from 21 June to 20 June, by the phone's calendar and time zone. From that day to 5 July it is
   finished and offered. In the week before it, from 14 June, it is offered as an **interim result**, up to now (rule 13). The first one says "since December 2026", because it begins with the first thing it knows.
2. **New songs** are those that came to the phone in the span and were not there when the app was set up (`Origin.NEW`). Artists, hours, genres, tempo and decades are theirs.
   What a song says is what the index holds today: a song that is gone is not counted.

## The count of improvements

3. An improvement is one kind of thing the app changed in one write: lyrics (in the file, the `.lrc` or both: one), cover, genre and mood, the names and numbers
   (title, artist, album, album artist, year, track, disc, explicit), BPM, loudness. What the owner accepts, chooses or types in the app counts too: the app wrote it.
   The table `wrap_counts` holds a number per day and kind, and nothing about which song. It is raised in the transaction that writes the undo step.
4. **What lowers it:** only an undo that went through; the numbers go from the day of the write. "Delete undo data", a song that leaves the phone, a file changed outside and the
   sweep delete undo steps and leave the count, which is why the count exists.
5. **What was there before release 15:** version 29 of the database notes the newest undo step there is. In the background of the next start the steps up to it are counted once, newest
   first, in batches; each batch moves the note down in its own transaction, so a killed process neither forgets nor repeats a step. A step that is undone before its turn is not
   counted and not subtracted. A step from before release 8 has no record of what it changed and counts as nothing. If the owner deletes the undo data in those first seconds, what was not counted is lost.

   | Who touches a step | Counted already | Not yet counted |
   | --- | --- | --- |
   | a write (job, service, the owner's change) | raised with the step | cannot be: new steps lie above the note |
   | the `.lrc` written after the tags | raised by what it adds | cannot be |
   | an undo that went through | lowered, not below 0 | nothing |
   | an undo that failed or was refused | nothing | nothing |
   | sweep, "Delete undo data", changed outside | nothing | lost |

6. **Complete songs:** each time the list is built, `wrap_share` keeps how many songs meet the bar and how many there are, one row per day, the last build wins. An empty list
   is not kept: it may only mean that the songs cannot be read. The page compares the first and the last day of the span and is silent when there is one day only.

## The pages

7. Up to ten, in this order; a page without enough to say is left out. The first and the last are always there.

   | Page | Says | Needs |
   | --- | --- | --- |
   | Opening | the day, since when | |
   | New songs | how many, by month, the strongest month | 1 new song; the month 2 months with songs |
   | Hours | a clock of 24 hours, the six hours with most songs, the best hour, the longest silence of 2 to 12 hours | 5 new songs in 3 different hours |
   | Headliners | the five artists with most new songs | 2 artists, the first with 2 songs |
   | Sound | the five genres with most songs (the first genre of a file), the two commonest moods, a genre that is new | 5 songs with a genre |
   | Pulse | the **median** BPM, its spread, the fastest and the calmest song | 5 songs with a BPM |
   | Decades | songs per decade (the last seven; the title counts them all), the oldest, the share of this decade | 5 songs with a year, 2 decades |
   | Studio | improvements by kind, complete songs then and now | 1 improvement |
   | On tour | the app's releases in the span with their catchers, from the first day the app knows of, the newest seven | 1 release |
   | Finale | a collector's type, the numbers in short, "Share picture" | |

8. **New to your ears** is a genre with 3 new songs or more of which there was no song at all in the first 30 days of the span's songs or before.
9. **The type** has two halves: when songs come (the middle of the six strongest hours, if they hold 40 % or more: night, morning, day, evening; else none of them) and how they sound (the
   commonest group of moods: dreamy, lively, sunny, tender, dark; else "open ears").
10. **Movement:** the gradients drift, numbers count up, bars bounce at the median tempo. A page stays 8 seconds and the next one comes; the last one stays. A finger held on the page stops
    everything, a tap on the right two thirds goes on, on the left third back. With "Remove animations" on nothing moves, no text says that something does, and no page goes by itself; with TalkBack on no page goes by itself, and
    next and previous are actions, and the songs of each month, which only a drawing shows, are said; the single hours and the spread of the tempo are not. The texts have a contrast of 4.5 to 1 or more wherever the gradients drift; share and close are
    48 dp large on every screen. The ground reaches under the camera on every side, the texts stay clear of it. The app in the background, or a release's news over the page, stops the time.
11. The letters grow with the phone's setting up to 1.3 times: a page is one picture and does not scroll (*Claude's choice*).
12. A tap on a release shows its news in the window that is there after an update (`SPEC-whats-new.md`). It changes nothing of what that window remembers beyond what "What is new" does.

## The ways in

13. **Not before 14 June** does the app say that a Wrap-Up is coming (owner, 2027-01-02: "Die Info zum Wrap-Up sollte maximal eine Woche vorher kommen"; release 16.1, before that the
    card was there all year). It counts all year without a word. **The log** has a card at its top from 14 June to 5 July when there is something to show (5 new songs or 5 improvements): before the day "Your Wrap-Up comes on 21 June" with the numbers so far and "See it so far", from the day to 5 July "Your
    Wrap-Up 2027 is here".
14. **Above the songs** a card from 21 June to 5 July, until the pages were opened or "Later" was tapped. "Later" is for this year; the log still has it.
15. **One notification** on 21 June at 10:00, in a channel of its own, quiet. A phone that was off gets it when it is on again, up to 5 July. Not before the setup is finished, not when there is too little to show, not when the pages
    were opened already, never twice in a year, and not in place of a permission the owner did not give. A tap opens the pages; opening them another way takes it away.

    | Who | What happens |
    | --- | --- |
    | the start of the process | the one job is asked for if none waits (`KEEP`), for the next 21 June, 10:00; nothing is shown |
    | the job on the day, or late up to 5 July | the notification, once a year |
    | the job at another time (the clock was moved) | nothing; the next start asks for a new one |
    | the owner opens the pages in the window | seen: no card above the songs, no notification |
    | the owner opens the interim result | nothing is remembered |

16. **Sharing** (owner, 2026-12-31: "Das wrap up sollte auch gut teilbar sein für alle wichtigen Social Media"): every page has a share sign, the last one a button. A sheet shows the page as a picture in two shapes: **story**
    (1080 × 1920, 9:16, 310 pixels without text at the top and the bottom, where the apps lay their signs) and **post** (1080 × 1350, 4:5). The sizes are those of
    [Buffer's list](https://buffer.com/resources/social-media-image-sizes/), read on 2026-12-31. A tap writes the picture as a JPEG into the app's cache, in place of the ones before, and hands it to
    Android's share sheet; one that is not an hour old yet stays, because the app it was shared with before may still read it. The picture is the same from every phone, carries the app's name and nothing that can be tapped. The app itself sends nothing.

17. **Little to say** (owner, 2026-12-31, on the interim result: "Die Verbesserungen aktuell 3 in dem Kreis sehen komisch aus"). Soon after an update every page has only a few songs, and must look finished with them:
    - **Studio:** the number and its word stand together in the ring, the number as large as the ring allows. Up to 12 improvements each one is a piece of the ring of its own, with round ends; from
      13 on a piece is a kind. A single kind is named below without its number, which is in the ring already. Where the ring has no room (a low screen), the number and its word stand without it.
    - **New songs** within one month: a record for each song in place of the wave, up to 40, and no strongest month. Months without a song before or after it do not count: on 1 January
      the songs of December are still one month.
    - **Hours:** songs of one download are no habit, so the page needs three different hours; a silence of more than 12 hours is not named.
    - **Headliners and Sound:** the same number of songs is the same size of circle; the circles stand in the middle of their field.
    - **On tour** with one or two releases: each is as large as a poster.

## Not in scope

What was listened to; past years; the count in the backup; a switch to turn it off (the notification's channel can be).

## Tests

| Rule | Tests |
| --- | --- |
| 1 | `WrapSpanTest` |
| 2 | `WrapUpTest`, `WrapUpReaderTest` (the real index) |
| 3 to 5 | `WrapCountsTest` (over the real undo store), `UndoTakeBackTest`, `QueueDatabaseUpgradeTest`, `TiggidyAppTest` (the start) |
| 6 | `WrapCountsTest`, `ListControllerTest`, `WrapUpTest` |
| 7 to 9 | `WrapUpTest`; the newest seven releases: `WrapUpStoryTest` |
| 10 | `WrapUpClockTest`, `WrapUpStoryTest`, `WrapUpRouteTest` (TalkBack, "Remove animations", background, news over the page), `WrapUpGroundTest` (contrast) |
| 11 | `WrapUpStoryTest`; nothing cut in any language: `WrapUpPicturesTest` |
| 12 | `WrapUpStoryTest`, `NewsControllerTest` |
| 13, 14 | `WrapSpanTest`, `WrapUpControllerTest`, `WrapUpWaysInTest` |
| 15 | `WrapUpWorkerTest`, `WrapUpControllerTest`, `WrapUpRouteTest`, `WrapUpTapTest` (the real activity), `NavigationTest` |
| 16 | `WrapUpShareTest`, `WrapUpPicturesTest` |
| 17 | `WrapUpLittleTest`, `WrapUpTest`, `WrapUpPicturesTest` |

The tests of rules 1 to 16 came after the code; each rule was then broken on purpose to see its test fail (`tasks/plan-release-15.0.md`).

## On the phone, before the release

1. With the date set to 14 June the interim result with the owner's songs, and no card the day before: the numbers agree with the list and the log; the pages run smoothly.
2. The date set to 21 June: the notification and the card come once, "Later" takes the card away.
3. "Share picture" as a story and as a post into two other apps.
4. TalkBack through three pages; "Remove animations" on.
