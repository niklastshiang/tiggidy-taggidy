---
description: Break work into small verifiable tasks with acceptance criteria and dependency ordering
disable-model-invocation: true
---

Invoke the planning-and-task-breakdown skill.

Read the approved spec (`SPEC-<module id>.md` or `SPEC-<change>.md`) and the relevant codebase sections. Then:

1. Enter plan mode — read only, no code changes
2. Identify the dependency graph between components
3. Slice work vertically (one complete path per task, not horizontal layers)
4. Write tasks with acceptance criteria and verification steps
5. Add checkpoints between phases
6. Present the plan for human review

Save plan and tasks to the plan of the release, `tasks/plan-release-<major>.<minor>.md`; what belongs to no release goes to `tasks/todo.md`. A task is named by its module and the next free number within it (`<module>-3`), a checkpoint by its module.

Add to a plan that exists; never overwrite open tasks.
