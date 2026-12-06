# Intent: cover

Confirmed by the owner on 2026-12-05 ("passt für mich" to the restate of the interview, "Datei
bestätigt" to this file). The spec is `SPEC-cover.md`, after the evaluation of the cover
sources (below, "Open"). Written from the owner's answers of that day: eight questions, asked
one at a time while the phone steps of release 2 ran.

- **Outcome:** the module `cover` deals with the whole cover topic, and fills the basic tags on
  the way: without a tap, in the background, as the lyrics are today. Owner: "Ich will, dass in
  dem Modul das gesamte Cover-Thema abgearbeitet wird."
- **User:** the owner of the phone and their downloads. In the list, "cover" is the most common
  gap today ("häufigste Lücke: Cover", seen on the Pixel 6 on 2026-12-05).
- **First version:**
  - **Missing or worse:** a song without a cover gets one; a song whose cover is smaller or not
    square gets the new one when it is better (owner: "Beides"; "Wenn die Qualität besser ist
    als die vorhandene, ersetzen"). Better: a longer shorter side; square beats not square.
    The intent of 2026-11-28 already allowed this: "The cover is the one thing it may replace."
  - **One album, one cover:** the songs of one album get the same cover; when one of them
    already has a good cover, the others take it from that song, without the network.
  - **Wrong covers:** a cover from another release than the song's (a sampler's instead of the
    album's) is recognised, and the right one is offered. Changed by the owner on 2026-12-06 in the spec
    (SPEC-cover decision 3b): the right one replaces it by itself, with an undo step.
  - **Too large:** a very large embedded cover (several thousand pixels, several MB) is made
    smaller, to about 1200 px and under about 1 MB; the picture stays the same (owner: "Und
    ggf auch verkleinern"). The evaluation of 2026-11-28 found that large pictures cause
    trouble in some players.
  - **Which release:** first the album the tags already name; without one, the first regular
    album release, not a sampler. The app chooses by this rule by itself (owner: "die
    Erstwahl von dir fällt auf die genannte Regel").
  - **Choosing by hand:** in the song view, a swipe left or right on the cover goes through the
    candidates, the cover the song had before the app among them (owner: "b, dass man nach
    links oder rechts wischen kann, um auszuwählen"; "Ja, genau so"). The candidates are
    loaded when the owner swipes, not ahead for every song. Every choice is a write with an
    undo step (SPEC-undo), so "Take back change" and "Take back the last run" hold for covers
    and tags too.
  - **Size of what is fetched:** the Cover Art Archive's 1200 px version (a few hundred kB),
    embedded as it comes; mobile data allowed, as for the lyrics.
  - **Basic tags:** title, artist, album, year and track number are filled, but only where the
    field is empty (owner: "jetzt auch schon"; "nur leere füllen für diese Version").
  - **Recognising the song:** a text search on MusicBrainz from the tags or the file name;
    with an AcoustID key the owner enters in the settings, also by fingerprint (Chromaprint).
    The key is optional, in the settings only, not a setup step (owner: "So machen, freiwillig
    in den Einstellungen"). From 2027-01-01 AcoustID needs a key of each user's own
    (evaluation, 2026-11-28; to be checked again on the web before the spec).
- **Afterwards:** rules for changing or correcting tags that are already there, typing errors
  included (owner: "Später arbeiten wir Regeln aus, so was zu ersetzen oder zu korrigieren").
- **Distribution:** release 3, as releases 1 and 2 (GitHub Releases, Obtainium).
- **Success:** after a run over the owner's music, clearly fewer songs miss a cover, no song
  has a wrong one, the songs of an album share one, and every change can be taken back byte for
  byte. Checked on the Pixel 6 and, before the release, over the owner's local music outside
  the phone (CLAUDE.md, "Files from elsewhere").
- **Out of scope:** changing or correcting tags that are filled (later, with rules of their
  own); upscaling small covers with a model (it would be a quality the file does not have, the
  thing the app warns about in audio); `cover.jpg` or `folder.jpg` files in folders (players on
  Android read the embedded cover); subgenre, mood and BPM (modules of their own); an AcoustID
  key shipped with the app (from 2027 it would be of no use); the key as a setup step.
- **Open:**
  - ~~The sources~~: decided by the owner on 2026-12-05 after the evaluation
    (`docs/cover-sources.md`): the Cover Art Archive is the only source the app fetches from
    by itself. Every store and streaming service read forbids keeping or embedding its covers
    or allows them only to promote its store; fanart.tv waits until its terms are read in
    full. Two ways by hand join the candidates of the swipe (owner: "ja, genau so. Und dass man
    selbst ein Cover aus ner Datei nimmt"): a button that opens COV
    (covers.musichoarders.xyz) in the browser, whose rules allow that and forbid fetching from
    it automatically; and a picture the owner picks from a file on the phone.
  - For the spec: how a wrong cover is recognised (the release found against the cover's
    picture, or against the album tag alone); what "very large" is in numbers; how the
    songs of one album are found (album and album artist tags, or the MusicBrainz release).
