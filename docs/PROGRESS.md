# Progress log

## 2026-12-16 — Session 1
- Design canvas made (dark glass, 6 profession themes, AI orb button); copied to `docs/design/`.
- Docs: PRD, architecture, full backlog including caregiver mode, SOS, PDF export,
  vaccinations, elder mode, expense tracker, prayer times, app lock.
- Android app scaffold: profession themes and backgrounds, onboarding, home,
  health (family + medicines + taken ticks), offline assistant parser and screen,
  chat / things / scan placeholders, bottom bar with AI orb.
- 21 unit tests pass; debug APK builds. CI workflow added.
- Settings screen added: change name and profession; the whole app re-themes on save.
- Environment "life-os" installs the Android SDK in new sessions; a scheduled task
  starts a new session every 6 hours to continue this backlog on `dev`.
- Next: fonts + screenshot tests, app icon, real Home data, dose alarms, SQLCipher.

## 2026-12-16 — Session 1 (continued)
- Owner asked: work goes straight to `main`; keep running without asking; add
  email sign-up and Google sign-in; make sure a new session resumes where the last stopped.
- Added `docs/STATE.md` (resume file) and updated CLAUDE.md and the scheduled task.
- Account screen with email sign-up / sign-in / password reset and Continue with Google
  (Firebase Auth). Off until `app/google-services.json` is added (`docs/SETUP-FIREBASE.md`).
- Fixed debug signing key committed so Google sign-in works on every build.
- CI now publishes each main build's APK to GitHub Releases.
- Next: fonts + screenshot tests, app icon, real Home data, dose alarms, SQLCipher.
