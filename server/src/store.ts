import { DatabaseSync } from 'node:sqlite';
import { createHash, randomUUID } from 'node:crypto';

export const DAY_MS = 24 * 60 * 60 * 1000;
/** Messages (delivered or not) are deleted after this long. */
export const KEEP_MS = 7 * DAY_MS;
/** One-time prekeys kept per user at most. */
export const MAX_ONE_TIME_KEYS = 200;

export type User = { uid: string; name: string; emailHash: string | null; createdAt: number };
export type OneTimeKey = { id: number; key: string };
export type SignedPreKey = { id: number; key: string; signature: string };
export type KeyBundle = { uid: string; registrationId: number; identityKey: string; signedPreKey: SignedPreKey; oneTimePreKey?: OneTimeKey };
export type Envelope = { id: string; from: string; to: string; clientId: string; body: string; sentAt: number };

/** sha256 of the trimmed, lower-cased email, hex: what the phone sends to find contacts. */
export function emailHash(email: string): string {
  return createHash('sha256').update(email.trim().toLowerCase()).digest('hex');
}

/**
 * Everything the server keeps, in one SQLite file: users, public keys and messages waiting
 * for delivery. Message bodies are ciphertext the server cannot read.
 */
export class Store {
  readonly db: DatabaseSync;

  constructor(path = ':memory:') {
    this.db = new DatabaseSync(path);
    this.db.exec(`
      PRAGMA journal_mode = WAL;
      PRAGMA foreign_keys = ON;
      CREATE TABLE IF NOT EXISTS users (
        uid TEXT PRIMARY KEY, name TEXT NOT NULL DEFAULT '', email_hash TEXT, created_at INTEGER NOT NULL
      );
      CREATE INDEX IF NOT EXISTS users_email ON users(email_hash);
      CREATE TABLE IF NOT EXISTS identity_keys (
        uid TEXT PRIMARY KEY REFERENCES users(uid) ON DELETE CASCADE,
        registration_id INTEGER NOT NULL, identity_key TEXT NOT NULL,
        signed_id INTEGER NOT NULL, signed_key TEXT NOT NULL, signed_sig TEXT NOT NULL, updated_at INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS one_time_keys (
        uid TEXT NOT NULL REFERENCES users(uid) ON DELETE CASCADE, key_id INTEGER NOT NULL, key TEXT NOT NULL,
        PRIMARY KEY (uid, key_id)
      );
      CREATE TABLE IF NOT EXISTS messages (
        id TEXT PRIMARY KEY, from_uid TEXT NOT NULL, to_uid TEXT NOT NULL, client_id TEXT NOT NULL,
        body TEXT NOT NULL, sent_at INTEGER NOT NULL, UNIQUE (from_uid, client_id)
      );
      CREATE INDEX IF NOT EXISTS messages_to ON messages(to_uid, sent_at);
      CREATE INDEX IF NOT EXISTS messages_age ON messages(sent_at);
      CREATE TABLE IF NOT EXISTS media (
        id TEXT PRIMARY KEY, owner_uid TEXT NOT NULL, size INTEGER NOT NULL, created_at INTEGER NOT NULL
      );
      CREATE INDEX IF NOT EXISTS media_age ON media(created_at);
      CREATE INDEX IF NOT EXISTS media_owner ON media(owner_uid);
      CREATE TABLE IF NOT EXISTS push_tokens (
        uid TEXT PRIMARY KEY, token TEXT NOT NULL, updated_at INTEGER NOT NULL
      );
    `);
  }

  close() { this.db.close(); }

  private tx<T>(fn: () => T): T {
    this.db.exec('BEGIN IMMEDIATE');
    try { const r = fn(); this.db.exec('COMMIT'); return r; } catch (e) { this.db.exec('ROLLBACK'); throw e; }
  }

  /** Creates the user on first sign-in; keeps the name they set later. Email hash only for verified emails. */
  signIn(uid: string, name: string | undefined, verifiedEmail: string | undefined, now: number): User {
    const hash = verifiedEmail ? emailHash(verifiedEmail) : null;
    this.db.prepare(`INSERT INTO users (uid, name, email_hash, created_at) VALUES (?, ?, ?, ?)
      ON CONFLICT(uid) DO UPDATE SET email_hash = COALESCE(excluded.email_hash, users.email_hash)`)
      .run(uid, (name ?? '').slice(0, 60), hash, now);
    return this.user(uid)!;
  }

