# Working on Life OS

Life OS is a free, offline-first Android app for daily life, health, documents,
chat and an offline AI assistant, themed by the user's profession.
Read `docs/PRD.md`, `docs/ARCHITECTURE.md` and `docs/BACKLOG.md` first.
The visual design is in `docs/design/` (`*.dc.html` files, one per screen;
`Bg.dc.html` has the profession backgrounds, `Nav.dc.html` the bottom bar).

## How each session works

1. Branch: all work goes on `dev`. Fetch it, rebase if needed, work, push to `dev`.
   Never push to `main`; the owner merges `dev` into `main` through the open pull request.
2. Pick the first unticked items in `docs/BACKLOG.md`. Finish each one fully
   (code + tests + docs) before starting the next. Prefer several small,
   complete items over one half-done big one.
3. Build and test before every push:
   `./gradlew --no-daemon testDebugUnitTest assembleDebug`
   Do not push a broken build. If something cannot be finished, leave it
   unticked and write why in `docs/PROGRESS.md`.
4. Tick finished items in `docs/BACKLOG.md` and add a dated entry to
   `docs/PROGRESS.md`: what was done, what is next, anything blocked.
5. Commit in small logical commits with clear messages.

## Android SDK

The SDK lives at `/opt/android-sdk` (installed by the environment's setup
script). `local.properties` must contain `sdk.dir=/opt/android-sdk`; it is git-ignored,
so create it if missing.

## Code rules

- Pure logic in `domain/` with JUnit tests. ViewModels for screen state.
- Keep the design: dark glass cards, profession accent colours from
  `Profession`, background from `ProfessionBackground`, AI orb in the bottom bar.
- Medical safety: never save a scanned or AI-read dose without user confirmation;
  no medical advice in assistant replies.
- Everything must work offline except chat and calls.
- Room schema changes need a version bump and a migration.
- No paid services. Chat server must stay cheap to host.
