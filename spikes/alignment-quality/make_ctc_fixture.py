"""Fixture for the Rust CTC alignment (lyrics-1): torchaudio's forced_align + merge_tokens on random emissions.

Writes core/tests/fixtures/ctc_forced_align.txt, a plain-text format the Rust test parses without a JSON crate:

    case <name>
    tokens <label> <label> ...
    frames <T>
    <29 log-probabilities>      (T rows, float32 round-trip text)
    spans <n>
    <start> <end> <score>       (n rows; end exclusive, score = mean probability over the span)
    end

Usage: uv run python make_ctc_fixture.py
"""
from pathlib import Path

import numpy as np
import torch
import torchaudio

HERE = Path(__file__).resolve().parent
OUT = HERE.parent.parent / "core" / "tests" / "fixtures" / "ctc_forced_align.txt"
LABELS = ["-", "a", "i", "e", "n", "o", "u", "t", "s", "r", "m", "k", "l", "d", "g", "h", "y", "b", "p", "w",
          "c", "v", "j", "z", "f", "'", "q", "x", "*"]
IDX = {c: i for i, c in enumerate(LABELS)}

CASES = [  # name, frames, lines
    ("small", 40, ["tea"]),
    ("repeated_letter", 80, ["hello all"]),
    ("several_lines", 150, ["don't stop", "me now", "la la la"]),
]


def tokens_for(lines):
    tokens = [IDX["*"]]
    for line in lines:
        tokens += [IDX[c] for c in line if c != " "]
        tokens.append(IDX["*"])
    return tokens


def emissions(rng, frames):
    """Random scores, log-softmax over 28 labels, a zero '*' column (as run_align.py's emissions()), float32."""
    logits = torch.from_numpy(rng.normal(0.0, 2.0, size=(frames, 28)).astype(np.float32))
    lp = torch.log_softmax(logits, -1)
    return torch.cat([lp, torch.zeros(frames, 1)], 1)


def main():
    rng = np.random.default_rng(20261129)
    out = []
    for name, frames, lines in CASES:
        em = emissions(rng, frames)
        tokens = tokens_for(lines)
        tg = torch.tensor([tokens], dtype=torch.int32)
        ali, sc = torchaudio.functional.forced_align(em[None], tg, blank=0)
        spans = torchaudio.functional.merge_tokens(ali[0], sc[0].exp())
        assert len(spans) == len(tokens)
        out.append(f"case {name}")
        out.append("tokens " + " ".join(map(str, tokens)))
        out.append(f"frames {frames}")
        for row in em.tolist():
            out.append(" ".join(f"{x:.9g}" for x in row))
        out.append(f"spans {len(spans)}")
        for sp in spans:
            out.append(f"{sp.start} {sp.end} {sp.score:.9g}")
        out.append("end")
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(out) + "\n")
    print(f"wrote {OUT} ({OUT.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
