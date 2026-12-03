# Drawings of the screens (app-shell-7)

The source of the six screens the owner approved on 2026-12-02, copied from the private design
canvas (https://claude.ai/artifact/FSBoy6ZTysr7Xzz5Vgvhww). They are the reference for the Compose
screens (SPEC-app-shell, success criterion 7): layout, sizes in dp (the files use CSS px at
412 × 915), colours, texts.

| File | Screen |
|------|--------|
| `Setup.dc.html` | A setup step; the seven steps' texts are in the script at the end |
| `Scan.dc.html` | The first scan |
| `Main.dc.html` | The list, existing songs folded, with the progress card |
| `ListUnfolded.dc.html` | The list with notices, the filter on, existing songs unfolded |
| `Song.dc.html` | A song; `lyrics` and `quality` in the script switch its states |
| `Settings.dc.html` | The settings |

Each file holds both palettes (`pal(d)` in its script: light and dark). The files only render on
the canvas; here they are read as text. The song titles are sample data, the lyric lines
placeholders, the covers plain tiles. Every text is a first wording.

## The louder look (`expressive/`)

Five screens for `SPEC-expressive-look.md`, copied from the private design canvas
(https://claude.ai/artifact/FvNWhmGhNyxzqez3kDRrXv) on 2026-12-03: `ListQuiet.dc.html` and
`ListLoud.dc.html` (the owner chose the loud top), `Song.dc.html` (colours from the cover),
`SongNoCover.dc.html`, `Settings.dc.html`. The owner approved the first four on 2026-12-03 and the
settings' drawing with the spec on the same day. Motion is not drawn; it is in the spec.
