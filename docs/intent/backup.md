# Intent: back up and restore

**Confirmed by the owner on 2026-12-28** with the choice "So bauen" on the drawing (`docs/drawings/release12/backup.png`). There was
no interview: this is Claude's proposal for an idea the owner took from Mornye ("2 bis 4 vormerken", "für v12"). On the same day he
added the AcoustID key as a choice: "Und Möglichkeit mit B, dann wird aber ein Schlüssel gefordert". Spec: `SPEC-backup.md`.

- **Outcome:** what the owner decided in the app survives a new phone: the settings, what is left out, and what was said about songs.
- **User:** as before; someone who copies the music to a new phone as usual and does not want to decide everything twice.
- **First version:** one file, saved and opened by hand through Android's file picker. Before anything is taken over the app shows
  what will happen, and afterwards it can be undone.
- **Not in the file:** the music with its covers and lyrics, the undo data, the log, the models. The AcoustID key only when the
  owner turns that on; then the whole file is encrypted with a password.
- **Afterwards:** nothing planned. Not asked for: a backup by itself every week, a backup in a cloud.
- **Distribution:** release 12, after releases 10 and 11.
- **Success:** a backup of the Pixel 9 Pro XL, opened on the Pixel 6 with the same music in other folders, brings the settings and
  the left-out folders, finds the songs, and not one music file has changed.
- **Out of scope:** copying music; Android's own backup, which stays off (`data_extraction_rules.xml`): it would carry the database,
  whose rows name songs by numbers that mean other songs on another phone.
- **Open:** nothing; the rest is settled in the spec.
