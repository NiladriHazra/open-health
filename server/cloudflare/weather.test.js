import test from 'node:test';
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { readFileSync } from 'node:fs';
import { handle } from './worker.js';
import { hashSessionToken } from './session.js';
import { purgeWeather } from './weather.js';

const hour = 3600000;
const start = Date.parse('2026-01-02T09:00:00Z');
const iso = t => new Date(t).toISOString();
const utc = t => new Date(t).toUTCString();
const coordinate = { latitude: 12.3, longitude: -45.6 };
const tokenA = 'ow_' + 'a'.repeat(64);
const tokenB = 'ow_' + 'b'.repeat(64);

function row(i) {
  return {
    time: iso(start + i * hour),
    data: {
      instant: { details: { air_temperature: 12.8, wind_speed: 3.5, wind_from_direction: 123 } },
      next_1_hours: { summary: { symbol_code: 'fair_day' }, details: { precipitation_amount: 0 } },
      next_6_hours: { summary: { symbol_code: 'cloudy' }, details: { precipitation_amount: 9 } },
    },
  };
}

function payload() {
  return {
    geometry: { coordinates: [12.3, -45.6] },
    properties: {
      meta: { updated_at: iso(start), units: { air_temperature: 'celsius', wind_speed: 'm/s', precipitation_amount: 'mm' } },
      timeseries: Array.from({ length: 56 }, (_, i) => row(i - 2)),
    },
  };
}

function ok(data = payload(), headers = {}) {
  return Response.json(data, {
    headers: { expires: utc(start + 4 * hour), 'last-modified': utc(start - 60000), ...headers },
  });
}

async function fixture(t, provider = () => ok()) {
  const db = new DatabaseSync(':memory:');
  db.exec(readFileSync(new URL('schema.sql', import.meta.url), 'utf8'));
  t.after(() => db.close());
  let now = start;
  t.mock.method(Date, 'now', () => now);
  const calls = [];
  t.mock.method(globalThis, 'fetch', async (url, init) => {
    calls.push({ url, init });
    return provider(calls.length);
  });
  const keys = [];
  const env = {
    OPENWATCH_ENABLED: 'true',
    WEATHER_ENABLED: 'true',
    WEATHER_LIMITER: { async limit({ key }) { keys.push(key); return { success: true }; } },
    DB: { prepare: sql => ({ bind: (...args) => ({
      first: async () => db.prepare(sql).get(...args) ?? null,
      run: async () => db.prepare(sql).run(...args),
    }) }) },
  };
  for (const [name, token] of [['alice', tokenA], ['bob', tokenB]]) {
    db.prepare('INSERT INTO openwatch_sessions VALUES(?, ?, ?, ?, ?)')
      .run(await hashSessionToken(token), name, name + '@example.invalid', name, start + 72 * hour);
  }
  function send(data = coordinate, { token = tokenA, path = '/weather', type = 'application/json', method = 'POST' } = {}) {
    return handle(new Request('https://app.invalid' + path, {
      method, headers: {
        authorization: 'Bearer ' + token, 'content-type': type, 'x-real-ip': '192.0.2.5',
        'cf-connecting-ip': '192.0.2.5', cookie: 'test=secret',
      },
      body: method === 'GET' ? undefined : JSON.stringify(data),
    }), env, {});
  }
  return { db, env, calls, keys, send, advance: ms => { now += ms; } };
}

test('weather requires an enabled, rate-limited, still valid account and an exact rounded POST body', async t => {
  const { send, calls, env, keys, db } = await fixture(t);
  assert.equal((await send(undefined, { method: 'GET' })).status, 404);
  assert.equal((await send(undefined, { token: 'ow_' + 'c'.repeat(64) })).status, 401);
  delete env.WEATHER_ENABLED;
  assert.equal((await send()).status, 503);
  env.WEATHER_ENABLED = 'true';
  assert.equal(keys.length, 0);
  for (const data of [
    null, [], {}, { latitude: 0 }, { ...coordinate, name: 'private' }, { ...coordinate, longitude: '12.3' },
    { ...coordinate, latitude: 10.09 }, { ...coordinate, latitude: 91 }, { ...coordinate, longitude: -180.1 },
    { ...coordinate, latitude: 0.30000000000000004 }, { ...coordinate, longitude: null }, { padded: 'x'.repeat(300) },
  ]) assert.equal((await send(data)).status, 400);
  assert.equal((await send(undefined, { path: '/weather?latitude=1' })).status, 400);
  assert.equal((await send(undefined, { type: 'text/plain' })).status, 400);
  env.WEATHER_LIMITER = { limit: () => ({ success: false }) };
  assert.equal((await send()).status, 429);
  delete env.WEATHER_LIMITER;
  assert.equal((await send()).status, 503);
  env.WEATHER_LIMITER = { limit: () => { db.exec('DELETE FROM openwatch_sessions'); return { success: true }; } };
  assert.equal((await send()).status, 401);
  assert.equal(calls.length, 0);
  assert.equal(db.prepare('SELECT count(*) n FROM openwatch_weather_cache').get().n, 0);
});

