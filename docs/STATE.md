# Current state — read this first, update it often

This file is how a new session continues exactly where the last one stopped.
Update it when you start a task, after each meaningful step, and before you end.

## Now
- **Task:** chat over Firebase Firestore (owner chose it on 2026-12-17: no VPS server)
- **Status:** in progress — assistant upgrade is done and pushed; Firestore transport not started
- **Branch with unfinished work:** none
- **Files being changed:** app/src/main/java/com/lifeos/app/data/chat/* (new FirestoreChatApi), firestore.rules, docs/SETUP-FIREBASE.md
- **Next step:** write a Firestore implementation of the chat API (keys, directory by email hash, inbox with listener, delete as ack, media in chunks, call signals as messages); use it when `LIFEOS_CHAT_SERVER` is empty; owner enables Firestore and pastes `firestore.rules`.
- **Last updated:** 2026-12-17 (session 3)

## How to resume
1. If "Status" says *in progress* and "Branch with unfinished work" names a `wip/...`
   branch, fetch it, check what is done against "Next step", finish the task,
   then merge it into `main` (build + tests must pass) and delete the wip branch.
2. If it is *in progress* but there is no wip branch, the last session ended before
   pushing; start that task again from the beginning.
3. Otherwise take the next unticked item in `docs/BACKLOG.md`.

## Owner actions waiting
- Calls: optional TURN relay on the server (`docker compose --profile calls up -d`, see docs/DEPLOY-SERVER.md); then try a voice and a video call between two phones.
- Make a release key and add the four `RELEASE_*` secrets on GitHub (`docs/RELEASE.md`); then add the release SHA-1 to Firebase.
- Fill the Play Console from `docs/PLAY-LISTING.md` (privacy policy: `docs/PRIVACY.md`).
- Done: `app/google-services.json` (project chat-box-d33c0) now has the Android
  OAuth client (SHA-1 matches `app/debug.keystore`) and the web client, so
  `default_web_client_id` is generated. Email and Google sign-in are switched on.
  No owner action is waiting.
- Please check on a phone (cannot be tested here): database encryption — Settings >
  Storage should say "Your records are encrypted on this phone".
- Please check on a phone: medicine reminders — add a medicine 2 minutes ahead, lock
  the phone, wait for the notification, press Taken, then open Health and see it ticked.
- Please check on a phone: Health > "Share medical history (PDF)" and open the PDF.
- Please check on a phone: Home > Scan, photograph a bill on a table, see the corners found.
- When you want chat: put the chat server online with `docs/DEPLOY-SERVER.md` (free on Oracle
  Cloud + DuckDNS), then add the GitHub Actions variable `LIFEOS_CHAT_SERVER` with its https
  address. Until then the app works fully offline and chat shows that it is not connected.
- Optional, with the chat server: chat notifications while the app is closed need the Firebase
  service account key on the server (`docs/DEPLOY-SERVER.md`, "Notifications when the app is
  closed"). Never commit that file.
