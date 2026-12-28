# Spike speed: can the timing of lyrics be much faster at the same quality?

Asked by the owner on 2026-11-29 and again for release 10; the way chosen on 2026-12-28: all three
steps below, tested first, and only what stays as exact is built. **The accuracy test has run
(2026-12-28, *Results*). The cross-check of other songs' texts has run too: wrong texts pass the app's
guards with every way tried there, the app's own included. Open: the phone test.**

## Where the time goes (a song of 4 minutes, Pixel 6, in the foreground service)

| Part | Time | From |
|---|---|---|
| Demucs, 41 windows of 10.2 s | 7.0 min | projected from `../fgs-speed/RESULTS.md` |
| MMS, 2 x 24 pieces of 5.9 s | 4.7 min | the same |
| Decoding, STFT, resampling, CTC | a few seconds | measured in the cloud on 2026-12-28 (four Xeon cores, the networks replaced by stubs, a made-up song): 0.3 + 1.5 + 0.3 + 0.4 s; the phone's service is about 2.4 times slower, going by `../tempo/RESULTS.md` |

So only the networks are worth work.

## What is tested

1. **A smaller separator, HTD_16k** (<https://huggingface.co/KTibow/HTD_16k>, read 2026-12-28: MIT, 26 MB,
   a cut-down HTDemucs, 23 % of its arithmetic, vocals 9.00 dB against 9.22, no overlap between
   chunks). One author, uploaded in December 2026. The page has no figure for a phone's processor.
   Beside it, in case it is not good enough: htdemucs with 10 % overlap instead of 25 % (`overlap10`).
2. **The cores.** The service has CPUs 0 to 5 on the Pixel 6, four slow and two faster ones, and four
   threads that share the work evenly. Tried: smaller blocks (`session.dynamic_block_base`), a thread
   per core, the faster cores alone.
3. **Leaving out pieces nobody sings in:** pass A does not run MMS on a piece whose vocals are 30, 40
   or 50 dB below the song's loudest piece.

## When a way counts as "as exact" (set before the test)

Over the alignment spike's songs without Run This Town, against `demucs` (the app's way):

- lines within 1 s: at most 1 point fewer; lines more than 3 s off: at most 1 point more;
- the four hard electronic songs alone: at most 3 points for each (144 lines, one line is 0.7);
- no song falls below the guards (0.4 agreement, 0.05 confidence), and another song's text stays
  below 0.4 wherever it does with `demucs`.

## How to run it

In the toolbox, in the checkout that has `spikes/alignment-quality/work/`:

```sh
toolbox run -c tiggidy bash -c 'source scripts/env.sh; spikes/speed/accuracy.sh'  # work/accuracy.md
toolbox run -c tiggidy bash -c 'source scripts/env.sh; spikes/speed/phone.sh'     # work/phone-<model>.md
```

`accuracy.sh` goes on where it was stopped. `phone.sh` wants a cool phone on the cable, its screen off and
the app not working; it installs nothing and removes its files. It uses `taskset` to stay on the
service's cores; it is not an app, so the figures say which setting is faster, not exactly how
fast the app will be.

## Checked without the models (2026-12-28, in the cloud)

- With small stand-in networks `accuracy` gives, for `demucs`, the same times to the millisecond as the
  app's path (`core/examples/evaluate_lyrics.rs`) on two made-up songs.
- HTD_16k's STFT: its inverse gives a low sound back (< 0.001), and a steady wave has the height of
  `torch.stft` without scaling. The padding (reflect) is `torch.stft`'s default; the page does not name it.
- `phone.sh` ran against a stand-in for `adb`; the program type-checks for arm64 Android. Not linked for it,
  not run on a phone.

## Results

### Accuracy, 2026-12-28, on the owner's computer

All 12 songs and all 12 ways (`work/accuracy.md`). The timing limits are over the 11 songs without
Run This Town (602 lines) and the four hard electronic songs alone (144 lines):

| Way | within 1 s | more than 3 s off | electronic: within 1 s | electronic: more than 3 s off | highest agreement with another song's text | separation, s per minute of song |
|---|---|---|---|---|---|---|
| demucs (the app's way) | 86.9 % | 7.5 % | 84.0 % | 13.2 % | 0.37 | 18.9 |
| overlap10 | 87.9 % | 6.6 % | 86.8 % | 11.1 % | 0.37 | 16.2 |
| htd | 88.4 % | 5.6 % | 85.4 % | 11.1 % | 0.43 | 4.9 |
| htd-skip40 | 89.7 % | 3.8 % | 90.3 % | 5.6 % | 0.43 | 4.9 |

- **Line times:** every way met both limits, over the 11 songs and over the electronic ones.
- **Guards, own text:** no way let a song fall below 0.4 agreement or 0.05 confidence.
- **Guards, another song's text:** this is the only limit any way missed.
  - `overlap10` met it. It is the only tested way that met every limit set before the test (but see the
    cross-check below).
  - `htd`, also with each of the three skips, missed it by one song: Tilidin with the next song's text
    reaches 0.435, against 0.239 with `demucs`.
  - `demucs` with pieces left out (30, 40 and 50 dB) missed it by one song, Willst du (0.48), and so
    did `overlap10` with pieces left out (0.52).

### Cross-check: the texts of all other songs

The test above tries one other song's text per song, the next one. After seeing that result we
decided on an additional look: every song against the texts of all 11 others (132 pairs), for
`demucs`, `overlap10`, `htd` and `htd-skip40`, with agreement and confidence, since the app writes
only when both floors are reached. It was not set before the test, and it changes no limit above.

```sh
toolbox run -c tiggidy bash -c 'source scripts/env.sh; spikes/speed/wrong_texts.sh'  # work/wrong-texts.md
```

Run on 2026-12-28 on the owner's computer (`work/wrong-texts.md`):

| Way | pairs | pass both limits (written wrongly) | highest agreement | below 0.4 with `demucs`, not with this way |
|---|---|---|---|---|
| demucs (the app's way) | 132 | 9 | 0.571 | - |
| overlap10 | 132 | 8 | 0.686 | 4 |
| htd | 132 | 10 | 0.662 | 6 |
| htd-skip40 | 132 | 6 | 0.662 | 4 |

- Every pair at or over 0.4 agreement also passes the confidence limit: that limit stopped none of them.
- The app's own way lets wrong texts through about as often as the others. On these 12 songs the ways
  cannot be told apart by it. The first test's single wrong text per song could not show this.
- Taken pair by pair, the limit set before the test (another song's text stays below 0.4 wherever it
  does with `demucs`) is missed by `overlap10`, `htd` and `htd-skip40` alike.
- By the limits as set and measured before, `htd` still did not pass. Whether to build it is the
  owner's decision, not taken yet.

Limits of this evidence: 12 songs. The texts were whole texts of other songs, while the app fetches a
text by the song's name, so how often it meets a wrong text was not measured.

Open: whether the app's guard should be stricter. That is its own piece of work; no new limit is
proposed here.

### Phone

`phone.sh` has not run.
