import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createHmac } from 'node:crypto';
import { iceServers, turnFromEnv, PUBLIC_STUN } from '../src/turn.ts';
import { call, start } from './helpers.ts';

test('without coturn, calls get public STUN only', async () => {
  const r = await start();
  try {
    const res = await call(r, 'ayesha', 'GET', '/v1/turn');
    assert.equal(res.status, 200);
    assert.deepEqual(res.body.iceServers, [{ urls: PUBLIC_STUN }]);
    assert.equal((await call(r, null, 'GET', '/v1/turn')).status, 401);
  } finally { await r.app.close(); }
});

test('with coturn, short-lived credentials coturn can check with the shared secret', async () => {
  const turn = { secret: 's3cret', urls: ['turn:turn.example.com:3478'] };
  const r = await start({ turn });
  try {
    const res = await call(r, 'ayesha', 'GET', '/v1/turn');
    const t = res.body.iceServers[1];
    assert.deepEqual(t.urls, turn.urls);
    const [expiry, uid] = t.username.split(':');
    assert.equal(uid, 'ayesha');
    assert.ok(Number(expiry) > Date.now() / 1000 + 3600);
    assert.equal(t.credential, createHmac('sha1', 's3cret').update(t.username).digest('base64'));
  } finally { await r.app.close(); }
});

test('TURN settings come from the environment', () => {
  assert.equal(turnFromEnv({}), undefined);
  assert.equal(turnFromEnv({ TURN_SECRET: 'x' }), undefined);
  assert.deepEqual(turnFromEnv({ TURN_SECRET: 'x', TURN_URLS: 'turn:a:3478, turns:a:5349' }), { secret: 'x', urls: ['turn:a:3478', 'turns:a:5349'] });
  assert.equal(iceServers('u', 0, { secret: 'x', urls: ['turn:a'], ttlSec: 60 }).iceServers[1].username, '60:u');
});
