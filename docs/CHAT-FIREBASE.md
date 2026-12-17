# Chat on Firebase (no server needed)

Since build 83, when the build has no `LIFEOS_CHAT_SERVER`, chat and calls go through
**Firebase Firestore** in the same Firebase project as sign-in (`chat-box-d33c0`).
The free Spark plan is enough for a family or a small clinic (50,000 reads and
20,000 writes a day, 1 GiB stored). There is nothing to host and nothing to pay.

Messages, photos, voice notes and files are **end-to-end encrypted on the phone**
before they are written, exactly as with the chat server. Firestore only holds sealed
bytes, public keys, names, and hashes of verified emails (so friends can find you).

## One-time setup (5 minutes, in the browser)

1. Open https://console.firebase.google.com and pick the project **chat-box-d33c0**.
2. **Build → Firestore Database → Create database**. Choose a location near you
   (for Pakistan: `asia-south1` Mumbai) and start in **production mode**.
3. Open the **Rules** tab, delete what is there, paste the whole of
   [`firestore.rules`](../firestore.rules) from this repo, and press **Publish**.
4. Optional but recommended — automatic clean-up after 7 days:
   **Firestore → TTL policies → Create policy**, collection group `msgs`, field `expireAt`.
   Make two more the same way for `media` and `parts`. (Messages are normally deleted as
   soon as the other phone has stored them; this only removes what was never fetched.)
5. Sign-in methods should already be on (Email/Password and Google). For friends to find
   each other by email, the email must be verified (Google accounts always are; email
   sign-ups get a verification link).

That is all. Install the newest APK on two phones, sign in with two accounts, and start
a chat from Chats → New chat.

## How it works

| Firestore path | What is there | Who can read / write |
|---|---|---|
| `users/{uid}` | name, public identity key, signed prekey | anyone signed in reads one; owner writes |
| `users/{uid}/otk/{id}` | one-time prekeys | owner adds; a person starting a chat takes one |
| `directory/{sha256(email)}` | uid and name | anyone signed in reads one (no listing); only the owner of that verified email writes |
| `inbox/{uid}/msgs/{id}` | sealed messages waiting for that user | sender writes under their own uid; only the receiver reads and deletes |
| `media/{id}`, `media/{id}/parts/{n}` | a sealed file in 900 kB parts | anyone signed in with the random id reads; owner deletes |

Deleting the account (Settings → Delete account) removes the user's keys, waiting
messages, files, directory entry and profile.

## Differences from the chat server

- **Notifications while the app is closed** arrive within about 15 minutes (the phone
  checks its inbox in the background) instead of instantly. With the app open they are instant.
- **Calls** use public STUN only (no TURN relay). Most home Wi-Fi and mobile networks work;
  some strict networks may not connect a call. Deploying the chat server later
  (`docs/DEPLOY-SERVER.md`) adds a relay and instant push, and the app switches to it as soon
  as `LIFEOS_CHAT_SERVER` is set.
- The free plan limits writes to 20,000 a day: plenty for personal use (one message is one write).