test('a shared sanitized cell serves two accounts without forwarding identity or leaking provider metadata', async t => {
  const { send, db, calls, keys, advance } = await fixture(t);
  const result = await send();
  assert.equal(result.status, 200);
  assert.equal(result.headers.get('cache-control'), 'private, no-store');
  const { hours, ...info } = await result.json();
  assert.deepEqual(info, { source: 'MET Norway', updatedAt: iso(start), expiresAt: iso(start + 4 * hour) });
  assert.equal(hours.length, 25);
  assert.deepEqual(hours[0], {
    at: iso(start), temperatureC: 12.8, symbol: 'fair_day', windMps: 3.5, precipitationMm: 0,
  });
  assert.equal(hours.at(-1).at, iso(start + 24 * hour));
  advance(3 * hour + 1000);
  const later = await (await send(coordinate, { token: tokenB })).json();
  assert.equal(later.hours[0].at, iso(start + 3 * hour));
  assert.equal(later.hours.at(-1).at, iso(start + 27 * hour));
  assert.deepEqual(keys, ['alice', 'bob']);
  assert.equal(calls.length, 1);
  const [{ url, init }] = calls;
  assert.equal(url, 'https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=12.3&lon=-45.6');
  assert.equal(init.method, 'GET');
  assert.equal(init.redirect, 'manual');
  assert.equal(init.cache, 'no-store');
  assert.match(init.headers['User-Agent'], /^OpenHealth.*https:\/\/github.com\/NiladriHazra\/open-health/);
  assert.doesNotMatch(JSON.stringify(init.headers), /192\.0\.2\.5|secret|ow_|authorization|cookie|If-Modified-Since/i);
  const cached = db.prepare('SELECT * FROM openwatch_weather_cache').get();
  assert.match(cached.cell, /^[a-f0-9]{64}$/);
  assert.doesNotMatch(JSON.stringify(cached), /12\.3|-45\.6|alice|bob|ow_|coordinates|wind_from_direction/);
  assert.equal((await send({ latitude: -90, longitude: 180 })).status, 200);
  assert.match(calls[1].url, /lat=-90\.0&lon=180\.0$/);
});

test('only consistent hourly rows survive; no six-hour or zero precipitation fallback', async t => {
  const p = payload();
  const rows = [row(7), row(2), row(0), row(1), row(2), row(3), row(4), row(5), row(6), row(8)];
  delete rows[2].data.next_1_hours;
  delete rows[3].data.next_1_hours.details;
  rows[5].data.instant.details.wind_speed = -1;
  rows[6].data.instant.details.air_temperature = 'warm';
  rows[7].data.next_1_hours.summary.symbol_code = 'unknown';
  rows[8].time = iso(start + 6 * hour + 1);
  rows[9].data.next_1_hours.details.precipitation_amount = -2;
  p.properties.timeseries = rows;
  const { send } = await fixture(t, () => ok(p, { 'content-type': 'application/geo+json' }));
  const result = await (await send()).json();
  assert.deepEqual(result.hours.map(h => h.at), [1, 7, 8].map(i => iso(start + i * hour)));
  assert.deepEqual(result.hours.map(h => h.precipitationMm), [null, 0, null]);
});

test('honors both the three-hour minimum and Expires, sends only a valid validator, and renews on 304', async t => {
  const { send, calls, advance } = await fixture(t, n => n === 1
    ? ok(payload(), { expires: utc(start + 2 * hour) })
    : new Response(null, { status: 304, headers: { expires: utc(start + 7 * hour) } }));
  assert.equal((await send()).status, 200);
  advance(2 * hour);
  assert.equal((await send()).status, 503);
  assert.equal(calls.length, 1);
  advance(hour);
  const fresh = await (await send()).json();
  assert.equal(calls[1].init.headers['If-Modified-Since'], utc(start - 60000));
  assert.equal(fresh.expiresAt, iso(start + 7 * hour));
  assert.equal(fresh.updatedAt, iso(start));
  assert.equal(fresh.hours[0].at, iso(start + 3 * hour));
  advance(3 * hour);
  assert.equal((await send()).status, 200);
  assert.equal(calls.length, 2);
});

