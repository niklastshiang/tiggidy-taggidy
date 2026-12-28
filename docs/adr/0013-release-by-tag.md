# ADR 0013: A version tag builds the release on GitHub

- Status: accepted
- Date: 2026-12-28
- Decided by: owner (the release by tag, with the signing key as a secret at GitHub); the points marked
  *Claude's choice* below were not put to him one by one
- Amends: ADR 0006 (the signing key lay only on the owner's computer, with a backup; it now also lies at GitHub)

## Context

Until release 7 the release APK was built and signed on the owner's Linux computer, attached by hand and
published by hand, so a release needed that computer. ADR 0006 foresaw the step: "CI gets the key only as a
GitHub secret when the release workflow is built."

Facts read on 2026-12-28:

- An environment's secrets reach only jobs that name the environment, and with required reviewers only after
  one of them approved. Required reviewers and rules for branches and tags are available for public repositories
  on every plan.
- Events caused by a workflow's `GITHUB_TOKEN` start no other workflow (except `workflow_dispatch` and
  `repository_dispatch`). A release published by a workflow would therefore not start `announce.yml`.
- `mornyeapp/Mornye` releases by tag. Its licence is LGPL-3.0; the idea was taken, no code was copied.

## Options

- **By tag, the key as a secret at GitHub** (chosen): no computer of the owner's is needed; whoever gets past
  the environment's rules can sign as the app, for good, because Android accepts updates only with this key.
- **As before:** the key stays with the owner; every release needs his Linux computer.

## Decision

Owner, 2026-12-28, to the proposal "GitHub baut und signiert die APK, und du gibst sie nur noch frei … Dafür müsste
dein Signaturschlüssel als Secret bei GitHub liegen": "jap, 1-3".

`.github/workflows/release.yml` starts on a tag `v<n>`:

1. **check**: the tag, `tiggidy.version`, the tag's message (`Release v<n>: <catcher>`, the release's title) and
   `tasks/release-<n>-notes.md` fit; the commit is on `main` and its checks there are green.
2. **build**: the unsigned APK, without caches of other runs. Gradle, its plugins and the build scripts of every
   dependency run here, so this job has no access to the signing key (*Claude's choice*).
3. **sign**: in the environment `release`, after the owner's approval. It only signs with `apksigner` (scheme v3
   alone, as before), compares the certificate with ADR 0006, the number and the architecture, and makes a
   **draft** release.
4. The owner tries the draft's APK on the phone and presses "Publish release". Because a person publishes, `announce.yml`
   runs as before (*Claude's choice*: two clicks, one before the key is used and one after the look on the phone).

The secrets: `SIGNING_KEYSTORE` and `SIGNING_PASSWORD` in the environment `release`; `ACOUSTID_CLIENT` in the
repository, because the build needs it and every published APK contains it anyway. `scripts/release_setup.py` makes the
environment and sets the three from the owner's files, without printing them; the owner runs it himself.

## Consequences

- The backup of the key stays the owner's task: a secret at GitHub can be used but not read back.
- No pull request and no other workflow reaches the key: the environment takes only tags `v*` and waits for the
  owner. What is left is the approval itself. A tag carries its own copy of the workflow, so someone with write
  access could push a tag whose workflow does something else with the key. Before approving: the tag is one the owner
  asked for, and "check" and "build" are green in that run.
- A draft that fails on the phone is deleted together with its tag; the fix goes to `main` and the tag is set again.
  A release that was published is never replaced: the workflow refuses, and a fix is the next number.
- A pull request that changes the workflow or `scripts/release.py` runs the build and signs with a throwaway key, and
  sees the owner's certificate refused. The approval, the owner's key and the draft are first seen with the first real tag.
- Building and signing on the owner's computer still works, should GitHub be unavailable.

## Sources

Read on 2026-12-28.

- Environments: <https://docs.github.com/en/actions/reference/workflows-and-actions/deployments-and-environments>
- REST, environments: <https://docs.github.com/en/rest/deployments/environments>
- REST, their rules for branches and tags: <https://docs.github.com/en/rest/deployments/branch-policies>
- `GITHUB_TOKEN`: <https://docs.github.com/en/actions/concepts/security/github_token>
- Mornye's workflow and licence: <https://github.com/mornyeapp/Mornye>
