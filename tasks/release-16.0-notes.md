<!-- The GitHub release notes of release 16.0 (2027-01-02).
Title (the catcher chosen by the owner, 2027-01-01): Release 16.0: The last update by hand
The first paragraph was approved by the owner on 2027-01-01 ("absatz passt"); Taaada announces those two and nothing else. -->

Flip one switch, and Tiggidy Taggidy gets its new versions from GitHub by itself: on Wi-Fi, at the charger, and never while you are using it. And your Wrap-Up now has something to teach you about your own genres, tempo and decades.

### New

- **Updates by themselves:** turn on "Install updates by themselves" on the page "About", or on the card that asks once above your songs. The app then looks on GitHub once a day, downloads a new version
  on a network without a data limit while the phone charges, checks it and installs it. It is off until you turn it on, and Android asks for your permission once.
- **Or when you say so:** "Look for updates now" works with the switch off too, and "Install now" shows the size first. Android closes the app to install; open it again afterwards.
- **Checked before Android sees it:** the address, the size, the checksum, the version and the certificate this app is signed with. What fails one of them is not installed.
- **"Did you know?"** on three pages of the Wrap-Up: one of 46 things worth knowing that fits your own genres, tempo or decades. Each has its sources in
  [docs/wrap-up-facts.md](https://github.com/niklastshiang/tiggidy-taggidy/blob/main/docs/wrap-up-facts.md). They are in the app; nothing is looked up.

### Changed

- **Buttons look like what they do:** what the app suggests is filled, two equal choices look equal, and what cannot be brought back is red.
- **The app opens at once:** while it gathers your songs you see its title and the bar at the bottom instead of a white screen.
- **The view behind "Songs in the studio"** opens in one movement and stands still while songs come and go.
- **A backup that fails** because the app may not read your songs now says so, and no longer asks for another place.
- **The Wrap-Up counts every decade** in its title when your new songs come from eight or more.

### Good to know

- For updates, the app asks GitHub only when the switch is on or you tap. GitHub then sees your phone's internet address and the app's name and version, nothing about you or your songs.
- If you use Obtainium, leave the switch off: one of the two is enough.

### Tried

- On a Pixel 6 on 2027-01-01, in parts: a build with the updater that called itself 14.9 replaced itself with release 15.0 without a question, with songs, settings, log and undo data as before; the
  three pages with "Did you know?" and their pictures; the buttons in light, dark and with the largest letters.
- Then the whole on the same phone, as a second app with a debug build: the update from release 15.0 kept settings and songs; the app looked for an update as soon as it had the permission; the view into the
  studio stood still; tapped from a notification while lyrics were timed, the app showed its title within 0.6 seconds (release 15.0: about 0.9, and a white screen before); timing a song took as long as before.
- Not tried on a phone: "Install now" with the app open, the later try after the app was in use and the run of the next day; they need a newer release than this one. Nor TalkBack on "Did you know?" by
  ear, the buttons of AcoustID, and how quickly the app opens with a large collection.

### Known

- "Install now" waits only for the song being written. In a run over many songs Android can end the app in the middle of the next one; that song is put back when you open the app again.
- "Install now" says "Starts as soon as there is internet" while it waits for a download the app has begun by itself.
- No native speaker has read the new texts in the nine languages other than English and German.
- What the notes of releases 12.0 to 15.0 name as known still holds.

Updating keeps your settings, your songs' state and the models. The APK is signed with the same key as
the releases before (certificate SHA-256
`af2d151e42c67ecec6552d180ed76ff1bd22053fc03fd2343fb2ffc92dccdfd4`).
