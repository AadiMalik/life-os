import assert from 'node:assert/strict';
import { after, before, test } from 'node:test';
import { emailHash } from '../src/store.ts';
import { b64, call, Phone, start, type Running } from './helpers.ts';

let r: Running;
before(async () => { r = await start(); });
after(async () => { await r.app.close(); });

test('health needs no sign-in; everything else does', async () => {
  assert.equal((await call(r, null, 'GET', '/health')).status, 200);
  assert.equal((await call(r, null, 'GET', '/v1/me')).status, 401);
  const res = await fetch(r.base + '/v1/me', { headers: { authorization: 'Bearer not-a-token' } });
  assert.equal(res.status, 401);
});

test('profile and contact matching by email hash', async () => {
  const me = await call(r, 'ayesha', 'GET', '/v1/me');
  assert.deepEqual(me.body, { uid: 'ayesha', name: 'AYESHA', discoverable: true, oneTimePreKeys: 0 });
  assert.equal((await call(r, 'ayesha', 'PUT', '/v1/profile', { name: 'Ayesha Khan' })).status, 200);
  assert.equal((await call(r, 'ayesha', 'PUT', '/v1/profile', { name: '' })).status, 400);
  await call(r, 'bilal', 'GET', '/v1/me');
  const m = await call(r, 'bilal', 'POST', '/v1/contacts/match', { emailHashes: [emailHash('ayesha@example.com'), emailHash('nobody@example.com')] });
  assert.deepEqual(m.body.matches, [{ emailHash: emailHash('ayesha@example.com'), uid: 'ayesha', name: 'Ayesha Khan' }]);
  assert.equal((await call(r, 'bilal', 'POST', '/v1/contacts/match', { emailHashes: ['not-a-hash'] })).status, 400);
});

test('keys: upload, fetch a bundle, top up', async () => {
  const keys = { registrationId: 42, identityKey: b64('identity'), signedPreKey: { id: 1, key: b64('signed'), signature: b64('sig') }, oneTimePreKeys: [{ id: 1, key: b64('one') }] };
  const up = await call(r, 'sara', 'PUT', '/v1/keys', keys);
  assert.deepEqual(up.body, { ok: true, oneTimePreKeys: 1 });
  const bundle = await call(r, 'bilal', 'GET', '/v1/keys/sara');
  assert.equal(bundle.body.identityKey, b64('identity'));
  assert.deepEqual(bundle.body.oneTimePreKey, { id: 1, key: b64('one') });
  assert.equal((await call(r, 'bilal', 'GET', '/v1/keys/sara')).body.oneTimePreKey, undefined);
  assert.equal((await call(r, 'sara', 'POST', '/v1/keys/one-time', { oneTimePreKeys: [{ id: 2, key: b64('two') }] })).body.oneTimePreKeys, 1);
  assert.equal((await call(r, 'bilal', 'GET', '/v1/keys/nobody')).status, 404);
  assert.equal((await call(r, 'sara', 'PUT', '/v1/keys', { ...keys, identityKey: 'not base64!' })).status, 400);
});

test('messages reach an online phone, wait for an offline one, and go when acked', async () => {
  const a = await Phone.open(r, 'amir');
  await a.waitFor((m) => m.type === 'ready');
  const b = await Phone.open(r, 'bano');
  await b.waitFor((m) => m.type === 'ready');

  a.send({ type: 'send', id: 'm1', to: 'bano', body: b64('ciphertext 1') });
  assert.equal((await a.waitFor((m) => m.type === 'sent' && m.id === 'm1')).type, 'sent');
  const got = await b.waitFor((m) => m.type === 'msg');
  assert.deepEqual([got.from, Buffer.from(got.body, 'base64').toString()], ['amir', 'ciphertext 1']);
  b.send({ type: 'ack', ids: [got.id] });
  b.close();
  await b.waitClosed();

  a.send({ type: 'send', id: 'm2', to: 'bano', body: b64('while away') });
  await a.waitFor((m) => m.type === 'sent' && m.id === 'm2');
  // Sending the same id again does not deliver twice.
  a.send({ type: 'send', id: 'm2', to: 'bano', body: b64('while away') });
  await new Promise((res) => setTimeout(res, 50));
  assert.equal(r.app.store.pending('bano').length, 1);

  const b2 = await Phone.open(r, 'bano');
  const queued = await b2.waitFor((m) => m.type === 'msg');
  assert.equal(Buffer.from(queued.body, 'base64').toString(), 'while away');
  b2.send({ type: 'ack', ids: [queued.id] });
  await new Promise((res) => setTimeout(res, 50));
  assert.equal(r.app.store.pending('bano').length, 0);
  a.close(); b2.close();
});

