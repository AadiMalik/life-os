import assert from 'node:assert/strict';
import { test } from 'node:test';
import { DAY_MS, emailHash, MAX_ONE_TIME_KEYS, Store } from '../src/store.ts';

const T = 1_800_000_000_000;

test('email hash is sha256 of the trimmed lower-case email', () => {
  assert.equal(emailHash('  Ayesha@Example.COM '), emailHash('ayesha@example.com'));
  assert.match(emailHash('a@b.c'), /^[0-9a-f]{64}$/);
});

test('only verified emails can be found, and never yourself', () => {
  const s = new Store();
  s.signIn('a', 'Ayesha', 'ayesha@example.com', T);
  s.signIn('b', 'Bilal', undefined, T);
  s.signIn('c', 'Sara', 'sara@example.com', T);
  const found = s.matchEmails('c', [emailHash('ayesha@example.com'), emailHash('bilal@example.com'), emailHash('sara@example.com')]);
  assert.deepEqual(found, [{ emailHash: emailHash('ayesha@example.com'), uid: 'a', name: 'Ayesha' }]);
  // Signing in again keeps the chosen name.
  s.setName('a', 'Ayesha K');
  s.signIn('a', 'Other', 'ayesha@example.com', T + 1);
  assert.equal(s.user('a')!.name, 'Ayesha K');
});

test('a key bundle hands out each one-time key once', () => {
  const s = new Store();
  s.signIn('a', 'A', undefined, T);
  s.putKeys('a', 7, 'IDKEY', { id: 1, key: 'SPK', signature: 'SIG' }, [{ id: 10, key: 'K10' }, { id: 11, key: 'K11' }], T);
  assert.equal(s.takeBundle('a')!.oneTimePreKey!.id, 10);
  assert.equal(s.takeBundle('a')!.oneTimePreKey!.id, 11);
  const last = s.takeBundle('a')!;
  assert.equal(last.oneTimePreKey, undefined);
  assert.deepEqual(last.signedPreKey, { id: 1, key: 'SPK', signature: 'SIG' });
  assert.equal(s.takeBundle('nobody'), undefined);
});

test('one-time keys are capped', () => {
  const s = new Store();
  s.signIn('a', 'A', undefined, T);
  s.addOneTimeKeys('a', Array.from({ length: 150 }, (_, i) => ({ id: i, key: 'K' })));
  s.addOneTimeKeys('a', Array.from({ length: 150 }, (_, i) => ({ id: 1000 + i, key: 'K' })));
  assert.equal(s.oneTimeCount('a'), MAX_ONE_TIME_KEYS);
});

test('messages: same client id stored once, only the recipient acks, 7-day deletion', () => {
  const s = new Store();
  const first = s.enqueue('a', 'b', 'c1', 'Ym9keQ==', T);
  const again = s.enqueue('a', 'b', 'c1', 'Ym9keQ==', T + 5);
  assert.equal(again.duplicate, true);
  assert.equal(again.envelope.id, first.envelope.id);
  s.enqueue('a', 'b', 'c2', 'Mg==', T + 1);
  assert.equal(s.ack('a', [first.envelope.id]), 0); // the sender cannot delete it
  assert.equal(s.ack('b', [first.envelope.id]), 1);
  assert.deepEqual(s.pending('b').map((e) => e.clientId), ['c2']);
  s.enqueue('a', 'b', 'c3', 'Mw==', T + 6 * DAY_MS);
  assert.equal(s.deleteExpired(T + 7 * DAY_MS + 2), 1);
  assert.deepEqual(s.pending('b').map((e) => e.clientId), ['c3']);
});
