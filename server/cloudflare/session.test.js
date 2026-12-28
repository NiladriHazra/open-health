import { test, after } from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { DatabaseSync } from 'node:sqlite';
import { generateKeyPair, exportJWK, SignJWT } from 'jose';

const { privateKey, publicKey } = await generateKeyPair('RS256');
const kid = 'offline-test';
const key = { ...await exportJWK(publicKey), kid, alg: 'RS256' };
const original = globalThis.fetch;
globalThis.fetch = async url => {
  assert.equal(String(url), 'https://www.googleapis.com/oauth2/v3/certs');
  return Response.json({ keys: [key] });
};
after(() => { globalThis.fetch = original; });
const { login, account, logout } = await import('./session.js');

const now = Math.floor(Date.now() / 1000);
const claims = {
  iss: 'https://accounts.google.com', aud: 'test.apps.googleusercontent.com', sub: '10010000123456789100',
  iat: now - 60, exp: now + 3540, email: 'test@example.test', email_verified: true, name: 'Test',
};
function signed(overrides = {}, signer = privateKey) {
  return new SignJWT({ ...claims, ...overrides }).setProtectedHeader({ alg: 'RS256', kid }).sign(signer);
}

function fixture(t) {
  const db = new DatabaseSync(':memory:');
  t.after(() => db.close());
  db.exec(readFileSync(new URL('./schema.sql', import.meta.url), 'utf8'));
  const DB = {
    async batch(statements) {
      db.exec('BEGIN');
      try {
        for (const s of statements) await s.run();
        db.exec('COMMIT');
      } catch (error) {
        db.exec('ROLLBACK');
        throw error;
      }
    },
    prepare(sql) {
      const stmt = db.prepare(sql);
      return { bind: (...args) => ({
        first: async () => stmt.get(...args) ?? null,
        run: async () => stmt.run(...args),
      }) };
    },
  };
  return { db, env: { DB, GOOGLE_WEB_CLIENT_ID: 'other, ' + claims.aud } };
}

test('login preserves historical IDs and persists only a hash of the bearer credential', async t => {
  const { db, env } = fixture(t);
  const idToken = await signed();
  const { token, user } = await login(env, idToken);
  assert.match(token, /^ow_[0-9a-f]{64}$/);
  const digest = value => createHash('sha256').update(value).digest('hex');
  assert.deepEqual(user, {
    $id: 'g' + digest(claims.sub).slice(0, 23), name: claims.name, email: claims.email,
    status: true, labels: ['google'],
  });
  assert.deepEqual(await account(env, token), user);
  const row = db.prepare('SELECT * FROM openwatch_sessions').get();
  assert.equal(row.token_hash, digest(token));
  assert.ok(row.expires_at > Date.now());
  for (const raw of [token, idToken, claims.sub]) assert.ok(!JSON.stringify(row).includes(raw));
});

test('logout revokes only the selected session, and expiry works independently of cleanup', async t => {
  const { db, env } = fixture(t);
  const first = await login(env, await signed());
  const second = await login(env, await signed({ iss: 'accounts.google.com' }));
  assert.notEqual(first.token, second.token);
  await logout(env, first.token);
  await logout(env, first.token);
  for (const bad of [first.token, null, 42, 'ow_', 'ow_' + '0'.repeat(64)]) {
    assert.equal(await account(env, bad), null);
  }
  assert.deepEqual(await account(env, second.token), first.user);
  db.exec('UPDATE openwatch_sessions SET expires_at = 0');
  assert.equal(await account(env, second.token), null);
  await login(env, await signed());
  assert.equal(db.prepare('SELECT COUNT(*) AS n FROM openwatch_sessions').get().n, 1);
});

test('rejects malformed, forged, unverified or misdirected tokens before creating a session', async t => {
  const { db, env } = fixture(t);
  const forged = await signed({}, (await generateKeyPair('RS256')).privateKey);
  for (const token of [forged, null, '', 'bad.token.here', 'a'.repeat(16385)]) {
    await assert.rejects(login(env, token), { status: 401 });
  }
  for (const patch of [
    { iss: 'wrong' }, { aud: 'wrong' }, { aud: [claims.aud, 'wrong'] },
    { exp: now - 1 }, { exp: undefined }, { iat: undefined }, { iat: now + 300 },
    { sub: undefined }, { sub: ' ' }, { sub: 1 }, { email: undefined }, { email: 'unknown' },
    { email_verified: undefined }, { email_verified: false }, { email_verified: 'true' },
  ]) {
    await assert.rejects(login(env, await signed(patch)), { status: 401 });
  }
  await assert.rejects(login({ ...env, GOOGLE_WEB_CLIENT_ID: '' }, await signed()), { status: 503 });
  assert.equal(db.prepare('SELECT COUNT(*) AS n FROM openwatch_sessions').get().n, 0);
});

