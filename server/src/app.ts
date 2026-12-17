import { createServer, type IncomingMessage, type Server, type ServerResponse } from 'node:http';
import { WebSocketServer, WebSocket, type RawData } from 'ws';
import { bearer, type Identity, type Verifier } from './auth.ts';
import { RateLimit } from './limits.ts';
import { MediaFiles } from './media.ts';
import type { Pusher } from './push.ts';
import { DAY_MS, Store, type Envelope, type OneTimeKey } from './store.ts';
import { randomUUID } from 'node:crypto';
import { iceServers, type TurnConfig } from './turn.ts';
import { BODY_LEN, isB64, isClientId, isHash, isKeyId, isUid, KEY_LEN, SIG_LEN } from './validate.ts';

export type AppOptions = { store: Store; verify: Verifier; media: MediaFiles; push?: Pusher; turn?: TurnConfig; now?: () => number; log?: (msg: string) => void };

/** One encrypted photo, video, voice note or file. */
export const MAX_MEDIA = 25 * 1024 * 1024;
/** What one user may have stored at a time (everything goes after 7 days). */
export const MEDIA_QUOTA = 1024 * 1024 * 1024;

export type Swept = { messages: number; media: number };

/** The whole service: JSON over HTTPS for keys, contacts and profile; one WebSocket per phone for messages. */
export type App = { server: Server; store: Store; cleanup: () => Swept; close: () => Promise<void> };

class HttpError extends Error {
  readonly status: number;
  constructor(status: number, message: string) { super(message); this.status = status; }
}

const MAX_JSON = 256 * 1024;
const HELLO_TIMEOUT_MS = 10_000;
export const WAKE_GAP_MS = 20_000;
const PUSH_TOKEN = /^[A-Za-z0-9:_-]{20,4096}$/;
/** Written straight to the response (a media download). */
const STREAMED = Symbol('streamed');

