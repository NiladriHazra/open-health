import test from 'node:test';
import assert from 'node:assert/strict';
import { handle } from './worker.js';

const env = {
  OPENWATCH_ENABLED: 'true', COMPOSIO_API_KEY: 'server-only',
  // A preexisting provider alias. The real D1 lifecycle is exercised in session.test.js.
  DB: { prepare: () => ({ bind: () => ({
    first: async () => ({ data: JSON.stringify({ subject: 'alias' }) }), run: async () => {},
  }) }) },
  CONNECTOR_LIMITER: { limit: async ({ key }) => ({ success: key === 'alice' }) },
};
const id = 'ca_one';
const request = async (data, overrides = {}, user = { $id: 'alice', labels: ['google'] }, signedIn = true) => {
  const req = new Request('https://worker.test/connectors', {
    method: 'POST', body: JSON.stringify(data),
    headers: { 'content-type': 'application/json', ...(signedIn && { Authorization: 'Bearer ow_' + 'a'.repeat(64) }) },
  });
  const response = await handle(req, { ...env, ...overrides }, {}, async () => user);
  assert.match(response.headers.get('cache-control'), /no-store/);
  return [response.status, await response.json()];
};
function provider(t, ...answers) {
  const events = [];
  t.mock.method(globalThis, 'fetch', async (url, init) => {
    const uri = new URL(url);
    events.push({
      path: uri.pathname, query: Object.fromEntries(uri.searchParams), method: init.method,
      body: init.body ? JSON.parse(init.body) : null, host: uri.origin, key: init.headers['x-api-key'], redirect: init.redirect,
    });
    const reply = answers.shift();
    if (!reply) throw new Error('Unexpected network request');
    return reply instanceof Response ? reply : Response.json(reply);
  });
  t.after(() => {
    for (const event of events) {
      assert.equal(event.host, 'https://backend.composio.dev');
      assert.equal(event.key, env.COMPOSIO_API_KEY);
      assert.equal(event.redirect, 'error');
    }
  });
  return events;
}

const connection = (slug, extra) => ({
  id, user_id: 'openwatch:alias', toolkit: { slug }, status: 'ACTIVE',
  state: { val: { access_token: 'secret' } }, ...extra,
});
const config = (slug, extra) => ({
  id: 'ac_default', toolkit: { slug }, status: 'ENABLED', is_composio_managed: slug === 'strava',
  auth_scheme: slug === 'mindbody' ? 'API_KEY' : 'OAUTH2', credentials: 'secret', ...extra,
});
const latest = { action: 'latest', toolkit: 'strava', accountId: id };
const connect = { action: 'connectKey', toolkit: 'mindbody', values: { generic_id: '1234', generic_api_key: 'provider-secret' } };

test('connectors require account, server configuration and per-user quota', async t => {
  const events = provider(t);
  assert.equal((await request(latest, {}, null, false))[0], 401);
  assert.equal((await request(latest, {}, null))[0], 401);
  assert.equal((await request(latest, {}, { $id: 'alice' }))[0], 403);
  assert.equal((await request(latest, { COMPOSIO_API_KEY: '' }))[0], 503);
  assert.equal((await request(latest, { CONNECTOR_LIMITER: null }))[0], 503);
  assert.equal((await request(latest, {}, { $id: 'bob', labels: ['google'] }))[0], 429);
  assert.equal(events.length, 0);
});

test('invalid requests cannot set identity, callback, arguments, URLs, auth fields or tool', async t => {
  const events = provider(t);
  for (const input of [
    { action: 'constructor' }, { ...latest, userId: 'eve' }, { ...latest, accountId: 'ca_../../private' },
    { ...latest, action: 'execute' }, { ...latest, arguments: {} }, { ...latest, tool: 'STRAVA_CREATE_ACTIVITY' },
    { action: 'link', toolkit: 'strava', callback_url: 'https://evil.test' },
    { ...connect, values: { ...connect.values, base_url: 'https://evil.test' } },
    { ...connect, values: { ...connect.values, generic_id: 'https://evil.test' } },
    { ...connect, values: { ...connect.values, generic_api_key: 'x\n' } },
    { ...connect, values: 'too long'.repeat(2048) },
  ]) assert.equal((await request(input))[0], 400);
  for (const toolkit of ['polar', 'gmail', '__proto__', 'STRAVA', 'strava/foo']) {
    assert.equal((await request({ ...latest, toolkit }))[0], 422);
  }
  assert.equal(events.length, 0);
});