test('Android route signs in, syncs a profile, confirms the owner and revokes the session', async t => {
  const { handle } = await import('./worker.js');
  const { db, env } = fixture(t);
  env.LOGIN_LIMITER = { limit: async () => ({success: true}) };
  env.OPENWATCH_ENABLED = 'true';
  const request = (method, path, data, token) => handle(new Request('https://example.invalid' + path, {
    method, body: data && JSON.stringify(data),
    headers: { 'content-type': 'application/json', ...(token ? {authorization:'Bearer ' + token} : {}) },
  }), env, {});
  const loginResponse = await request('POST', '/session/google', {idToken:await signed()});
  assert.equal(loginResponse.status, 200);
  const { user, token } = await loginResponse.json();
  const info = await request('GET','/account',undefined,token);
  assert.equal((await info.json()).$id, user.$id);
  const path = '/tablesdb/openwatch/tables/profiles/rows/' + user.$id;
  const reply = await request('PUT', path, { data: {userId:user.$id, name:'Example'} }, token);
  assert.equal(reply.status, 200);
  assert.equal(db.prepare("select owner_id from openwatch_rows where table_id = 'profiles'").get().owner_id, user.$id);
  assert.equal((await request('DELETE','/session',undefined,token)).status, 200);
  assert.equal((await request('GET','/account',undefined,token)).status, 401);
});

test('account deletion requires a fresh signed assertion for the current Google subject', async t => {
  const { env } = fixture(t);
  const { reauthenticate } = await import('./session.js');
  const { user } = await login(env, await signed());
  await reauthenticate(env, await signed(), user.$id);
  for (const overrides of [{ sub:'10010000123456789001' }, {iat:now-600}, {exp:now-600}]) {
    await assert.rejects(reauthenticate(env, await signed(overrides), user.$id), {status:401});
  }
});

function connectorFixture(t) {
  const { env, db } = fixture(t);
  const limiter = { limit: async () => ({ success: true }) };
  Object.assign(env, { OPENWATCH_ENABLED: 'true', LOGIN_LIMITER: limiter, CONNECTOR_LIMITER: limiter,
    COMPOSIO_API_KEY: 'test-only' });
  const post = async (token, path, input) => {
    const { handle } = await import('./worker.js');
    return handle(new Request('https://example.invalid' + path, {
      method: 'POST', headers: { authorization: 'Bearer ' + token, 'content-type': 'application/json' },
      body: JSON.stringify(input),
    }), env, {});
  };
  const remove = async (token, extra = {}) => post(token, '/account/delete',
    { confirm: 'delete', idToken: await signed(extra) });
  const link = token => post(token, '/connectors', { action: 'link', toolkit: 'strava' });
  const list = token => post(token, '/connectors', { action: 'accounts' });
  return { env, db, link, list, remove };
}

test('deletion without connectors works even with no provider configured', async t => {
  const { env, db, remove } = connectorFixture(t);
  const { token } = await login(env, await signed());
  delete env.COMPOSIO_API_KEY;
  assert.equal((await remove(token)).status, 200);
  assert.equal(await account(env, token), null);
  assert.equal(db.prepare('SELECT count(*) AS n FROM openwatch_rows').get().n, 0);
});

