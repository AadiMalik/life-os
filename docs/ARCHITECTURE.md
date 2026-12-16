# Architecture

## App (Android)

| Concern | Choice |
|---|---|
| Language / UI | Kotlin, Jetpack Compose, Material 3 (custom dark glass theme) |
| Min / target SDK | 26 / 35 |
| Local data | Room (later encrypted with SQLCipher), DataStore for preferences |
| Background work | AlarmManager exact alarms for doses, WorkManager for sync and backups |
| Text recognition | ML Kit (Latin) + Tesseract (Urdu), all on-device |
| Assistant | `AssistantIntentParser` (rules, offline) → optional on-device LLM (MediaPipe / Gemma) |
| Speech | Offline speech-to-text (Whisper.cpp or Vosk), Android TextToSpeech |
| Calls | WebRTC |
| Push | Firebase Cloud Messaging (free) |
| Backup | Google Drive app-data folder of the user |
| Accounts | Firebase Auth: email/password sign-up and Google sign-in (Credential Manager) |

### Packages (`app/src/main/java/com/lifeos/app`)

```
core/theme   Profession enum (colours, labels), LifeOsTheme
core/ui      ProfessionBackground (Canvas motifs), GlassCard, GlowOrb, BottomBar
data/db      Room entities, DAOs, database
data/prefs   DataStore user profile
domain       Pure Kotlin logic (MedicineSchedule, AssistantIntentParser) — unit tested
feature/*    One package per screen: onboarding, home, health, assistant, chat, things
navigation   NavHost and bottom bar wiring
```

Rules:
- Business logic goes in `domain/` as pure Kotlin with unit tests.
- Screens get state from a ViewModel; DAOs are not called from composables.
- No dependency-injection framework yet: `AppContainer` in `LifeOsApp.kt`.
- Every schema change bumps the Room version with a migration; schemas are
  exported to `app/schemas/`.

## Chat server (phase 5)

A small self-hosted service, kept cheap:
- WebSocket relay with store-and-forward; messages are end-to-end encrypted
  (the server cannot read them).
- Undelivered and delivered messages and media are deleted after 7 days by a
  scheduled job; object storage uses a 7-day lifecycle rule.
- Accounts come from Firebase Auth (email sign-up or Google); the server verifies Firebase ID tokens. Phone OTP is avoided because SMS costs money.
- WebRTC signalling for calls; a coturn TURN server for calls behind NAT.
- Target hosting: one small VPS to start.

The server will live in `server/` in this repository.

## Build and CI

- `./gradlew testDebugUnitTest assembleDebug` builds the APK and runs tests.
- GitHub Actions (`.github/workflows/android.yml`) runs the same on every push
  and uploads the debug APK as an artifact.
