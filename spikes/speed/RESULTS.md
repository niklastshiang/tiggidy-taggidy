# Spike speed: can the timing of lyrics be much faster at the same quality?

Asked by the owner on 2026-11-29 and again for release 10; the way chosen on 2026-12-28: all three
steps below, tested first, and only what stays as exact is built. **Open: neither test has run yet.**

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

None yet.
