# Implementation Plan: release 12

Begun on 2026-12-28 on top of release 10's branch (#13). Nothing of it goes to `main` before releases 10 and 11. The other parts of release 12 have branches
and sections of their own.

## Back up and restore (`SPEC-backup.md`, drawing `docs/drawings/release12/backup.png`)

- [x] **library-89**: the file: contents, checksum, password, other formats (rules 1 to 8).
- [x] **library-90**: finding songs again, the waiting ones, database version 26 (rules 9 and 10).
- [x] **library-91**: restoring, open folders, undo (rules 11 to 15).
- [x] **app-shell-162**: the tile, the page, the preview (rules 12, 16, 17).
- [x] **app-shell-163**: the first start with a backup (rule 18), the emulator's walk through the setup.

Built in a cloud container without the Android SDK: CI is the check, nothing of it has been on a phone. The phone steps are in the spec.