test('bad sockets: no hello, bad token, unknown recipient', async () => {
  const p = await Phone.open(r, 'x', 'not-a-token');
  assert.equal(await p.waitClosed(), 4003);
  const a = await Phone.open(r, 'amir');
  await a.waitFor((m) => m.type === 'ready');
  a.send({ type: 'send', id: 'z1', to: 'ghost', body: b64('hi') });
  assert.equal((await a.waitFor((m) => m.type === 'error')).error, 'no such user');
  a.send({ type: 'send', id: 'z2', to: 'bano', body: '???' });
  assert.match((await a.waitFor((m) => m.type === 'error' && m.id === 'z2')).error, /base64/);
  a.close();
});

test('media: upload encrypted bytes, download them, size limit', async () => {
  const auth = { authorization: `Bearer ${await r.token('amir')}` };
  const bytes = Buffer.from(Array.from({ length: 5000 }, (_, i) => i % 256));
  const up = await fetch(r.base + '/v1/media', { method: 'POST', headers: { ...auth, 'content-type': 'application/octet-stream' }, body: bytes });
  const { id, size } = await up.json() as { id: string; size: number };
  assert.equal(size, 5000);
  const down = await fetch(`${r.base}/v1/media/${id}`, { headers: { authorization: `Bearer ${await r.token('bano')}` } });
  assert.deepEqual(Buffer.from(await down.arrayBuffer()), bytes);
  assert.equal((await fetch(`${r.base}/v1/media/${id}`)).status, 401);
  const big = await fetch(r.base + '/v1/media', { method: 'POST', headers: { ...auth, 'content-length': String(26 * 1024 * 1024) }, body: Buffer.alloc(10) }).catch(() => null);
  assert.ok(big === null || big.status === 413);
  assert.equal((await fetch(r.base + '/v1/media', { method: 'POST', headers: auth, body: Buffer.alloc(0) })).status, 400);
});

test('the 7-day sweep deletes old messages and files', async () => {
  r.app.store.enqueue('amir', 'bano', 'old', b64('old'), r.clock.t);
  const auth = { authorization: `Bearer ${await r.token('amir')}` };
  const { id } = await (await fetch(r.base + '/v1/media', { method: 'POST', headers: auth, body: Buffer.from('enc') })).json() as { id: string };
  const { readdirSync, writeFileSync, utimesSync } = await import('node:fs');
  const stray = `${r.media.dir}/stray-upload`;
  writeFileSync(stray, 'x');
  utimesSync(stray, new Date(0), new Date(0));
  r.clock.t += 8 * 24 * 3600 * 1000;
  const swept = r.app.cleanup();
  assert.ok(swept.messages >= 1 && swept.media >= 1);
  assert.equal(r.app.store.pending('bano').length, 0);
  assert.equal(r.app.store.media(id), undefined);
  assert.equal(readdirSync(r.media.dir).length, 0);
  assert.equal((await fetch(`${r.base}/v1/media/${id}`, { headers: auth })).status, 404);
});

test('deleting an account removes the profile, keys, messages both ways and media; repeatable', async () => {
  await call(r, 'gone', 'PUT', '/v1/keys', { registrationId: 1, identityKey: b64('i'), signedPreKey: { id: 1, key: b64('s'), signature: b64('g') }, oneTimePreKeys: [{ id: 1, key: b64('o') }] });
  await call(r, 'stay', 'GET', '/v1/me');
  r.app.store.enqueue('gone', 'stay', 'g1', b64('from gone'), r.clock.t);
  r.app.store.enqueue('stay', 'gone', 's1', b64('to gone'), r.clock.t);
  const auth = { authorization: `Bearer ${await r.token('gone')}` };
  const { id } = await (await fetch(r.base + '/v1/media', { method: 'POST', headers: auth, body: Buffer.from('enc') })).json() as { id: string };
  const phone = await Phone.open(r, 'gone');
  await phone.waitFor((m) => m.type === 'ready');
  // Its message to "gone" was delivered on connect; it is still on the server until acked.

  assert.equal((await call(r, 'gone', 'DELETE', '/v1/account')).status, 200);
  assert.equal(await phone.waitClosed(), 4004);
  assert.equal(r.app.store.user('gone'), undefined);
  assert.equal(r.app.store.takeBundle('gone'), undefined);
  assert.equal(r.app.store.pending('stay').length, 0);
  assert.equal(r.app.store.pending('gone').length, 0);
  assert.equal(r.app.store.media(id), undefined);
  assert.equal((await fetch(`${r.base}/v1/media/${id}`, { headers: { authorization: `Bearer ${await r.token('stay')}` } })).status, 404);
  assert.equal((await call(r, 'gone', 'DELETE', '/v1/account')).status, 200);
  assert.equal(r.app.store.user('gone'), undefined);
  assert.equal((await call(r, 'gone', 'DELETE', '/v1/account').then(() => call(r, null, 'DELETE', '/v1/account'))).status, 401);
});
