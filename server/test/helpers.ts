import { createLocalJWKSet, exportJWK, generateKeyPair, SignJWT } from 'jose';
import type { AddressInfo } from 'node:net';
import { WebSocket } from 'ws';
import { createApp, type App } from '../src/app.ts';
import { firebaseVerifier } from '../src/auth.ts';
import { Store } from '../src/store.ts';
import { MediaFiles } from '../src/media.ts';
import { mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

export const PROJECT = 'test-project';

/** A stand-in for Google's signing keys, so tests make real Firebase-shaped tokens offline. */
export async function tokenMaker() {
  const { publicKey, privateKey } = await generateKeyPair('RS256');
  const jwk = { ...(await exportJWK(publicKey)), kid: 'k1', alg: 'RS256', use: 'sig' };
  const keys = createLocalJWKSet({ keys: [jwk] });
  async function token(uid: string, claims: Record<string, unknown> = {}, opts: { aud?: string; iss?: string; exp?: number } = {}) {
    const now = Math.floor(Date.now() / 1000);
    return new SignJWT({ auth_time: now - 10, ...claims })
      .setProtectedHeader({ alg: 'RS256', kid: 'k1' })
      .setIssuer(opts.iss ?? `https://securetoken.google.com/${PROJECT}`)
      .setAudience(opts.aud ?? PROJECT)
      .setSubject(uid)
      .setIssuedAt(now - 10)
      .setExpirationTime(opts.exp ?? now + 3600)
      .sign(privateKey);
  }
  return { keys, token, verify: firebaseVerifier(PROJECT, keys) };
}

export type Running = { app: App; base: string; ws: string; token: (uid: string, claims?: Record<string, unknown>) => Promise<string>; clock: { t: number }; media: MediaFiles };

export async function start(opts: { push?: import('../src/push.ts').Pusher; turn?: import('../src/turn.ts').TurnConfig } = {}): Promise<Running> {
  const t = await tokenMaker();
  const clock = { t: Date.now() };
  const media = new MediaFiles(mkdtempSync(join(tmpdir(), 'lifeos-media-')));
  const app = createApp({ store: new Store(), verify: t.verify, media, push: opts.push, turn: opts.turn, now: () => clock.t });
  await new Promise<void>((r) => app.server.listen(0, '127.0.0.1', r));
  const port = (app.server.address() as AddressInfo).port;
  return { app, base: `http://127.0.0.1:${port}`, ws: `ws://127.0.0.1:${port}/v1/ws`, token: t.token, clock, media };
}

export async function call(r: Running, uid: string | null, method: string, path: string, body?: unknown) {
  const headers: Record<string, string> = { 'content-type': 'application/json' };
  if (uid) headers.authorization = `Bearer ${await r.token(uid, { email: `${uid}@example.com`, email_verified: true, name: uid.toUpperCase() })}`;
  const res = await fetch(r.base + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  return { status: res.status, body: await res.json() as Record<string, any> };
}

/** A signed-in phone on the socket, collecting what the server pushes. */
export class Phone {
  readonly ws: WebSocket;
  readonly inbox: Record<string, any>[] = [];
  closed?: number;

  private constructor(ws: WebSocket) {
    this.ws = ws;
    ws.on('message', (d) => this.inbox.push(JSON.parse(d.toString())));
    ws.on('close', (code) => { this.closed = code; });
  }

  static async open(r: Running, uid: string, token?: string): Promise<Phone> {
    const ws = new WebSocket(r.ws);
    await new Promise((res, rej) => { ws.once('open', res); ws.once('error', rej); });
    const p = new Phone(ws);
    p.send({ type: 'hello', token: token ?? await r.token(uid) });
    return p;
  }

  send(m: unknown) { this.ws.send(JSON.stringify(m)); }

  async waitFor(pred: (m: Record<string, any>) => boolean, ms = 3000): Promise<Record<string, any>> {
    const end = Date.now() + ms;
    while (Date.now() < end) {
      const hit = this.inbox.find(pred);
      if (hit) return hit;
      await new Promise((r) => setTimeout(r, 10));
    }
    throw new Error('timed out; inbox: ' + JSON.stringify(this.inbox));
  }

  async waitClosed(ms = 3000) {
    const end = Date.now() + ms;
    while (this.closed === undefined && Date.now() < end) await new Promise((r) => setTimeout(r, 10));
    return this.closed;
  }

  close() { this.ws.close(); }
}

export const b64 = (s: string) => Buffer.from(s).toString('base64');