test('catalog exposes only configured and unambiguous read integrations', async t => {
  provider(t, { items: [config('strava'), config('polar'), config('google_health', { status: 'DISABLED' }),
    config('mindbody'), config('dexcom'), config('exist'), config('exist')] });
  const [status, body] = await request({ action: 'catalog' });
  assert.equal(status, 200);
  assert.deepEqual(body.items.map(i => i.slug), ['strava', 'dexcom', 'mindbody']);
  assert.ok(body.items.every(i => i.configured && i.meta.tools_count === 1));
  assert.deepEqual(body.items[0].composio_managed_auth_schemes, ['OAUTH2']);
  assert.deepEqual(body.items[1].composio_managed_auth_schemes, []);
  assert.doesNotMatch(JSON.stringify(body), /secret|ac_default/);
});

test('accounts filters other users, unsupported and shared connections and pages privately', async t => {
  const events = provider(t, { items: [connection('strava'), connection('polar'), connection('strava', { user_id: 'bob' }),
    connection('mindbody', { experimental: { account_type: 'SHARED' } })], next_cursor: 'page2' },
    { items: [connection('dexcom', { id: 'ca_2', is_disabled: true })] });
  assert.deepEqual(await request({ action: 'accounts' }), [200, { items: [
    { id, toolkit: { slug: 'strava' }, status: 'ACTIVE' },
    { id: 'ca_2', toolkit: { slug: 'dexcom' }, status: 'DISABLED' },
  ] }]);
  assert.equal(events[1].query.cursor, 'page2');
  assert.ok(events.every(e => e.query.user_ids === 'openwatch:alias' && e.query.account_type === 'PRIVATE'));
});

test('disconnect and latest reject mismatched ownership, ids, toolkit and inactive reads', async t => {
  const events = provider(t, { items: [connection('strava', { user_id: 'eve' })] },
    { items: [connection('strava', { id: 'ca_other' })] }, { items: [connection('dexcom')] },
    { items: [connection('strava', { status: 'EXPIRED' })] });
  assert.equal((await request({ action: 'disconnect', accountId: id }))[0], 404);
  assert.equal((await request(latest))[0], 404);
  assert.equal((await request(latest))[0], 404);
  assert.equal((await request(latest))[0], 409);
  assert.equal(events.length, 4);
  assert.ok(events.every(e => e.method === 'GET' && e.query.connected_account_ids === id && e.query.user_ids === 'openwatch:alias'));
});

test('disconnect uses owner-scoped lookup even after provider retires user_id in response', async t => {
  const events = provider(t, { items: [connection('strava', { user_id: undefined })] }, { success: true });
  assert.deepEqual(await request({ action: 'disconnect', accountId: id }), [200, { ok: true }]);
  assert.equal(events[1].path, '/api/v3.1/connected_accounts/ca_one');
  assert.equal(events[1].method, 'DELETE');
});

test('link fixes redirect and user, rejects unsafe URLs and unconfigured toolkit', async t => {
  const redirect_url = 'https://connect.composio.dev/link/ln_123';
  const link = { redirect_url, connected_account_id: id };
  const found = { items: [config('strava')] };
  const events = provider(t, found, { ...link, token: 'secret' }, found,
    { ...link, redirect_url: 'https://connect.composio.dev@evil.test/link/ln_123' }, { items: [] });
  const input = { action: 'link', toolkit: 'strava' };
  assert.deepEqual(await request(input), [200, link]);
  assert.deepEqual(events[1].body, { user_id: 'openwatch:alias', callback_url: 'openwatch://localhost/composio', auth_config_id: 'ac_default' });
  assert.equal((await request(input))[0], 502);
  assert.equal((await request(input))[0], 422);
});

