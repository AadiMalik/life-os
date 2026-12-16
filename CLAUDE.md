# Working on Life OS

Life OS is a free, offline-first Android app for daily life, health, documents,
chat and an offline AI assistant, themed by the user's profession.
Read `docs/PRD.md`, `docs/ARCHITECTURE.md` and `docs/BACKLOG.md` first.
The visual design is in `docs/design/` (`*.dc.html` files, one per screen;
`Bg.dc.html` has the profession backgrounds, `Nav.dc.html` the bottom bar).

## How each session works

1. Read `docs/STATE.md` first and resume from it. Keep it updated as you work
   (task, status, files, next step) so a new session can continue if this one stops.
2. Branch: finished, passing work goes straight to `main` (`git pull --rebase` first).
   For a task that takes long, push progress to a `wip/<task>` branch and record it
   in `docs/STATE.md`; merge it into `main` once it builds and its tests pass.
   The old `dev` branch is not used any more.
3. Pick the first unticked items in `docs/BACKLOG.md`. Finish each one fully
   (code + tests + docs) before starting the next. Prefer several small,
   complete items over one half-done big one.
4. Build and test before every push to `main`:
   `./gradlew --no-daemon testDebugUnitTest assembleDebug`
   Do not push a broken build. If something cannot be finished, leave it
   unticked and write why in `docs/PROGRESS.md`.
5. Tick finished items in `docs/BACKLOG.md` and add a dated entry to
   `docs/PROGRESS.md`: what was done, what is next, anything blocked.
6. Commit in small logical commits with clear messages. Every push to `main`
   publishes a downloadable APK under GitHub Releases (see `.github/workflows/android.yml`).

## Android SDK

The SDK lives at `/opt/android-sdk` (installed by the environment's setup
script). `local.properties` must contain `sdk.dir=/opt/android-sdk`; it is git-ignored,
so create it if missing.

## Screenshot tests

`app/src/test/.../screenshot/ScreensScreenshotTest.kt` draws the key screens with
Robolectric + Roborazzi (no phone needed). `testDebugUnitTest` checks they draw;
`./gradlew --no-daemon recordRoborazziDebug` saves PNGs to `docs/screenshots/`.
After changing a screen, re-record, look at the pictures, and commit them.
Add a test there for every new screen. Known limit: a text field inside an
`AlertDialog` never goes idle under Robolectric at the test screen size (even a plain
`BasicTextField`), so do not screenshot dialogs that contain text fields.

If Maven Central answers HTTP 429 (it sometimes blocks cloud machines), add
`--init-script tools/maven-mirror.init.gradle` to the Gradle command: it uses
Google's copy of Maven Central for Gradle and for Robolectric's own downloads.

## Sign-in

Firebase Auth (email/password + Google). It switches on only when
`app/google-services.json` exists; see `docs/SETUP-FIREBASE.md`. Builds are signed
with the committed `app/debug.keystore` so the SHA-1 never changes.

## Code rules

- Pure logic in `domain/` with JUnit tests. ViewModels for screen state.
- Keep the design: dark glass cards, profession accent colours from
  `Profession`, background from `ProfessionBackground`, AI orb in the bottom bar.
- Medical safety: never save a scanned or AI-read dose without user confirmation;
  no medical advice in assistant replies.
- Everything must work offline except chat and calls.
- Room schema changes need a version bump and a migration.
- No paid services. Chat server must stay cheap to host.
