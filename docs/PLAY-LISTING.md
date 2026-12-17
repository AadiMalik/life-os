# Google Play: listing, data safety and declarations

Everything the owner needs to fill in the Play Console. Copy the text as it is.

## App details

- **App name:** Life OS — Health, Family & Life
- **Category:** Medical (alternative: Lifestyle). **Tags:** health, reminders, family, notes, chat
- **Contact:** the developer email; website: https://github.com/AadiMalik/life-os
- **Privacy policy URL:** https://github.com/AadiMalik/life-os/blob/main/docs/PRIVACY.md
- **Account deletion URL** (Play asks for one): https://github.com/AadiMalik/life-os/blob/main/docs/PRIVACY.md#deleting-your-data
- **Price:** Free, no ads, no in-app purchases.

### Short description (80 characters max)

> Medicines, reports, bills & notes for your family — private, offline, free.

Urdu:
> خاندان کی دوائیں، رپورٹس، بل اور نوٹس — محفوظ، آف لائن، مفت۔

### Full description

> Life OS keeps your family's daily life in one calm place — and it works without the internet.
>
> **Health for the whole family**
> • Medicine reminders that ring on time, with "taken" ticks and refill warnings
> • Scan a medicine strip or a report with the camera — you check it before anything is saved
> • Sugar, blood pressure and weight charts; appointments; child vaccination card (EPI)
> • Emergency card with blood group, allergies and contacts — one tap SOS
> • Caregiver mode: a family member gets a message if a dose is missed
> • Export a doctor-ready PDF summary
>
> **Your things and money**
> • Bills with due dates, documents with expiry reminders, warranties and receipts
> • Income and expenses, budget, net worth
> • Notes, to-do lists and voice notes; a calendar of everything with a date
>
> **An assistant that respects you**
> • Ask in English, Urdu or Roman Urdu — typed or spoken: "Ammi ki agli dawai?", "bill kitne baqi hain?"
> • Answers from your own data, on the phone. No medical advice — just your facts.
>
> **Private chat and calls**
> • End-to-end encrypted messages, voice notes, photos and groups with people you know
> • Voice and video calls, phone to phone; doctors can start a video consult from Home
>
> **Made for you**
> • Themes for doctors, engineers, students, teachers, business people and homemakers — each with its own tools: patient list, timetable, attendance, follow-ups, tasks, grocery list and budget
> • Prayer times and Qibla, offline
> • Elder mode with big text and a simple home screen
> • App lock, encrypted storage, password-protected backups
>
> Free. No ads. No tracking. Your data stays on your phone.

### Graphics

- Icon: `app/src/main/res/mipmap-*` (512 × 512 export needed: render `ic_launcher_foreground` on the dark background).
- Phone screenshots: use `docs/screenshots/` — suggested order: `home_doctor`, `health`,
  `scan_review`, `vitals_sugar`, `assistant`, `chat_thread`, `calendar`, `prayer`.
- Feature graphic (1024 × 500): app name + orb on the profession gradient.

## Data safety form — answers

**Does your app collect or share any of the required user data types?** Yes (only for
the optional account and chat).
**Is all of the user data collected by your app encrypted in transit?** Yes (HTTPS / WSS).
**Do you provide a way for users to request that their data is deleted?** Yes (in app:
Account → Delete account).

Data that stays on the device and is never sent off it is **not** "collected" in Play's
terms, so health records, medicines, files, notes, contacts, location and audio are not listed.

| Data type | Collected | Shared | Optional | Purpose |
|---|---|---|---|---|
| Personal info → Email address | Yes | No | Yes (only with an account) | Account management; App functionality (friends can find you by email — the server keeps only a hash) |
| Personal info → Name | Yes | No | Yes | App functionality (shown to people you chat with) |
| Personal info → User IDs | Yes | No | Yes | Account management |
| Messages → Other in-app messages | Yes | No | Yes | App functionality. End-to-end encrypted; held only until delivered, at most 7 days |
| Photos and videos / Audio / Files | Yes | No | Yes | App functionality (chat attachments, end-to-end encrypted, deleted within 7 days) |
| Device or other IDs | Yes | No | Yes | App functionality (push token to wake the app for new messages) |
| App info and performance → Diagnostics | Yes | No | No | Analytics by Google ML Kit (anonymous library metrics) |

Not collected: location, contacts, health and fitness, financial info, calendar, web
history, app activity, installed apps.

Note for "Messages", "Photos", "Audio", "Files": Play counts end-to-end encrypted data
the developer cannot read as **not collected** only if it is never decrypted off-device —
which is the case — so these rows may be answered "No". Keeping them "Yes" is the cautious choice.

## Declarations

- **Health apps declaration:** features = medication reminders, health records,
  vitals tracking, emergency info. Not a medical device; gives no diagnosis or advice.
  Does not use Health Connect.
- **Exact alarms:** the app uses `SCHEDULE_EXACT_ALARM` (user-granted) for medicine and
  prayer reminders at the exact minute. Core function: medication reminders.
- **Notification listener:** optional, off by default; used only when the user asks the
  assistant "who called?" or "read my messages". Nothing is stored or sent. (Play does
  not require a permission declaration for it, but explain it in review notes.)
- **Foreground service (microphone, camera):** used only during a voice or video call
  the user started or accepted, so the call continues when the user leaves the app.
  Declare type "microphone" and "camera", task "VoIP call".
- **Full-screen intent:** used only to show an incoming call over the lock screen (core
  calling feature).
- **Contacts:** asked only when the user taps "Find friends" or "Message on WhatsApp".
- **Location:** foreground only, for prayer times and the SOS message (sent by the user from their own SMS app); no background location.
- **Content rating (IARC):** Medical reference: no; user-generated content: yes (private
  chat between known people, no public feed); users can interact: yes; shares location: no.
  Expected rating: Everyone / PEGI 3 with "Users interact".
- **Target audience:** 18+ (parents keep children's records; children do not sign up).
- **Ads:** No. **Government app:** No. **Financial features:** none (expense log only).
- **App access for review:** provide a test email/password for chat, or say chat needs
  an account the reviewer can create on the sign-in screen.
