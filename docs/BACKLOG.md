# Backlog

Work top to bottom. Tick an item only when it is built, tested and pushed.
Each session: pick the first unticked items, finish them fully, update this file.
Add a short line to `docs/PROGRESS.md` for every session.

## Phase 0 — Foundation
- [x] Android project (Kotlin, Compose, Room, DataStore), Gradle wrapper
- [x] Product docs: PRD, architecture, backlog, design files in `docs/design/`
- [x] GitHub Actions: build, unit tests, debug APK artifact
- [x] Bundle fonts (Sora for headings, Inter for body) and apply typography
- [x] Screenshot tests for key screens (Roborazzi or Paparazzi) so the UI can be checked without a device
- [x] App icon and splash screen (placeholder until branding)

## Phase 1 — Profile, themes, home
- [x] Profession enum with colours; themed backgrounds for 6 professions
- [x] Onboarding: name + profession with live background preview
- [x] Bottom bar with glowing AI orb as the main button
- [x] Home: greeting, AI card, profession card, quick actions, offline note
- [x] Settings screen: change name and profession (opens from the Home avatar)
- [x] Readability (found in screenshots): background lines and shapes show through text cards (Doctor ECG line, Business candles on Chats). Make glass cards more solid or blur behind them; keep motifs away from text
- [x] Icons (found in screenshots): profession tiles show empty squares; quick-action chips have no icons; the AI orb uses a star placeholder. Draw proper icons per the design
- [x] Settings: language and elder-mode switches
- [x] Account screen: email sign-up / sign-in, password reset, Continue with Google (Firebase Auth, switches on with google-services.json)
- [x] Ask to sign up after onboarding (skippable), and show the signed-in name on Home
- [x] Delete account and all server data from Settings
- [x] Home card shows real data: next dose (all family members)
- [ ] Home card and timeline also show bills and appointments (appointments done; bills once Phase 4 bills exist)
- [x] Today timeline on Home (medicines now; bills and reminders join later)
- [x] App lock (PIN / fingerprint, BiometricPrompt)
- [x] Encrypt the database with SQLCipher; key in Android Keystore (needs a check on a real phone, see PROGRESS)
- [x] Urdu translations (strings.xml) and RTL check
- [x] "Other profession" with a neutral theme

## Phase 2 — Health
- [x] Family members (add, select)
- [x] Medicines: add, daily times, mark taken per day
- [x] Edit / stop medicines; member details (blood group, allergies, conditions, emergency phone)
- [x] Exact alarms for each dose with notification actions (Taken / Snooze); reschedule after reboot
- [x] Spoken reminder ("Ammi, Metformin lene ka waqt hai") via TextToSpeech
- [x] Stock count decreases when taken; refill reminder (`MedicineSchedule.needsRefill`)
- [ ] Caregiver mode: notify chosen family member's phone when a dose is missed (needs chat backend)
- [x] Medical record: attach images/PDFs to a member, date-wise list, viewer
- [x] Vitals log (sugar, BP, weight) with trend chart
- [x] Appointments with reminders
- [x] Children: vaccination schedule (Pakistan EPI) and growth record
- [x] Emergency card screen + lock-screen notification; SOS sends SMS with location to chosen contacts
- [x] Export a member's medical history as PDF

## Phase 3 — Smart scan
- [x] CameraX capture with edge detection and crop
- [x] On-device OCR: ML Kit (Latin) + Tesseract (Urdu traineddata)
- [x] Document type detection (bill / prescription / report / document)
- [x] Field extraction rules: bills (amount, reference, due date), prescriptions (medicines, dose, timing), documents (number, expiry)
- [x] Review screen: every field editable; nothing saved without confirmation
- [ ] Save into Health / Things and create reminders (Health part done: medicines + medical record; bills and documents are saved from the Things items in phase 4)

## Phase 4 — Things
- [ ] Assets with photos, documents, value, warranty dates
- [ ] Bills with due-date alerts and paid history
- [ ] Documents (CNIC, passport, licence, insurance) with expiry alerts
- [ ] Expense tracker: scanned bills + manual income / expenses, monthly summary
- [ ] Total worth summary

## Phase 5 — Chat (needs server)
- [ ] `server/`: WebSocket relay that accepts Firebase ID tokens, contacts matching, E2E encryption (Signal-style keys)
- [ ] 7-day deletion job for messages and media; storage lifecycle rule
- [ ] Server delete-account endpoint (all messages, media, keys for a uid); replace `NoServerYet` in the app
- [ ] App: chat list, threads, text, photos, video, voice notes, files, groups
- [ ] Offline queue: messages sent automatically when online
- [ ] Push notifications (FCM)
- [ ] Backup / restore to the user's Google Drive
- [ ] Invite contacts who are not on Life OS
- [ ] Optional "Open in WhatsApp / Meet" buttons (plain intents, no integration)
- [ ] Deployment guide for the server (one VPS, Docker Compose)

## Phase 6 — Calls
- [ ] WebRTC voice and video calls, signalling over the chat server
- [ ] TURN server (coturn) setup
- [ ] Doctor theme: start video consult from the home card

## Phase 7 — AI assistant
- [x] Offline rule-based command parser (English + Roman Urdu) with tests
- [x] Assistant screen with suggestions and typed commands
- [ ] Wire intents to real actions (create reminder, open scan, start call, bills summary, last report)
- [ ] Offline voice input (speech-to-text, Urdu + English) and spoken replies
- [ ] Missed calls (READ_CALL_LOG) and message reading (NotificationListenerService) with clear permission screens
- [ ] "Hey Life" hotword (optional, battery-aware)
- [ ] Optional on-device LLM for free-form questions over the user's own data; lite mode for low-end phones

## Phase 8 — Everyday extras
- [ ] Notes, voice notes, to-do lists
- [ ] Calendar view of everything with dates
- [ ] Prayer times and Qibla, offline
- [ ] Elder mode (large text, simplified home)
- [ ] Profession tools: doctor patient list, student timetable, teacher attendance, business follow-ups, homemaker grocery/budget, engineer tasks

## Phase 9 — Release
- [ ] Privacy policy, Play Store listing, data-safety form
- [x] Every push to main publishes the debug APK to GitHub Releases
- [ ] Release signing via GitHub secrets; signed APK / AAB in CI; add release SHA-1 to Firebase
- [ ] Crash reporting that does not leak personal data