test('shorter shared-cache lifetimes win and a future Last-Modified is never forwarded', async t => {
  const { send, calls, advance } = await fixture(t, () => ok(payload(), {
    'cache-control': 'public, max-age=9000, s-maxage=3600', age: '60', 'last-modified': utc(start + hour),
    expires: utc(start + 5 * hour),
  }));
  assert.equal((await (await send()).json()).expiresAt, iso(start + hour - 60000));
  advance(4 * hour);
  assert.equal((await send()).status, 503);
  assert.equal(calls.length, 1);
  advance(hour);
  assert.equal((await send()).status, 503);
  assert.equal(calls.length, 2);
  assert.equal(calls[1].init.headers['If-Modified-Since'], undefined);
});

test('fails closed for malformed, expired, stale, oversized and redirected responses and outbound failures', async t => {
  const wrong = payload();
  wrong.properties.meta.units.wind_speed = 'knots';
  const stale = payload();
  stale.properties.meta.updated_at = iso(start - 25 * hour);
  const cases = [
    () => ok(wrong), () => ok(stale), () => ok(payload(), { expires: utc(start) }),
    () => ok(payload(), { 'cache-control': 'private, no-store' }),
    () => ok({ raw: 'x'.repeat(512 * 1024) }), () => ok(payload(), { 'content-type': 'text/plain' }),
    () => new Response(null, { status: 304, headers: { expires: utc(start + hour) } }),
    () => new Response('private details', { status: 403 }),
    () => Response.redirect('https://other.invalid'),
    () => Response.redirect('https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=4.0&lon=3.0'),
    () => { throw new Error('private details'); },
  ];
  const { send, db, calls, advance } = await fixture(t, n => cases[n - 1]());
  for (let i = 0; i < cases.length; i++) {
    const result = await send({ latitude: i, longitude: 0 });
    assert.equal(result.status, 503);
    assert.doesNotMatch(await result.text(), /private details|coordinates|https:|latitude/);
    advance(2000);
  }
  assert.equal(calls.length, cases.length);
  assert.equal(db.prepare('SELECT count(*) n FROM openwatch_weather_cache WHERE forecast IS NOT NULL').get().n, 0);
});

test('concurrent requests share one reservation, cells are globally throttled and scheduled purge never refetches', async t => {
  const { send, calls, db, env, advance } = await fixture(t);
  const results = await Promise.all([send(), send(coordinate, { token: tokenB })]);
  assert.equal(results.some(r => r.status === 200), true);
  assert.equal(calls.length, 1);
  for (let i = 0; i < 5; i++) assert.equal((await send({ latitude: i, longitude: 0 })).status, 200);
  assert.equal((await send({ latitude: 8, longitude: 0 })).status, 429);
  assert.equal(calls.length, 6);
  advance(25 * hour);
  await purgeWeather(env.DB);
  assert.equal(calls.length, 6);
  assert.equal(db.prepare('SELECT count(*) n FROM openwatch_weather_cache').get().n, 0);
});

test('the cache cannot grow beyond its cap and cleanup preserves longer provider cooldowns', async t => {
  const { send, db, calls, env, advance } = await fixture(t, () => ok(payload(), { expires: utc(start + 36 * hour) }));
  assert.equal((await send()).status, 200);
  db.prepare('WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i+1 FROM n WHERE i<4095) ' +
    "INSERT INTO openwatch_weather_cache(cell, requested_at, retry_at) SELECT printf('%064x', i), ?, ? FROM n")
    .run(start - hour, start);
  assert.equal((await send({ latitude: 8, longitude: 0 })).status, 429);
  assert.equal((await send()).status, 200);
  advance(25 * hour);
  await purgeWeather(env.DB);
  assert.equal(db.prepare('SELECT count(*) n FROM openwatch_weather_cache').get().n, 1);
  assert.equal((await send()).status, 503);
  assert.equal(calls.length, 1);
});

test('upstream throttling suspends refreshes across all cells and honors Retry-After', async t => {
  const { send, calls, advance } = await fixture(t, n => n === 1
    ? new Response(null, { status: 429, headers: { 'retry-after': '120' } })
    : ok());
  assert.equal((await send()).status, 429);
  advance(90000);
  assert.equal((await send({ latitude: 5, longitude: 1 })).status, 429);
  assert.equal(calls.length, 1);
  advance(31000);
  assert.equal((await send({ latitude: 5, longitude: 1 })).status, 200);
  assert.equal(calls.length, 2);
});
