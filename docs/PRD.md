# Life OS — Product Requirements

Life OS is a free Android app that runs a person's daily life from one place:
family health, medicines, documents, bills, assets, chat and an offline AI
assistant. It looks different for every profession.

## Principles

1. **Free for users.** No paid tiers, no ads in the core features.
2. **Local first.** Everything is stored on the phone, encrypted. The app works
   without internet. Only chat and calls need a connection.
3. **Private.** The server only relays chat. It deletes messages and media after
   7 days. Users can back up to their own Google Drive.
4. **Safe with medical data.** Nothing read by a scan or the AI is saved as a
   medicine dose until the user confirms it. The app never gives medical advice.
5. **Easy for everyone.** Urdu and English, large-text elder mode, voice first.
6. **Beautiful.** Dark, glassy, futuristic UI with a background themed to the
   user's profession (see `docs/design/`).

## Users

| Profession | Extra home card and tools |
|---|---|
| Doctor | Today's patients, in-app video consults, share prescriptions |
| Software Engineer | Tasks and stand-ups, quick notes |
| Homemaker | Family's day, household budget, grocery list, school dates |
| Student | Timetable, exams, assignment and fee reminders, scan notes |
| Business | Client follow-ups, income and expenses, invoice scanning |
| Teacher | Classes, attendance, student notes, parent groups |
| Other | Generic theme; more professions are added over time |

## Features

### Profile and themes
- First run asks name and profession; background, colours and home card follow it.
- Profession can be changed any time in Settings.
- App lock with PIN or fingerprint.

### Home
- Greeting, profession card, today's timeline (medicines, bills, reminders).
- Big AI assistant entry; quick actions: Scan, Health, Things, Family.

### AI assistant (main button)
- Works offline. Understands English and Roman Urdu commands (rule-based first,
  then an optional on-device model on capable phones).
- Voice input (offline speech-to-text) and spoken replies (Android TTS).
- Tells who called and reads new messages aloud (with the user's permission:
  call log and notification access).
- Sets reminders, answers from the user's own records ("last sugar report?"),
  starts calls, opens the scanner.
- Lite mode on low-end phones: no large model, commands still work.

### Health
- Family members, each with blood group, allergies, conditions, emergency contact.
- Medicines: dose, how to take, daily times, stock count; exact alarms with
  sound and voice; mark as taken; refill reminder.
- Caregiver mode: a family member is alerted when a dose is missed.
- Medical record: prescriptions, lab reports, X-rays, date-wise per person.
- Vitals: sugar, blood pressure, weight, with trend charts.
- Appointments with reminders.
- Children: vaccination schedule and growth record.
- Emergency card on the lock screen; SOS sends location and the card to family.
- Export medical history as a PDF to show a doctor.

### Smart scan
- Camera scan of bills, prescriptions, reports and documents.
- On-device text recognition for English and Urdu.
- Detects the type and pulls out fields (amount, due date, medicines, expiry).
- The user checks and edits every field before saving.

### Things
- Assets: car, house, gold, electronics, with documents and warranty dates.
- Bills: due-date alerts, paid history.
- Documents: CNIC, passport, licence, insurance, with expiry alerts.
- Expense tracker built from scanned bills, plus manual income and expenses.

### Chat and calls
- Chat with contacts who are registered on Life OS: text, photos, videos,
  voice notes, files; one-to-one and groups.
- In-app voice and video calls (WebRTC).
- Messages stay on the phone; the server deletes them after 7 days.
- Messages written offline are queued and sent when the connection returns.
- Backup and restore through the user's Google Drive.
- Optional buttons that simply open WhatsApp or Google Meet for a contact (no integration).

### Everyday extras
- Notes, voice notes, to-do lists, calendar.
- Prayer times and Qibla direction, offline.
- Elder mode: large text, fewer buttons.

## Out of scope for now
- iOS, web app, payments, medical advice, doctor marketplace.
