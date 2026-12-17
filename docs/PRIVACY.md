# Life OS — Privacy policy

_Last updated: 17 December 2026_

Life OS is a free app for your health, your family's medicines, your things, notes
and chat. It is built to work **on your phone, without the internet**. This page says
exactly what the app keeps, where, and who can see it.

## The short version

- Almost everything stays **only on your phone**, in an encrypted database.
- There are **no ads, no analytics, no tracking** and nothing is sold.
- Only **chat and calls** use the internet. Chat messages and files are **end-to-end encrypted**:
  our server passes them on but cannot read them, and deletes them after 7 days at most.
- You can **delete your account** in the app at any time.

## What stays on your phone only

These are saved in the app's own storage, encrypted (SQLCipher, with a key kept in the
phone's Android Keystore). They are never sent to us or anyone else:

- your name, profession and settings
- family members, medicines, doses taken, refill counts, caregiver choice
- medical reports, scans and their photos, vitals (sugar, blood pressure, weight…),
  appointments, vaccinations, emergency card
- things, bills, documents, money entries, notes, voice notes, lists
- profession tools (patients, timetable, attendance, follow-ups, tasks)
- prayer-time settings and the place you chose
- your chat history (messages are decrypted on your phone and stored there)

**Backups** are files you make yourself (`.lifeos`), protected by a password you choose.
They go only where you save or share them.

## What the scanner and assistant do

Text recognition (reading medicine strips and reports) and the assistant run **on the
phone**. Voice input uses your phone's own speech recognizer, which we ask to work
offline; whether your phone does that depends on its maker's speech service and the
language packs you have installed. A scanned or spoken medicine is never saved until
you check and confirm it. The assistant gives facts from your own data, not medical advice.
"Hey Life" (off unless you turn it on) listens on the phone, only while the app is open, and
only for those words; nothing is recorded or sent. Turning it on downloads a free speech
model (Vosk, about 40 MB) once from alphacephei.com.
The optional on-device AI (Settings) uses a model file you add yourself; questions, your
saved facts and answers stay on the phone.
Text recognition uses Google's ML Kit library, which runs on the phone; Google may
receive anonymous performance and usage figures from it, never your pictures or text.

## Permissions and why

| Permission | Used for | When |
|---|---|---|
| Camera | scanning medicines, reports, bills, documents; video calls | only while the scanner is open or you are on a video call |
| Microphone | voice notes, speaking to the assistant, calls | only while you record, tap the mic, or are on a call |
| Notifications | dose reminders, refill, bills, appointments, prayer times, chat | when a reminder is due |
| Alarms & reminders (exact alarms) | dose and prayer reminders on time | scheduled by you |
| Start at boot | putting reminders back after a restart | after the phone restarts |
| Contacts | finding friends who use Life OS, and a friend's number for "Message on WhatsApp" | only when you tap those buttons; emails are compared as one-way hashes, numbers never leave the phone |
| Location (approximate or precise) | prayer times and Qibla; your position in an SOS message | only when you choose "Use my location" or press SOS; an SOS opens your SMS app with the text and a map link for you to send to the contacts you chose |
| Notification access (optional) | "Who called?" and "Read my messages" | only if you switch it on; notifications are read on the phone when you ask and never stored or sent |

## What goes over the internet

**Sign-in (Google Firebase Authentication).** If you make an account, your email,
the name you give, and a sign-in token are handled by Firebase. See Google's privacy
policy: https://policies.google.com/privacy

**Chat server.** To let you chat, the Life OS chat server keeps:

- your account id, display name and a **hash** of your email (so friends can find you);
- your public encryption keys (needed to start an encrypted chat);
- encrypted messages and files **until they are delivered, at most 7 days**;
- your push token, so your phone can be woken for a new message.

The server cannot read your messages or files. Push notifications carry no message
content, only "something new is waiting".

When this build has no chat server of its own, the same things (without the push token)
are kept in **Google Firebase Firestore** instead, under the rules in `firestore.rules`:
only sealed messages and files, public keys, your display name and the hash of your
verified email. Messages are deleted as soon as your phone has stored them, and anything
undelivered after 7 days. Google's privacy policy applies to Firebase.

**Calls.** Voice and video calls go directly between the two phones, encrypted by WebRTC
(DTLS-SRTP). The call setup is sent as an end-to-end encrypted chat message. To find a
route between phones, the app asks a public STUN server (Google's) for its own internet
address. If the phones cannot reach each other directly, the call passes through our relay
(TURN), which forwards encrypted packets and cannot hear or see the call. Nothing of the
call is recorded. A line such as "Video call · 5:12" is kept in the chat on your phone.

**Push (Firebase Cloud Messaging).** Google delivers the wake-up signal described above.

**Things you open yourself.** "Message on WhatsApp", "Video call on Google Meet", the
invite link and email open those apps or sites; what happens there follows their policies.

## Crash reports

If the app closes unexpectedly, a short report is saved on the phone. It contains only the
app version, Android version, phone model and the lines of code involved — no messages,
names, health data or files. Nothing is sent: Settings offers to open a prefilled GitHub
issue that you can read, change and submit yourself, or dismiss.

## Deleting your data

- **Account:** Account → Delete account removes your account from sign-in and from the
  chat server (keys, pending messages, files and push token).
- **Everything on the phone:** uninstall the app, or clear its storage in Android settings.
  We cannot recover it, because we never had it.

## Children

Life OS lets a parent keep a child's health and vaccination records on the parent's
phone. It is not meant to be used by children on their own, and children should not
create accounts.

## Changes

If this policy changes, the new version will be here with a new date, and the app will
say so after an update.

## Contact

Questions: open an issue at https://github.com/AadiMalik/life-os/issues