  user(uid: string): User | undefined {
    const r = this.db.prepare('SELECT uid, name, email_hash, created_at FROM users WHERE uid = ?').get(uid) as Record<string, unknown> | undefined;
    return r && { uid: r.uid as string, name: r.name as string, emailHash: (r.email_hash as string | null) ?? null, createdAt: Number(r.created_at) };
  }

  setName(uid: string, name: string) {
    this.db.prepare('UPDATE users SET name = ? WHERE uid = ?').run(name.slice(0, 60), uid);
  }

  /** Which of these email hashes belong to Life OS users (not the asker). */
  matchEmails(asker: string, hashes: string[]): { emailHash: string; uid: string; name: string }[] {
    if (hashes.length === 0) return [];
    const q = this.db.prepare(`SELECT uid, name, email_hash FROM users WHERE email_hash IN (${hashes.map(() => '?').join(',')}) AND uid != ?`);
    return (q.all(...hashes, asker) as Record<string, unknown>[]).map((r) => ({ emailHash: r.email_hash as string, uid: r.uid as string, name: r.name as string }));
  }

  /** Replaces the user's identity key and signed prekey; one-time keys are replaced when given. */
  putKeys(uid: string, registrationId: number, identityKey: string, signed: SignedPreKey, oneTime: OneTimeKey[] | undefined, now: number) {
    this.tx(() => {
      this.db.prepare(`INSERT INTO identity_keys (uid, registration_id, identity_key, signed_id, signed_key, signed_sig, updated_at)
        VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(uid) DO UPDATE SET registration_id = excluded.registration_id,
        identity_key = excluded.identity_key, signed_id = excluded.signed_id, signed_key = excluded.signed_key,
        signed_sig = excluded.signed_sig, updated_at = excluded.updated_at`)
        .run(uid, registrationId, identityKey, signed.id, signed.key, signed.signature, now);
      if (oneTime) {
        this.db.prepare('DELETE FROM one_time_keys WHERE uid = ?').run(uid);
        this.insertOneTime(uid, oneTime);
      }
    });
  }

  addOneTimeKeys(uid: string, keys: OneTimeKey[]) { this.tx(() => this.insertOneTime(uid, keys)); }

  private insertOneTime(uid: string, keys: OneTimeKey[]) {
    const room = MAX_ONE_TIME_KEYS - this.oneTimeCount(uid);
    const ins = this.db.prepare('INSERT OR REPLACE INTO one_time_keys (uid, key_id, key) VALUES (?, ?, ?)');
    for (const k of keys.slice(0, Math.max(0, room))) ins.run(uid, k.id, k.key);
  }

  oneTimeCount(uid: string): number {
    return Number((this.db.prepare('SELECT COUNT(*) AS n FROM one_time_keys WHERE uid = ?').get(uid) as { n: number }).n);
  }

  /** The keys to start a session with [uid]; hands out (and deletes) one one-time prekey if any is left. */
  takeBundle(uid: string): KeyBundle | undefined {
    return this.tx(() => {
      const r = this.db.prepare('SELECT * FROM identity_keys WHERE uid = ?').get(uid) as Record<string, unknown> | undefined;
      if (!r) return undefined;
      const otk = this.db.prepare('SELECT key_id, key FROM one_time_keys WHERE uid = ? ORDER BY key_id LIMIT 1').get(uid) as Record<string, unknown> | undefined;
      if (otk) this.db.prepare('DELETE FROM one_time_keys WHERE uid = ? AND key_id = ?').run(uid, otk.key_id as number);
      return {
        uid, registrationId: Number(r.registration_id), identityKey: r.identity_key as string,
        signedPreKey: { id: Number(r.signed_id), key: r.signed_key as string, signature: r.signed_sig as string },
        ...(otk ? { oneTimePreKey: { id: Number(otk.key_id), key: otk.key as string } } : {}),
      };
    });
  }

  /** Stores a message for delivery. Sending the same client id twice returns the first copy. */
  enqueue(from: string, to: string, clientId: string, body: string, now: number): { envelope: Envelope; duplicate: boolean } {
    const old = this.db.prepare('SELECT * FROM messages WHERE from_uid = ? AND client_id = ?').get(from, clientId) as Record<string, unknown> | undefined;
    if (old) return { envelope: row(old), duplicate: true };
    const envelope: Envelope = { id: randomUUID(), from, to, clientId, body, sentAt: now };
    this.db.prepare('INSERT INTO messages (id, from_uid, to_uid, client_id, body, sent_at) VALUES (?, ?, ?, ?, ?, ?)')
      .run(envelope.id, from, to, clientId, body, now);
    return { envelope, duplicate: false };
  }