test('partial grant cleanup preserves a retry and recreated accounts get a fresh subject', async t => {
  const { env, db, link, list, remove } = connectorFixture(t);
  const { token, user } = await login(env, await signed());
  const googleFetch = globalThis.fetch;
  const subjects = [], deletes = [], grants = new Map();
  let fail = true;
  t.mock.method(globalThis, 'fetch', async (url, init) => {
    const uri = new URL(url);
    if (uri.host === 'www.googleapis.com') return googleFetch(url, init);
    assert.equal(uri.host, 'backend.composio.dev');
    if (uri.pathname.endsWith('/auth_configs')) return Response.json({ items: [
      { toolkit: { slug: 'strava' }, status: 'ENABLED', auth_scheme: 'OAUTH2', id: 'ac_1' },
    ] });
    if (uri.pathname.endsWith('/link')) {
      const { user_id } = JSON.parse(init.body);
      subjects.push(user_id);
      grants.set('ca_first', { user_id, id: 'ca_first', toolkit: { slug: 'strava' }, status: 'ACTIVE' });
      return Response.json({ connected_account_id: 'ca_first', redirect_url: 'https://connect.composio.dev/link/ln_mock' });
    }
    if (init.method === 'DELETE') {
      const id = uri.pathname.split('/').at(-1);
      deletes.push(id);
      if (id === 'ca_pending' && fail) return new Response('secret', { status: 500 });
      grants.delete(id);
      return new Response(null, { status: 204 });
    }
    assert.equal(uri.searchParams.get('user_ids'), subjects[0]);
    assert.equal(uri.searchParams.get('account_type'), 'PRIVATE');
    return Response.json({ items: [...grants.values()] });
  });
  assert.equal((await link(token)).status, 200);
  assert.match(subjects[0], /^openwatch:[a-f0-9-]{36}$/);
  assert.ok(!subjects[0].includes(user.$id));
  const first = grants.get('ca_first');
  grants.set('ca_pending', { ...first, id: 'ca_pending', status: 'INITIATED' });
  grants.set('ca_other', { ...first, id: 'ca_other', user_id: 'openwatch:other' });
  grants.set('ca_shared', { ...first, id: 'ca_shared', account_type: 'SHARED' });
  assert.equal((await remove(token, { sub: 'other' })).status, 403);
  assert.equal(deletes.length, 0);
  const reply = await remove(token);
  assert.equal(reply.status, 503);
  assert.doesNotMatch(await reply.text(), /secret|ca_pending/);
  assert.deepEqual(deletes.sort(), ['ca_first', 'ca_pending']);
  assert.ok(await account(env, token));
  assert.equal((await link(token)).status, 502);
  assert.deepEqual(await (await list(token)).json(), { items: [] });
  delete env.COMPOSIO_API_KEY;
  assert.equal((await remove(token)).status, 503);
  assert.ok(await account(env, token));
  env.COMPOSIO_API_KEY = 'test-only';
  fail = false;
  assert.equal((await remove(token)).status, 200);
  assert.deepEqual(deletes, ['ca_first', 'ca_pending', 'ca_pending']);
  assert.equal(await account(env, token), null);
  assert.equal(db.prepare('SELECT count(*) AS n FROM openwatch_rows').get().n, 0);
  const again = await login(env, await signed());
  assert.equal(again.user.$id, user.$id);
  assert.deepEqual(await (await list(again.token)).json(), { items: [] });
  assert.equal((await link(again.token)).status, 200);
  assert.notEqual(subjects[1], subjects[0]);
});

test('link changes and deletion cannot race or reuse a revoked session', async t => {
  const { env, db, remove } = connectorFixture(t);
  const { token, user } = await login(env, await signed());
  const { withConnectorOwner, connectorOwner } = await import('./connector-owner.js');
  const change = fn => withConnectorOwner(env.DB, user.$id, token, false, fn);
  await change(async subject => {
    assert.equal((await remove(token)).status, 503);
    await assert.rejects(change(() => assert.fail('concurrent grant')));
    assert.equal(await connectorOwner(env.DB, user.$id, token), subject);
  });
  db.exec("UPDATE openwatch_rows SET data=json_set(data,'$.until',1)");
  await assert.rejects(change(async () => { throw new Error('timeout'); }), /timeout/);
  await change(async () => {});
  await logout(env, token);
  assert.equal(await connectorOwner(env.DB, user.$id, token), null);
  await assert.rejects(change(() => assert.fail('stale session')));
});

test('an interrupted D1 deletion leaves the session available for a retry', async t => {
  const { env, db, remove } = connectorFixture(t);
  const { token } = await login(env, await signed());
  db.exec(`CREATE TRIGGER fail_delete BEFORE DELETE ON openwatch_rows BEGIN SELECT RAISE(ABORT, 'private'); END`);
  const response = await remove(token);
  assert.equal(response.status, 503);
  assert.doesNotMatch(await response.text(), /private/);
  assert.ok(await account(env, token));
  db.exec('DROP TRIGGER fail_delete');
  assert.equal((await remove(token)).status, 200);
  assert.equal(await account(env, token), null);
});
