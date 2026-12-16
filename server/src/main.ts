import { mkdirSync } from 'node:fs';
import { dirname } from 'node:path';
import { firebaseVerifier } from './auth.ts';
import { createApp } from './app.ts';
import { Store } from './store.ts';

const projectId = process.env.FIREBASE_PROJECT_ID;
if (!projectId) {
  console.error('Set FIREBASE_PROJECT_ID (the project_id in app/google-services.json).');
  process.exit(1);
}
const dbPath = process.env.DB_PATH ?? 'data/life-os.db';
const port = Number(process.env.PORT ?? 8080);
mkdirSync(dirname(dbPath), { recursive: true });

const app = createApp({ store: new Store(dbPath), verify: firebaseVerifier(projectId), log: (m) => console.error(m) });
app.server.listen(port, () => console.log(`Life OS server on :${port}`));

// The 7-day rule, checked every hour (and once at start).
const sweep = () => { const n = app.cleanup(); if (n > 0) console.log(`deleted ${n} messages older than 7 days`); };
sweep();
const timer = setInterval(sweep, 60 * 60 * 1000);

for (const sig of ['SIGINT', 'SIGTERM'] as const) {
  process.on(sig, () => { clearInterval(timer); app.close().then(() => { app.store.close(); process.exit(0); }); });
}
