# Life OS server

The chat relay for Life OS (phase 5). It is small on purpose: one Node.js process and one
SQLite file, so it runs on the cheapest VPS.

- **Sign-in:** the app sends its Firebase ID token. The server checks it against Google's
  public keys (`jose`); no Firebase Admin SDK, service account or paid service is needed.
- **End-to-end encryption:** phones encrypt every message with Signal-style keys before
  sending. The server stores only public keys (identity key, signed prekey, one-time prekeys)
  and ciphertext it cannot read.
- **Store and forward:** a message waits on the server until the recipient's phone
  acknowledges it, then it is deleted. Anything older than 7 days is deleted (delivered or
  not) by an hourly sweep.
- **Finding contacts:** a user can be found by the SHA-256 of their email, only when Firebase
  says the email is verified (Google sign-in always is). The phone hashes its contacts' emails
  and asks which belong to Life OS users. Phone numbers are not used: verifying them needs SMS,
  which costs money. Lookups are rate-limited.

Requires Node.js 22.18 or newer (TypeScript runs directly; SQLite is built in).

```bash
cd server
npm ci
npm test
FIREBASE_PROJECT_ID=chat-box-d33c0 npm start
```

Settings (environment variables): `FIREBASE_PROJECT_ID` (required), `PORT` (8080),
`DB_PATH` (`data/life-os.db`), `MEDIA_DIR` (`data/media`), `FCM_SERVICE_ACCOUNT_FILE` (optional: a Firebase service account JSON, for push wake-ups). Put it behind HTTPS (a reverse proxy such as Caddy) in production.

## API

Every call except `/health` needs `Authorization: Bearer <Firebase ID token>`. Bodies are JSON;
keys and message bodies are base64.

| Call | What it does |
|---|---|
| `GET /health` | `{ok: true}` |
| `GET /v1/me` | `{uid, name, discoverable, oneTimePreKeys}` (signs the user up on first call) |
| `PUT /v1/profile` `{name}` | Display name, 1 to 60 characters |
| `PUT /v1/keys` `{registrationId, identityKey, signedPreKey: {id, key, signature}, oneTimePreKeys?: [{id, key}]}` | Publishes this phone's public keys |
| `POST /v1/keys/one-time` `{oneTimePreKeys}` | Adds one-time prekeys (up to 100 a call, 200 kept) |
| `GET /v1/keys/:uid` | Another user's key bundle; each one-time prekey is handed out once |
| `GET /v1/users/:uid` | `{uid, name}` |
| `POST /v1/media` (raw encrypted bytes) | `{id, size, expiresAt}`; up to 25 MB a file, 1 GB per user at a time |
| `GET /v1/media/:id` | The encrypted bytes (any signed-in user with the id; the key travels inside the message) |
| `PUT /v1/push` `{token}` / `DELETE /v1/push` | The phone's FCM token. When a message waits for a phone that is not connected, the server sends it a content-free "wake" push (at most one per 20 s); the phone then connects and fetches. Needs `FCM_SERVICE_ACCOUNT_FILE` |
| `DELETE /v1/account` | Deletes the profile, keys, messages to and from the user, and their media. Safe to repeat |
| `POST /v1/contacts/match` `{emailHashes: [sha256 hex]}` | `{matches: [{emailHash, uid, name}]}`, up to 1000 hashes, 20 calls an hour |

### WebSocket `/v1/ws`

1. Within 10 seconds send `{"type":"hello","token":"<Firebase ID token>"}`; the server answers
   `{"type":"ready","uid":...}` and then every waiting message.
2. Send: `{"type":"send","id":"<your id>","to":"<uid>","body":"<base64 ciphertext>"}` →
   `{"type":"sent","id","serverId","sentAt"}`. Sending the same `id` again is ignored, so a
   phone can safely resend after a lost connection.
3. Receive: `{"type":"msg","id","from","sentAt","body"}`; once saved on the phone, send
   `{"type":"ack","ids":[...]}` and the server deletes them.
4. `{"type":"ping"}` → `{"type":"pong"}`. Errors: `{"type":"error","id"?,"error"}`.
   Close codes: 4001 no hello, 4003 sign-in not valid.

Limits: message body 96 KB (photos and files go through media upload), 120 messages a minute.

## The 7-day rule

Every hour (and at start) the server deletes:

- messages older than 7 days, delivered or not (delivered ones are already gone: the
  recipient's ack deletes them at once);
- media files older than 7 days, and any file left without a record (an upload cut off
  half-way) after a day.

Media live on the server's own disk, so this sweep *is* the storage lifecycle rule. If you
later move media to object storage (S3, Cloudflare R2, Backblaze B2), also add a bucket
lifecycle rule as a second safety net, e.g. for S3 / R2:

```json
{ "Rules": [{ "ID": "delete-after-7-days", "Status": "Enabled", "Filter": { "Prefix": "" }, "Expiration": { "Days": 7 } }] }
```
