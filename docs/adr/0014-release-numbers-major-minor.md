# ADR 0014: Release numbers with a major and a minor part

- Status: accepted
- Date: 2026-12-29
- Decided by: owner (the scheme, principle *Release numbering*); the points marked *Claude's choice* below
  were Claude's proposals, which he confirmed on 2026-12-29
- Amends: ADR 0005 (release tags follow the plain integer version), ADR 0006 (`versionCode` is the release
  number plus one), ADR 0013 (the tag `v<n>`, the title `Release v<n>: <catcher>`, the notes file
  `tasks/release-<n>-notes.md`)

## Context

Releases were counted 1, 2, 3 …: ten releases in 26 days, and a release that changed nothing for an
installed app counted like one with a new feature (principle *Release numbering*, as changed on 2026-12-29).

## Decision

Owner, 2026-12-29:

- A release number is `<major>.<minor>`, two numbers and no third, without leading zeros. A major release
  is one with a catcher worth announcing; a minor one is everything between two of them. The owner says
  which it is when the catcher is settled. Not SemVer: the number promises nothing about compatibility.
- The count goes on and never starts again: release 10 is 10.0, the next is 11.0 or 10.1. Before the
  first release the version is `0.0`.
- The tag is `v<major>.<minor>`, the title on GitHub `Release <major>.<minor>: <catcher>`.
- Where a tool asks for three parts, `.0` is appended. A number a system needs to count upwards is a
  counter of its own.

## How it is built

- *Claude's choice:* `versionCode` is `major * 1000 + minor` for every release after 10.0, with a minor
  number of at most 999: 10.1 is 10001, 11.0 is 11000, 12.34 is 12034. The published releases keep their
  codes (release n has n + 1, so 10.0 keeps 11). Android only needs the codes to grow, and they do.
- *Claude's choice:* Cargo's package version is `<major>.<minor>.0`.
- Old tags, releases, notes files and plans keep their names. New ones are
  `tasks/release-<major>.<minor>-notes.md` and `tasks/plan-release-<major>.<minor>.md`.
- The same examples are tested wherever the code is computed: Gradle, `scripts/release.py`, the news
  window and `VersionTest`.

## Confirmed by the owner (2026-12-29)

- The title follows the principle of 2026-12-29 and is `Release 10.1: <catcher>`, without the "v" that he
  had confirmed for titles on 2026-12-15.
- The two points marked *Claude's choice* above.
- Minor releases are not announced in the Telegram channel, only major ones; Taaada's workflow decides
  that by the tag.

## Consequences

- Open: how Obtainium orders `v10`, `v10.1` and `v11.0`, and which release GitHub shows as the latest, is
  read on the web before the first tag with a dot (`tasks/todo.md`).

## Amended on 2026-12-30

Releases 10 and 11 were published as `v10` and `v11`, with the titles `Release v10: …` and `Release v11: …`
and the version codes 11 and 12. They keep them. The new scheme starts with 12.0 (owner, 2026-12-30: "from
12 on the new scheme holds"). So, in place of what stands above:

- `versionCode` is the major number plus one up to release 11.0 and `major * 1000 + minor` from 12.0 (12000)
  on. No release before 12 has a minor number: 10.1 and 11.1 are no release numbers.
- The first tag with a dot is `v12.0`. News strings and notes files of releases up to 11 keep their names.
