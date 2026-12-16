# Current state — read this first, update it often

This file is how a new session continues exactly where the last one stopped.
Update it when you start a task, after each meaningful step, and before you end.

## Now
- **Task:** Phase 0 — screenshot tests (Roborazzi) for key screens
- **Status:** in progress (session 2, started 08:47 UTC). If this is still here after 12:00 UTC, the session stopped: restart the task. A session starting before that should skip this item and take the next one (app icon and splash).
- **Branch with unfinished work:** wip/screenshot-tests (once pushed)
- **Files being changed:** —
- **Next step:** add Roborazzi + Robolectric, write tests for Home, Health, Assistant, Profile, Settings
- **Last updated:** 2026-12-16 (session 2)

## How to resume
1. If "Status" says *in progress* and "Branch with unfinished work" names a `wip/...`
   branch, fetch it, check what is done against "Next step", finish the task,
   then merge it into `main` (build + tests must pass) and delete the wip branch.
2. If it is *in progress* but there is no wip branch, the last session ended before
   pushing; start that task again from the beginning.
3. Otherwise take the next unticked item in `docs/BACKLOG.md`.

## Owner actions waiting
- Done: `app/google-services.json` (project chat-box-d33c0) now has the Android
  OAuth client (SHA-1 matches `app/debug.keystore`) and the web client, so
  `default_web_client_id` is generated. Email and Google sign-in are switched on.
  No owner action is waiting.
