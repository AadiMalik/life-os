import { test } from 'node:test';
import assert from 'node:assert/strict';
import { exportPKCS8, generateKeyPair, decodeJwt } from 'jose';
import { fcmPusher, type PushResult } from '../src/push.ts';
import { WAKE_GAP_MS } from '../src/app.ts';
import { b64, call, Phone, start } from './helpers.ts';

const TOKEN = 'fcm-token-' + 'x'.repeat(40);

function fakePusher(result: PushResult = 'ok') {
  const woken: string[] = [];
  return { woken, push: { wake: async (t: string) => { woken.push(t); return result; } } };
}

const settle = () => new Promise((r) => setTimeout(r, 30));

test('a waiting message wakes an offline phone once; an online phone is not pushed', async () => {
  const f = fakePusher();
  const r = await start({ push: f.push });
  try {
    assert.equal((await call(r, 'bilal', 'PUT', '/v1/push', { token: 'short' })).status, 400);
    assert.equal((await call(r, 'bilal', 'PUT', '/v1/push', { token: TOKEN })).status, 200);
    const a = await Phone.open(r, 'ayesha');
    await a.waitFor((m) => m.type === 'ready');
    a.send({ type: 'send', id: 'm1', to: 'bilal', body: b64('x') });
    a.send({ type: 'send', id: 'm2', to: 'bilal', body: b64('y') });
    await a.waitFor((m) => m.type === 'sent' && m.id === 'm2');
    await settle();
    assert.deepEqual(f.woken, [TOKEN]); // two messages, one push

    r.clock.t += WAKE_GAP_MS + 1;
    a.send({ type: 'send', id: 'm3', to: 'bilal', body: b64('z') });
    await a.waitFor((m) => m.type === 'sent' && m.id === 'm3');
    await settle();
    assert.equal(f.woken.length, 2);

    const b = await Phone.open(r, 'bilal');
    await b.waitFor((m) => m.type === 'msg' && m.id !== undefined);
    a.send({ type: 'send', id: 'm4', to: 'bilal', body: b64('w') });
    await b.waitFor((m) => m.type === 'msg' && Buffer.from(m.body, 'base64').toString() === 'w');
    assert.equal(f.woken.length, 2); // online: delivered on the socket, no push
    a.close(); b.close();
  } finally { await r.app.close(); }
});

test('a dead token is forgotten; signing out or deleting the account removes it', async () => {
  const f = fakePusher('gone');
  const r = await start({ push: f.push });
  try {
    await call(r, 'bilal', 'PUT', '/v1/push', { token: TOKEN });
    const a = await Phone.open(r, 'ayesha');
    await a.waitFor((m) => m.type === 'ready');
    a.send({ type: 'send', id: 'm1', to: 'bilal', body: b64('x') });
    await a.waitFor((m) => m.type === 'sent');
    await settle();
    assert.equal(r.app.store.pushToken('bilal'), undefined);

    await call(r, 'bilal', 'PUT', '/v1/push', { token: TOKEN });
    await call(r, 'bilal', 'DELETE', '/v1/push');
    assert.equal(r.app.store.pushToken('bilal'), undefined);
    await call(r, 'bilal', 'PUT', '/v1/push', { token: TOKEN });
    await call(r, 'bilal', 'DELETE', '/v1/account');
    assert.equal(r.app.store.pushToken('bilal'), undefined);
    a.close();
  } finally { await r.app.close(); }
});

test('FCM v1: service-account sign-in is cached and the push carries no content', async () => {
  const { privateKey } = await generateKeyPair('RS256', { extractable: true });
  const sa = { project_id: 'p1', client_email: 'sa@p1.iam.gserviceaccount.com', private_key: await exportPKCS8(privateKey) };
  const calls: { url: string; body: string; auth?: string }[] = [];
  let reply = { status: 200, text: '{}' };
  const fetchFn = (async (url: string, init: RequestInit) => {
    calls.push({ url, body: String(init.body), auth: (init.headers as Record<string, string>).authorization });
    if (url.includes('oauth2')) return new Response(JSON.stringify({ access_token: 'AT', expires_in: 3600 }), { status: 200 });
    return new Response(reply.text, { status: reply.status });
  }) as typeof fetch;
  const p = fcmPusher(sa, fetchFn);
  assert.equal(await p.wake('tok1'), 'ok');
  assert.equal(await p.wake('tok2'), 'ok');
  assert.equal(calls.filter((c) => c.url.includes('oauth2')).length, 1);
  const assertion = new URLSearchParams(calls[0].body).get('assertion')!;
  assert.equal(decodeJwt(assertion).iss, sa.client_email);
  const send = calls[1];
  assert.equal(send.url, 'https://fcm.googleapis.com/v1/projects/p1/messages:send');
  assert.equal(send.auth, 'Bearer AT');
  assert.deepEqual(JSON.parse(send.body).message.data, { type: 'wake' });
  reply = { status: 404, text: '{"error":{"status":"NOT_FOUND","details":[{"errorCode":"UNREGISTERED"}]}}' };
  assert.equal(await p.wake('tok3'), 'gone');
  reply = { status: 503, text: 'busy' };
  assert.equal(await p.wake('tok4'), 'error');
});
