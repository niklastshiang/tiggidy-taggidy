# quality-2: can the audio alone tell fake quality from real quality

Findings: `RESULTS.md`. The owner's music is only read. Work files, fakes and per-song values live under
`~/.cache/tiggidy-spike-quality/` (not in git, not in `/tmp`); the scripts never print a title or a path.

Needs `ffmpeg` and `ffprobe` (with libmp3lame) on the PATH and a venv with `numpy`:

```
python3 -m venv ~/.cache/tiggidy-spike-quality/venv
~/.cache/tiggidy-spike-quality/venv/bin/pip install numpy scipy soundfile
cd spikes/quality && export PYTHONPATH=. ; PY=~/.cache/tiggidy-spike-quality/venv/bin/python
$PY corpus.py                      # probe ~/Musik, pick up to 300 per kind (seed 20261211) -> corpus.json
$PY fakes.py                       # 150 + 100 sources -> mp3 128/192 -> flac; mp3 128 -> mp3 320 / aac 256
ONLY_LZ=1 $PY fakes.py             # 60 sources through an MP3 at 192 instead of 128 (lossy kind)
$PY measure.py all 10              # cutoffs of both estimators -> all.jsonl (10 worker processes)
ONLY_GROUP=fake_lossy192 $PY measure.py all 10
$PY analyze.py                     # rates, best rule sets, flagged real files (described, not named)
$PY damage.py                      # ffmpeg error counts over the whole library -> damage.json
$PY measure.py timing 1 40         # serial timing of the steps over 40 real files
```

Files: `common.py` (probe, windows, decoding), `estimators.py` (the spectrum, estimator (a), the port of
Mornye's `estimate_spectral_cutoff`), `rea.py` (recomputes (a) only after a change to it).
