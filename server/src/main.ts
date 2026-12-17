import { mkdirSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { firebaseVerifier } from './auth.ts';
import { createApp } from './app.ts';
import { MediaFiles } from './media.ts';
import { Store } from './store.ts';
import { fcmPusher, type ServiceAccount } from './push.ts';
import { readFileSync } from 'node:fs';
import { turnFromEnv } from './turn.ts';

const projectId = process.env.FIREBASE_PROJECT_ID;
if (!projectId) {
  console.error('Set FIREBASE_PROJECT_ID (the project_id in app/google-services.json).');
  process.exit(1);
}
const dbPath = process.env.DB_PATH ?? 'data/life-os.db';
const port = Number(process.env.PORT ?? 8080);
mkdirSync(dirname(dbPath), { recursive: true });

const mediaDir = process.env.MEDIA_DIR ?? join(dirname(dbPath), 'media');
// Optional: wake phones with a content-free push when a message waits (Firebase service account JSON).
const saFile = process.env.FCM_SERVICE_ACCOUNT_FILE;
const push = saFile ? fcmPusher(JSON.parse(readFileSync(saFile, 'utf8')) as ServiceAccount) : undefined;
if (!push) console.log('FCM_SERVICE_ACCOUNT_FILE not set: no push wake-ups (chat still works while the app is open)');
const turn = turnFromEnv(process.env);
if (!turn) console.log('TURN_SECRET / TURN_URLS not set: calls use public STUN only (most home Wi-Fi works; some mobile networks need TURN)');
const app = createApp({ store: new Store(dbPath), verify: firebaseVerifier(projectId), media: new MediaFiles(mediaDir), push, turn, log: (m) => console.error(m) });
app.server.listen(port, () => console.log(`Life OS server on :${port}`));

// The 7-day rule, checked every hour (and once at start).
const sweep = () => {
  const { messages, media } = app.cleanup();
  if (messages + media > 0) console.log(`deleted ${messages} messages and ${media} files older than 7 days`);
};
sweep();
const timer = setInterval(sweep, 60 * 60 * 1000);

for (const sig of ['SIGINT', 'SIGTERM'] as const) {
  process.on(sig, () => { clearInterval(timer); app.close().then(() => { app.store.close(); process.exit(0); }); });
}
