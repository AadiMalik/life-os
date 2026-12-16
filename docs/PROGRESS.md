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

## 2026-12-16 — session 2
- Firebase: `app/google-services.json` now has the Android and web OAuth clients; email and Google sign-in are on.
- CI was failing at `android-actions/setup-android@v3` on every push, so Releases stayed empty. Removed that step (the runner has the SDK) and moved to checkout/setup-java v5.
- Fonts: bundled Sora (600/700/800) and Inter (400–700) in `res/font` (OFL, licences in `docs/licenses/`). `LifeTypography` in `core/theme/Type.kt`; big bold titles use Sora, text fields use `FieldText`.
- Screenshot tests: Robolectric 4.14.1 + Roborazzi 1.44.0. `ScreensScreenshotTest` draws Home for all 6 professions plus Health (with sample medicines), Assistant, Profile, Settings, Chats, Things and Scan. Pictures (half size) are in `docs/screenshots/` and shown in the README; CI records them on every build and uploads them as the `screenshots` artifact. 38 unit tests pass.
- Account screen has no screenshot yet (it needs Firebase); add one when it gets a fake auth.
- Maven Central blocked this cloud machine with HTTP 429; `tools/maven-mirror.init.gradle` switches local builds to Google's mirror (see CLAUDE.md).
- Found in the screenshots and added to the backlog: background shapes show through text cards; missing icons on profession tiles, quick actions and the AI orb.
- App icon: adaptive icon (vector) — glowing orb with a heartbeat line on the night background, plus a monochrome layer for Android 13 themed icons. Placeholder until branding.
- Splash: androidx core-splashscreen (`Theme.LifeOS.Starting`); it stays up until the saved profile is read, so no blank frame. `docs/screenshots/app_icon.png` shows the icon masks and the splash.
- Readability: `GlassCard` now uses `Modifier.glassFill` (76% profession base colour + faint white sheen); chips, inputs and buttons use `Profession.glass`. Background motifs no longer cross text.
- Icons: `core/ui/LifeIcons.kt` turns the design's line icons (Lucide style) into Compose vectors. Used on profession tiles, quick actions, the bottom bar, and the AI orb (sparkle instead of the star placeholder).
- Settings: Language (Phone / English / اردو) saved in SharedPreferences via `LanguageStore`, applied in `MainActivity.attachBaseContext` (Urdu also sets RTL); the screen restarts on change. Elder mode (DataStore) scales all text 1.3x via `ElderScale`, capped at 2x; Home quick actions switch to a 2x2 grid for big text. `GlassCard` now fills the width. Tests: `DisplaySettingsTest`, `home_elder` screenshot.
- Language switch has little visible effect until strings move to `strings.xml` (backlog: Urdu translations).
- Sign-up prompt: one-time `WelcomeScreen` after onboarding (benefits of a free account; "Create free account" opens Account over Home, "Maybe later" goes Home). Skipped automatically when already signed in. Stored as `signup_asked` in DataStore. Home shows "Signed in · name" under the profession. Screenshots: `welcome`, `home_signed_in`.
- Delete account (Settings > Account): confirm dialog with "also erase this phone". `AccountDeleter` deletes server data first, then the Firebase user, then (optionally) the Room tables and DataStore, which returns the app to onboarding. Firebase's "recent sign-in required" signs the user out and asks them to sign in again. Server part is `ServerAccountData` / `NoServerYet` until the chat server exists (added a phase 5 item for its endpoint). Tests: `AccountDeletionTest`; screenshot `delete_account`.
- Home today: `domain/TodayPlan` builds today's items from every family member's doses (status Done / Missed after 60 min / Next / Later, midnight-safe); `HomeViewModel` ticks each minute. Home card shows "Next up" with time, medicine and who; a Today timeline lists all doses with tap-to-mark-taken. Bills/appointments plug into `PlanItem.Kind` later (new backlog line). Tests: `TodayPlanTest`; screenshot `home_today`.
- App lock: Settings > App lock sets a 4–6 digit PIN (rejects repeats like 1111 and runs like 1234). Only a salted PBKDF2-SHA256 hash is stored (`LockStore`, SharedPreferences so the lock is known before the first frame). Locks on start and after 30 s in the background; after 5 wrong PINs the wait doubles from 30 s. Optional fingerprint/face via BiometricPrompt (`MainActivity` is now a FragmentActivity). Rotation/language restarts stay unlocked; a restore after Android killed the app asks again. "Erase this phone" also clears the lock. Tests: `AppLockTest`; screenshot `lock`.
- Robolectric limit found: any text field inside an AlertDialog never goes idle at the test screen size, so such dialogs have no screenshot (noted in CLAUDE.md).
- Database encryption: SQLCipher 4.17.0 (the newest that builds with compileSdk 35; 4.18+ needs 36/37). A random 32-byte passphrase is made per install and stored only wrapped by an AES-GCM key in the Android Keystore (`DatabaseKey`). An older plain `lifeos.db` is converted once with `sqlcipher_export`. If SQLCipher or the Keystore fails, the app opens an unencrypted database instead of crashing (an unreadable encrypted file is kept aside), and Settings > Storage shows the status. Unit/screenshot tests use `AppContainer(..., encryptDatabase = false)`. APK grew to ~23 MB (native libs for 4 ABIs).
- NOT verified on a device: the Keystore/SQLCipher path and the plain-to-encrypted upgrade only run on Android; this machine has no phone or emulator. Owner check: install the APK, add a medicine, restart the app, and confirm Settings > Storage says "encrypted" and the medicine is still there.
- CI fix: Robolectric jars now come from Google's Maven mirror and are cached (two runs had failed downloading them).
- Urdu: every screen's text moved to `res/values/strings.xml` (~196 strings) with an Urdu copy in `values-ur`. Profession labels are string resources. Validation and PIN errors are enums mapped to strings in the UI. Urdu turns the layout right-to-left; clock times (`TimeText`) and the PIN keypad stay left-to-right. Assistant example commands stay English/Roman Urdu because the parser understands those. Screenshots: `ur_home_today`, `ur_settings`, `ur_onboarding`, `ur_lock`. A native speaker should review the wording.
- "Other" profession: calm slate/indigo theme, soft rings motif, sparkle icon, home card "Your day". Screenshot `home_other`.
- Health: tap a medicine to edit it (times now must all be valid, e.g. "8, 20.30" is fine, "25:00" is refused with a message) or stop it. Stopped medicines keep their history and are listed with "Start again". Each family member has a details card (blood group, allergies, conditions, emergency phone) and an edit dialog; blood group and phone are normalised (`domain/HealthForms.kt`, `HealthFormsTest`). No schema change: the columns already existed.
- Dose reminders: `DoseReminders` sets one AlarmManager alarm per medicine time (exact when "Alarms & reminders" is allowed, otherwise a few minutes late is possible). When it rings, a high-priority notification shows "Ammi · Metformin 500 mg" with Taken and Snooze 10 min buttons; Taken saves the dose, Snooze sets a one-off alarm. A dose already taken or a stopped medicine gives no notification. `rescheduleAll` (pure plan in `domain/DoseAlarmPlan`) runs when the app opens, when medicines change, after each alarm, and after reboot / app update / clock or time-zone change (`RescheduleReceiver`). Marking a dose taken in the app clears its notification. The notification permission is asked after the first medicine is saved; Settings > Medicine reminders shows both permissions with Allow buttons. Tests: `DoseAlarmPlanTest`, `DoseRemindersTest` (Robolectric: alarms, notification text and buttons, taken, snooze, stopped).
- Not verified on a phone: real alarm timing in Doze and after a reboot. Owner check: add a medicine 2 minutes ahead, lock the phone, wait for the notification, press Taken, then open Health and see it ticked.
- Spoken reminders: Settings > Medicine reminders > "Say reminders out loud" (off by default). When a dose rings, the phone's TextToSpeech says "Ammi, it's time for Metformin." (Urdu: "امی، Metformin لینے کا وقت ہے۔") in the app language; with no Urdu voice it speaks English. Notification text now also follows the language chosen in the app. Manifest has a TTS_SERVICE `<queries>` entry for Android 11+. Test: `speaksOnlyWhenTurnedOn` (fake speaker). Real voice output needs a phone.
- Stock and refill: taking a dose (in the app or from the notification) uses one tablet in the same database transaction; un-ticking puts it back; tapping twice uses nothing. A notification warns once when a medicine drops to 3 days or less ("Aspirin is running low · Ammi: 3 left, about 3 days") and again when it runs out (`MedicineSchedule.refillAlert`). Health shows "20 left", or "Refill soon · 3 left" in amber, or "Out of stock" in red. To record a refill, edit the medicine and change "Tablets left". Tests: `MedicineScheduleTest`, `DoseAlarmPlanTest`, `DoseRemindersTest` (stock up/down, low and out notifications).
- Next: medical record (attach images/PDFs to a member). Caregiver mode is skipped for now: it needs the chat server (phase 5).
