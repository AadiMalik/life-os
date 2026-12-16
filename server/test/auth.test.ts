import assert from 'node:assert/strict';
import { test } from 'node:test';
import { bearer } from '../src/auth.ts';
import { tokenMaker } from './helpers.ts';

test('a Firebase-shaped token for this project is accepted', async () => {
  const t = await tokenMaker();
  const id = await t.verify(await t.token('u1', { email: 'a@b.com', email_verified: true, name: 'Ayesha' }));
  assert.deepEqual(id, { uid: 'u1', email: 'a@b.com', emailVerified: true, name: 'Ayesha' });
});

test('other projects, other issuers, expired and unsigned tokens are refused', async () => {
  const t = await tokenMaker();
  await assert.rejects(t.verify(await t.token('u1', {}, { aud: 'someone-else' })));
  await assert.rejects(t.verify(await t.token('u1', {}, { iss: 'https://evil.example' })));
  await assert.rejects(t.verify(await t.token('u1', {}, { exp: Math.floor(Date.now() / 1000) - 3600 })));
  const [h, p] = (await t.token('u1')).split('.');
  await assert.rejects(t.verify(`${h}.${p}.`));
  const other = await tokenMaker();
  await assert.rejects(t.verify(await other.token('u1')));
});

test('bearer header', () => {
  assert.equal(bearer('Bearer abc.def'), 'abc.def');
  assert.equal(bearer('Basic abc'), undefined);
  assert.equal(bearer(undefined), undefined);
});
