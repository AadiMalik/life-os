# Current state — read this first, update it often

This file is how a new session continues exactly where the last one stopped.
Update it when you start a task, after each meaningful step, and before you end.

## Now
- **Task:** none in progress
- **Status:** idle — start the next unticked item in `docs/BACKLOG.md`
- **Branch with unfinished work:** none
- **Files being changed:** —
- **Next step:** —
- **Last updated:** 2026-12-16 (session 1)

## How to resume
1. If "Status" says *in progress* and "Branch with unfinished work" names a `wip/...`
   branch, fetch it, check what is done against "Next step", finish the task,
   then merge it into `main` (build + tests must pass) and delete the wip branch.
2. If it is *in progress* but there is no wip branch, the last session ended before
   pushing; start that task again from the beginning.
3. Otherwise take the next unticked item in `docs/BACKLOG.md`.

## Owner actions waiting
- Add `app/google-services.json` (see `docs/SETUP-FIREBASE.md`) to switch on
  email and Google sign-in.