test('Mindbody validates newly created account and discards failed links only after ownership check', async t => {
  const found = { items: [config('mindbody')] }, owned = { items: [connection('mindbody')] };
  const events = provider(t, found, { id }, owned, { successful: true, data: { items: [] } },
    found, { id }, owned, { successful: false, error: 'secret' }, { success: true },
    found, { id }, { items: [connection('mindbody', { user_id: 'other' })] });
  assert.deepEqual(await request(connect), [200, { id }]);
  assert.deepEqual(events[1].body.connection.state, { authScheme: 'API_KEY', val: { status: 'ACTIVE', ...connect.values } });
  assert.equal(events[3].path, '/api/v3.1/tools/execute/MINDBODY_LIST_LOCATIONS');
  assert.deepEqual(events[3].body.arguments, { limit: 1 });
  assert.equal((await request(connect))[0], 502);
  assert.equal(events[8].method, 'DELETE');
  assert.equal((await request(connect))[0], 404);
  assert.equal(events.length, 12);
});

test('fixed reads project only required fields and never pass provider metadata to Android', async t => {
  const start = '2026-03-12T07:00:00Z', end = '2026-03-12T07:30:00Z';
  const events = provider(t,
    { items: [connection('strava')] }, { successful: true, data: [{ id: 5, start_date: start,
      elapsed_time: 1800, sport_type: 'Run', name: 'secret', map: { summary_polyline: 'secret' } }] },
    { items: [connection('google_health')] }, { successful: true, data: { items: [{ exercise: {
      exerciseType: 'RUNNING', interval: { startTime: start, endTime: end },
      metricsSummary: { distanceMillimeters: 3200000, averageHeartRateBeatsPerMinute: '127' }, notes: 'secret',
    } }] } },
    { items: [connection('dexcom')] }, { successful: true, data: { records: [
      { systemTime: start, unit: 'mg/dL', value: 401, transmitterId: 'secret' }, { systemTime: start, unit: 'unknown', value: 1 },
    ] } },
    { items: [connection('exist')] }, { successful: true, data: { results: [
      { name: 'steps', label: 'Steps', service: 'secret', values: [{ date: '2026-03-12', value: 123, key: 'secret' }] },
    ] } });
  const read = async toolkit => {
    const [status, body] = await request({ ...latest, toolkit });
    assert.equal(status, 200);
    assert.doesNotMatch(JSON.stringify(body), /secret/);
    assert.equal(events.at(-1).body.user_id, 'openwatch:alias');
    assert.equal(events.at(-1).body.connected_account_id, id);
    assert.equal(events.at(-1).path, '/api/v3.1/tools/execute/' + body.tool.slug);
    return body.data;
  };
  assert.equal((await read('strava')).activities[0].activityName, 'Run');
  assert.deepEqual(await read('google_health'), { activities: [{
    startTime: '2026-03-12T07:00:00.000Z', elapsed_time: 1800, distance: 3200, averageHeartRate: 127, activityName: 'RUNNING',
  }] });
  assert.deepEqual(events[3].body.arguments, { data_type: 'exercise', page_size: 25 });
  assert.deepEqual(await read('dexcom'), { records: [{ systemTime: '2026-03-12T07:00:00.000Z', unit: 'mg/dL', value: 401, status: 'high' }] });
  const range = events[5].body.arguments;
  assert.equal(Date.parse(range.end_time) - Date.parse(range.start_time), 86400000);
  assert.deepEqual(await read('exist'), { results: [{ name: 'steps', label: 'Steps', values: [{ date: '2026-03-12', value: 123 }] }] });
});

test('provider errors, malformed data, and excessive responses fail closed without leaking information', async t => {
  provider(t, new Response('secret', { status: 401 }), new Response('secret', { status: 429 }),
    { items: [connection('strava')] }, { successful: true, data: { token: 'secret' } },
    new Response('x'.repeat(2 * 1024 * 1024 + 1)));
  for (const status of [502, 429, 502, 502]) {
    const [code, error] = await request(latest);
    assert.equal(code, status);
    assert.doesNotMatch(JSON.stringify(error), /secret|server-only/);
  }
});

test('malformed grant inventory cannot authorize a DELETE or certify cleanup', async t => {
  const { revokeConnectors } = await import('./connectors.js');
  const events = provider(t, { items: [connection('strava')], next_cursor: 'second' },
    { items: [connection('strava', { id: '../private' })] });
  await assert.rejects(revokeConnectors('alias', env.COMPOSIO_API_KEY), /connector_failed/);
  assert.equal(events.length, 2);
  assert.ok(events.every(e => e.method === 'GET'));
});
