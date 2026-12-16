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