export function createApp(opts: AppOptions): App {
  const { store, verify, media } = opts;
  const now = opts.now ?? Date.now;
  const log = opts.log ?? (() => {});
  /** Open sockets per user (a user may have the app open on more than one phone). */
  const sockets = new Map<string, Set<WebSocket>>();
  const sendLimit = new RateLimit(120, 60_000);
  const matchLimit = new RateLimit(20, 60 * 60_000);
  const bundleLimit = new RateLimit(60, 60 * 60_000);
  const uploadLimit = new RateLimit(300, 60 * 60_000);
  /** When each offline user was last woken: one push per [WAKE_GAP_MS] is enough to bring the phone online. */
  const lastWake = new Map<string, number>();

  async function identity(req: IncomingMessage, register = true): Promise<Identity> {
    const token = bearer(req.headers.authorization);
    if (!token) throw new HttpError(401, 'sign in first');
    try {
      const id = await verify(token);
      if (register) store.signIn(id.uid, id.name, id.emailVerified ? id.email : undefined, now());
      return id;
    } catch (e) {
      if (e instanceof HttpError) throw e;
      throw new HttpError(401, 'sign-in expired or not valid');
    }
  }

  async function json(req: IncomingMessage): Promise<Record<string, unknown>> {
    let size = 0;
    const chunks: Buffer[] = [];
    for await (const c of req) {
      size += (c as Buffer).length;
      if (size > MAX_JSON) throw new HttpError(413, 'too large');
      chunks.push(c as Buffer);
    }
    try {
      const v = JSON.parse(Buffer.concat(chunks).toString('utf8'));
      if (v && typeof v === 'object' && !Array.isArray(v)) return v as Record<string, unknown>;
    } catch { /* fall through */ }
    throw new HttpError(400, 'send a JSON object');
  }

  function oneTimeKeys(v: unknown): OneTimeKey[] {
    if (!Array.isArray(v) || v.length > 100) throw new HttpError(400, 'oneTimePreKeys: up to 100');
    return v.map((k) => {
      if (!k || !isKeyId(k.id) || !isB64(k.key, KEY_LEN)) throw new HttpError(400, 'bad one-time prekey');
      return { id: k.id, key: k.key };
    });
  }

  async function route(req: IncomingMessage, res: ServerResponse): Promise<unknown> {
    const url = new URL(req.url ?? '/', 'http://local');
    const path = url.pathname;
    const method = req.method ?? 'GET';
    if (path === '/health') return { ok: true };

    if (path === '/v1/account' && method === 'DELETE') {
      const me = await identity(req, false);
      for (const id of store.deleteAccount(me.uid)) media.remove(id);
      for (const ws of sockets.get(me.uid) ?? []) ws.close(4004, 'account deleted');
      sockets.delete(me.uid);
      return { ok: true };
    }
    const me = await identity(req);
    if (path === '/v1/me' && method === 'GET') {
      const u = store.user(me.uid)!;
      return { uid: u.uid, name: u.name, discoverable: u.emailHash !== null, oneTimePreKeys: store.oneTimeCount(me.uid) };
    }
    // Where calls find each other: public STUN, plus short-lived TURN credentials when coturn is set up.
    if (path === '/v1/turn' && method === 'GET') return iceServers(me.uid, now(), opts.turn);
    if (path === '/v1/push' && method === 'PUT') {
      const b = await json(req);
      if (typeof b.token !== 'string' || !PUSH_TOKEN.test(b.token)) throw new HttpError(400, 'token: an FCM registration token');
      store.setPushToken(me.uid, b.token, now());
      return { ok: true };
    }
    if (path === '/v1/push' && method === 'DELETE') {
      store.clearPushToken(me.uid);
      return { ok: true };
    }
    if (path === '/v1/profile' && method === 'PUT') {
      const b = await json(req);
      if (typeof b.name !== 'string' || b.name.trim().length === 0 || b.name.length > 60) throw new HttpError(400, 'name: 1 to 60 characters');
      store.setName(me.uid, b.name.trim());
      return { ok: true };
    }
    if (path === '/v1/keys' && method === 'PUT') {
      const b = await json(req);
      const s = b.signedPreKey as Record<string, unknown> | undefined;
      if (!isKeyId(b.registrationId) || !isB64(b.identityKey, KEY_LEN) || !s || !isKeyId(s.id) || !isB64(s.key, KEY_LEN) || !isB64(s.signature, SIG_LEN)) {
        throw new HttpError(400, 'need registrationId, identityKey and signedPreKey {id, key, signature}');
      }
      const otk = b.oneTimePreKeys === undefined ? undefined : oneTimeKeys(b.oneTimePreKeys);
      store.putKeys(me.uid, b.registrationId, b.identityKey, { id: s.id, key: s.key, signature: s.signature }, otk, now());
      return { ok: true, oneTimePreKeys: store.oneTimeCount(me.uid) };
    }
    if (path === '/v1/keys/one-time' && method === 'POST') {
      const b = await json(req);
      store.addOneTimeKeys(me.uid, oneTimeKeys(b.oneTimePreKeys));
      return { ok: true, oneTimePreKeys: store.oneTimeCount(me.uid) };
    }
    const keyMatch = /^\/v1\/keys\/([^/]+)$/.exec(path);
    if (keyMatch && method === 'GET') {
      const uid = decodeURIComponent(keyMatch[1]);
      if (!isUid(uid)) throw new HttpError(400, 'bad user id');
      if (!bundleLimit.take(me.uid, now())) throw new HttpError(429, 'slow down');
      const bundle = store.takeBundle(uid);
      if (!bundle) throw new HttpError(404, 'that user has not set up chat yet');
      return bundle;
    }
    const userMatch = /^\/v1\/users\/([^/]+)$/.exec(path);
    if (userMatch && method === 'GET') {
      const u = store.user(decodeURIComponent(userMatch[1]));
      if (!u) throw new HttpError(404, 'no such user');
      return { uid: u.uid, name: u.name };
    }
    if (path === '/v1/media' && method === 'POST') {
      const declared = Number(req.headers['content-length'] ?? 0);
      if (declared > MAX_MEDIA) throw new HttpError(413, 'up to 25 MB a file');
      if (!uploadLimit.take(me.uid, now())) throw new HttpError(429, 'slow down');
      if (store.mediaBytes(me.uid) + declared > MEDIA_QUOTA) throw new HttpError(413, 'storage full for now; files are deleted after 7 days');
      const id = randomUUID();
      const size = await media.save(id, req, MAX_MEDIA);
      if (size < 0) { req.destroy(); throw new HttpError(413, 'up to 25 MB a file'); }
      if (size === 0) { media.remove(id); throw new HttpError(400, 'empty file'); }
      store.addMedia(id, me.uid, size, now());
      return { id, size, expiresAt: now() + 7 * DAY_MS };
    }
    const mediaMatch = /^\/v1\/media\/([0-9a-f-]{36})$/.exec(path);
    if (mediaMatch && method === 'GET') {
      const m = store.media(mediaMatch[1]);
      if (!m) throw new HttpError(404, 'gone (files are kept 7 days)');
      res.writeHead(200, { 'content-type': 'application/octet-stream', 'content-length': m.size, 'cache-control': 'no-store' });
      media.open(m.id).on('error', () => res.destroy()).pipe(res);
      return STREAMED;
    }
    if (path === '/v1/contacts/match' && method === 'POST') {
      const b = await json(req);
      const hashes = b.emailHashes;
      if (!Array.isArray(hashes) || hashes.length > 1000 || !hashes.every(isHash)) throw new HttpError(400, 'emailHashes: up to 1000 sha256 hex strings');
      if (!matchLimit.take(me.uid, now())) throw new HttpError(429, 'slow down');
      return { matches: store.matchEmails(me.uid, [...new Set(hashes as string[])]) };
    }
    throw new HttpError(404, 'not found');
  }

  const server = createServer((req, res) => {
    route(req, res).then(
      (body) => { if (body !== STREAMED) send(res, 200, body); },
      (e: unknown) => {
        if (e instanceof HttpError) { if (!res.headersSent && !res.destroyed) send(res, e.status, { error: e.message }); }
        else { log(`error ${req.method} ${req.url}: ${(e as Error)?.stack ?? e}`); send(res, 500, { error: 'server error' }); }
      },
    );
  });

  // ---- WebSocket relay ----
  const wss = new WebSocketServer({ noServer: true, maxPayload: BODY_LEN + 4096 });
  server.on('upgrade', (req, socket, head) => {
    if (new URL(req.url ?? '/', 'http://local').pathname !== '/v1/ws') { socket.destroy(); return; }
    wss.handleUpgrade(req, socket, head, (ws) => connection(ws));
  });

  /** The recipient's phone is not connected: a content-free push makes it connect and fetch. */
  function wake(uid: string) {
    const pusher = opts.push;
    const token = pusher && store.pushToken(uid);
    if (!pusher || !token) return;
    const t = now();
    if (t - (lastWake.get(uid) ?? -Infinity) < WAKE_GAP_MS) return;
    lastWake.set(uid, t);
    pusher.wake(token).then((r) => {
      if (r === 'gone') store.clearPushToken(uid, token);
      else if (r === 'error') { lastWake.delete(uid); log(`push to ${uid} failed`); }
    }, () => lastWake.delete(uid));
  }

  function deliver(e: Envelope) {
    const open = sockets.get(e.to);
    if (!open || open.size === 0) { wake(e.to); return; }
    for (const ws of open) push(ws, { type: 'msg', id: e.id, from: e.from, sentAt: e.sentAt, body: e.body });
  }

  function connection(ws: WebSocket) {
    let uid: string | undefined;
    const timer = setTimeout(() => ws.close(4001, 'say hello first'), HELLO_TIMEOUT_MS);
    ws.on('close', () => {
      clearTimeout(timer);
      if (uid) { const set = sockets.get(uid); set?.delete(ws); if (set?.size === 0) sockets.delete(uid); }
    });
    ws.on('message', (raw: RawData) => {
      let m: Record<string, unknown>;
      try { m = JSON.parse(raw.toString()); } catch { push(ws, { type: 'error', error: 'send JSON' }); return; }
      if (!uid) {
        if (m.type !== 'hello' || typeof m.token !== 'string') { ws.close(4001, 'say hello first'); return; }
        verify(m.token).then((id) => {
          if (ws.readyState !== WebSocket.OPEN) return;
          clearTimeout(timer);
          uid = id.uid;
          store.signIn(id.uid, id.name, id.emailVerified ? id.email : undefined, now());
          if (!sockets.has(uid)) sockets.set(uid, new Set());
          sockets.get(uid)!.add(ws);
          lastWake.delete(uid);
          push(ws, { type: 'ready', uid });
          for (const e of store.pending(uid)) push(ws, { type: 'msg', id: e.id, from: e.from, sentAt: e.sentAt, body: e.body });
        }, () => ws.close(4003, 'sign-in expired or not valid'));
        return;
      }
      handle(uid, ws, m);
    });
  }

  function handle(uid: string, ws: WebSocket, m: Record<string, unknown>) {
    switch (m.type) {
      case 'send': {
        if (!isClientId(m.id) || !isUid(m.to) || !isB64(m.body, BODY_LEN)) { push(ws, { type: 'error', id: m.id, error: 'need id, to and a base64 body' }); return; }
        if (!store.user(m.to)) { push(ws, { type: 'error', id: m.id, error: 'no such user' }); return; }
        if (!sendLimit.take(uid, now())) { push(ws, { type: 'error', id: m.id, error: 'slow down' }); return; }
        const { envelope, duplicate } = store.enqueue(uid, m.to, m.id, m.body, now());
        push(ws, { type: 'sent', id: m.id, serverId: envelope.id, sentAt: envelope.sentAt });
        if (!duplicate) deliver(envelope);
        return;
      }
      case 'ack': {
        const ids = Array.isArray(m.ids) ? m.ids.filter((x): x is string => typeof x === 'string').slice(0, 500) : [];
        store.ack(uid, ids);
        return;
      }
      case 'ping': push(ws, { type: 'pong' }); return;
      default: push(ws, { type: 'error', error: 'unknown type' });
    }
  }

  return {
    server,
    store,
    cleanup: () => {
      const messages = store.deleteExpired(now());
      const gone = store.expireMedia(now());
      for (const id of gone) media.remove(id);
      media.removeStray((id) => store.media(id) !== undefined, now() - DAY_MS);
      return { messages, media: gone.length };
    },
    close: () => new Promise<void>((resolve) => {
      for (const ws of wss.clients) ws.terminate();
      wss.close();
      server.close(() => resolve());
    }),
  };
}

function send(res: ServerResponse, status: number, body: unknown) {
  const text = JSON.stringify(body);
  res.writeHead(status, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' });
  res.end(text);
}

function push(ws: WebSocket, msg: unknown) {
  if (ws.readyState === WebSocket.OPEN) ws.send(JSON.stringify(msg));
}