  pending(uid: string, limit = 500): Envelope[] {
    return (this.db.prepare('SELECT * FROM messages WHERE to_uid = ? ORDER BY sent_at, id LIMIT ?').all(uid, limit) as Record<string, unknown>[]).map(row);
  }

  /** The phone has the messages: delete them now (only the recipient can). */
  ack(uid: string, ids: string[]): number {
    if (ids.length === 0) return 0;
    const r = this.db.prepare(`DELETE FROM messages WHERE to_uid = ? AND id IN (${ids.map(() => '?').join(',')})`).run(uid, ...ids);
    return Number(r.changes);
  }

  /** The 7-day rule: deletes every message older than [KEEP_MS], delivered or not. */
  deleteExpired(now: number): number {
    return Number(this.db.prepare('DELETE FROM messages WHERE sent_at < ?').run(now - KEEP_MS).changes);
  }

  /**
   * Everything kept for [uid]: profile, keys, messages to and from them, and their media rows
   * (returned, so the files can be deleted). Safe to repeat.
   */
  deleteAccount(uid: string): string[] {
    return this.tx(() => {
      const media = (this.db.prepare('SELECT id FROM media WHERE owner_uid = ?').all(uid) as { id: string }[]).map((r) => r.id);
      this.db.prepare('DELETE FROM media WHERE owner_uid = ?').run(uid);
      this.db.prepare('DELETE FROM messages WHERE from_uid = ? OR to_uid = ?').run(uid, uid);
      this.db.prepare('DELETE FROM one_time_keys WHERE uid = ?').run(uid);
      this.db.prepare('DELETE FROM identity_keys WHERE uid = ?').run(uid);
      this.db.prepare('DELETE FROM users WHERE uid = ?').run(uid);
      this.db.prepare('DELETE FROM push_tokens WHERE uid = ?').run(uid);
      return media;
    });
  }

  /** The phone's FCM token, for waking it when a message waits (one phone per user). */
  setPushToken(uid: string, token: string, now: number) {
    this.db.prepare(`INSERT INTO push_tokens (uid, token, updated_at) VALUES (?, ?, ?)
      ON CONFLICT(uid) DO UPDATE SET token = excluded.token, updated_at = excluded.updated_at`).run(uid, token, now);
  }

  pushToken(uid: string): string | undefined {
    return (this.db.prepare('SELECT token FROM push_tokens WHERE uid = ?').get(uid) as { token: string } | undefined)?.token;
  }

  /** Forgets the token (signed out), or only when it is still [token] (FCM said it is dead). */
  clearPushToken(uid: string, token?: string) {
    if (token === undefined) this.db.prepare('DELETE FROM push_tokens WHERE uid = ?').run(uid);
    else this.db.prepare('DELETE FROM push_tokens WHERE uid = ? AND token = ?').run(uid, token);
  }

  addMedia(id: string, owner: string, size: number, now: number) {
    this.db.prepare('INSERT INTO media (id, owner_uid, size, created_at) VALUES (?, ?, ?, ?)').run(id, owner, size, now);
  }

  media(id: string): { id: string; owner: string; size: number; createdAt: number } | undefined {
    const r = this.db.prepare('SELECT * FROM media WHERE id = ?').get(id) as Record<string, unknown> | undefined;
    return r && { id: r.id as string, owner: r.owner_uid as string, size: Number(r.size), createdAt: Number(r.created_at) };
  }

  /** Bytes a user uploaded in the last 7 days (their share of the disk). */
  mediaBytes(owner: string): number {
    return Number((this.db.prepare('SELECT COALESCE(SUM(size), 0) AS n FROM media WHERE owner_uid = ?').get(owner) as { n: number }).n);
  }

  /** Removes media rows older than 7 days and returns their ids, so the files can be deleted. */
  expireMedia(now: number): string[] {
    return this.tx(() => {
      const ids = (this.db.prepare('SELECT id FROM media WHERE created_at < ?').all(now - KEEP_MS) as { id: string }[]).map((r) => r.id);
      this.db.prepare('DELETE FROM media WHERE created_at < ?').run(now - KEEP_MS);
      return ids;
    });
  }
}

function row(r: Record<string, unknown>): Envelope {
  return { id: r.id as string, from: r.from_uid as string, to: r.to_uid as string, clientId: r.client_id as string, body: r.body as string, sentAt: Number(r.sent_at) };
}
