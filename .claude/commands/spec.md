---
description: Start spec-driven development — write a structured specification before writing code
disable-model-invocation: true
---

Invoke the spec-driven-development skill.

First read `CAPABILITY-MAP.md` and the module's `SPEC-<module id>.md`: they decide which flow applies. A large feature starts with the interview-me skill and `docs/intent/<feature>.md` from `docs/intent/0000-template.md`, confirmed by the owner before the spec.

**New spec** (a new module): Begin by understanding what the user wants to build. Ask clarifying questions about:
1. The objective and target users
2. Core features and acceptance criteria
3. Tech stack preferences and constraints
4. Known boundaries (what to always do, ask first about, and never do)

Then generate a structured spec covering all six core areas: objective, commands, project structure, code style, testing strategy, and boundaries.

If the request bundles several independently testable capabilities, first propose a capability map (module ids, dependency direction, build order) per the skill's Phase 0 and get it approved, then spec each module in dependency order.

Add the module to `CAPABILITY-MAP.md`, save the spec as `SPEC-<module id>.md` in the project root and confirm with the user before proceeding.

**Delta spec** (the request changes a shipped module): do not overwrite the module's spec — write a delta spec (e.g. SPEC-<change-slug>.md) covering only the change, per the skill's Spec Evolution section, and confirm with the user before proceeding.
