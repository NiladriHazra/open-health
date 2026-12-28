import test from 'node:test';
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { readFileSync } from 'node:fs';
import { deleteAccount } from './account.js';
import { hashSessionToken } from './session.js';
import { reportBodyLimit } from './reports.js';
import { checkScreenshot, maxJpegBytes } from './report-jpeg.js';
import worker from './worker.js';

const token = name => 'ow_' + name[0].repeat(64);
const day = 86_400_000;
const report = {
  reportId: '21cd1c6c-1145-493f-9a9b-9f1c81386c52', type: 'template',
  description: 'One exercise appears twice.\nCheck the second set.',
};
// One neutral 8x8 block per channel, one symbol per Huffman table, no metadata.
const image = Buffer.from('ffd8ffdb004300' + '01'.repeat(64) + 'ffc00011080008000803011100021100031100' +
  'ffc400140001' + '00'.repeat(16) + 'ffc400141001' + '00'.repeat(16) +
  'ffda000c03010002000300003f0003ffd9', 'hex');
const photo = image.toString('base64');

// D1-shaped wrapper around an in-memory SQLite database. A failure rolls back
// the whole batch, including inserts that preceded the receipt lookup.
async function fixture(t) {
  const db = new DatabaseSync(':memory:');
  t.after(() => db.close());
  db.exec(readFileSync(new URL('schema.sql', import.meta.url), 'utf8'));
  for (const name of ['alice', 'bob']) {
    db.prepare('INSERT INTO openwatch_sessions VALUES (?, ?, ?, ?, ?)').run(
      await hashSessionToken(token(name)), name, name + '@example.invalid', name, Date.now() + 60000);
  }
  const env = {
    OPENWATCH_ENABLED: 'true',
    REPORT_LIMITER: { limit: async () => ({ success: true }) },
    DB: {
      prepare: sql => ({ bind: (...args) => ({
        first: () => db.prepare(sql).get(...args) ?? null,
        run: () => db.prepare(sql).run(...args),
        execute: () => ({ success: true, results: db.prepare(sql).all(...args) }),
      }) }),
      async batch(ops) {
        db.exec('BEGIN');
        try {
          const result = ops.map(op => op.execute());
          db.exec('COMMIT');
          return result;
        } catch (error) {
          db.exec('ROLLBACK');
          throw error;
        }
      },
    },
  };
  const send = (data = report, name = 'alice', options = {}) => {
    const { path = '/support/reports', method = 'POST', headers = {}, raw } = options;
    return worker.fetch(new Request('https://worker.invalid' + path, {
      method, headers: { 'content-type': 'application/json; charset=utf-8',
        ...(name && { authorization: 'Bearer ' + token(name) }), ...headers },
      ...(method !== 'GET' && { body: raw ?? JSON.stringify(data), duplex: 'half' }),
    }), env, {});
  };
  const all = () => db.prepare('SELECT * FROM openwatch_support_reports ORDER BY user_id').all();
  return { db, env, send, all };
}

test('receipt is private, durable, scoped to the signed-in account and stable on exact retries', async t => {
  const { db, env, send, all } = await fixture(t);
  const input = { ...report, screenshotJpegBase64: photo, appVersion: '1.2.3-beta' };
  const response = await send(input);
  assert.equal(response.status, 200);
  assert.equal(response.headers.get('cache-control'), 'private, no-store');
  const receipt = await response.json();
  const [row] = all();
  assert.deepEqual(receipt, { reportId: report.reportId, status: 'received',
    receivedAt: new Date(row.received_at).toISOString() });
  assert.equal(row.user_id, 'alice');
  assert.equal(row.kind, 'template');
  assert.equal(row.description, report.description);
  assert.equal(row.app_version, input.appVersion);
  assert.equal(row.screenshot_jpeg_base64, photo);
  assert.equal(db.prepare('SELECT count(*) AS n FROM openwatch_rows').get().n, 0);
  assert.deepEqual(await (await send({ appVersion: input.appVersion, ...report, screenshotJpegBase64: photo })).json(), receipt);
  for (const changes of [{ description: 'Changed' }, { type: 'bug' }, { appVersion: undefined }, { screenshotJpegBase64: undefined }]) {
    assert.equal((await send({ ...input, ...changes })).status, 409);
  }
  assert.deepEqual(all(), [row]);
  assert.equal((await send({ ...report, type: 'feature' }, 'bob')).status, 200);
  assert.equal(all().length, 2);
  await deleteAccount(env.DB, 'alice');
  assert.deepEqual(all().map(row => row.user_id), ['bob']);
  assert.equal(all()[0].screenshot_jpeg_base64, null);
  assert.equal((await send(input)).status, 401);
});

test('no listing, owner override, unreviewed fields or implicit version', async t => {
  const { send, all } = await fixture(t);
  assert.equal((await send(report, '')).status, 401);
  assert.equal((await send(report, 'carol')).status, 401);
  for (const method of ['GET', 'DELETE', 'PUT']) assert.equal((await send(report, 'alice', { method })).status, 404);
  for (const path of ['/support/reports/' + report.reportId, '/tablesdb/openwatch/tables/openwatch_support_reports/rows/x']) {
    assert.equal((await send(report, 'alice', { path })).status, 404);
  }
  assert.equal((await send(report, 'alice', { path: '/support/reports?extra=1' })).status, 400);
  for (const fields of [{ userId: 'bob' }, { email: 'a@example.invalid' }, { workout: {} }, { type: 'other' },
    { reportId: report.reportId.toUpperCase() }, { reportId: 'not-a-uuid' }, { appVersion: null },
    { appVersion: 'x'.repeat(65) }, { appVersion: 'a\nb' }, { description: ['text'] }, { description: ' ' },
    { description: 'a\0b' }, { description: '\udfff' }, { description: 'x'.repeat(2001) }, { screenshotJpegBase64: null }]) {
    assert.equal((await send({ ...report, ...fields })).status, 400);
  }
  assert.equal((await send(report, 'alice', { headers: { 'content-type': 'text/plain' } })).status, 400);
  assert.equal((await send(report, 'alice', { raw: '{' })).status, 400);
  assert.equal(all().length, 0);
  const description = '🟢'.repeat(1000);
  assert.equal((await send({ ...report, description, type: 'bug' })).status, 200);
  assert.equal(all()[0].description, description);
  assert.equal(all()[0].app_version, null);
});

test('only bounded metadata-free baseline JPEG containers are accepted', async t => {
  const { send, all } = await fixture(t);
  const inject = (marker, at = 2) => Buffer.concat([
    image.subarray(0, at), Buffer.from([255, marker, 0, 5, 1, 2, 3]), image.subarray(at),
  ]).toString('base64');
  const dimension = Buffer.from(image);
  dimension.writeUInt16BE(1601, image.indexOf(Buffer.from('ffc0', 'hex')) + 5);
  assert.equal(checkScreenshot(photo), 200);
  for (const bad of ['', 'not base64', photo + '\n', 'data:image/jpeg;base64,' + photo,
    inject(0xe0), inject(0xe1), inject(0xe2), inject(0xef), inject(0xfe), inject(0xe1, image.length - 2),
    dimension.toString('base64'), image.subarray(0, -2).toString('base64'),
    Buffer.concat([image, Buffer.from('tail')]).toString('base64'), '////2Q==']) {
    const result = await send({ ...report, screenshotJpegBase64: bad });
    assert.equal(result.status, 400);
    assert.equal((await result.json()).type, 'invalid_screenshot');
  }
  assert.equal((await send({ ...report, screenshotJpegBase64: Buffer.alloc(maxJpegBytes + 1).toString('base64') })).status, 413);
  assert.equal(all().length, 0);
});

test('declared and streamed sizes are bounded before storage', async t => {
  const { send, all } = await fixture(t);
  assert.equal((await send(report, 'alice', { headers: { 'content-length': String(reportBodyLimit + 1) } })).status, 413);
  let cancelled = false;
  const raw = new ReadableStream({
    pull(controller) { controller.enqueue(new Uint8Array(65536)); },
    cancel() { cancelled = true; },
  });
  assert.equal((await send(report, 'alice', { raw })).status, 413);
  assert.ok(cancelled);
  assert.equal(all().length, 0);
});

test('rate limits precede storage and a daily cap cannot consume retries or another owner’s quota', async t => {
  const { db, env, send, all } = await fixture(t);
  env.REPORT_LIMITER.limit = async ({ key }) => { assert.equal(key, 'alice'); return { success: false }; };
  assert.equal((await send()).status, 429);
  assert.equal(all().length, 0);
  env.REPORT_LIMITER.limit = async () => ({ success: true });
  const receipt = await (await send()).json();
  for (let i = 0; i < 4; i++) assert.equal((await send({ ...report, reportId: crypto.randomUUID() })).status, 200);
  const next = { ...report, reportId: crypto.randomUUID() };
  assert.equal((await send(next)).status, 429);
  assert.deepEqual(await (await send()).json(), receipt);
  assert.equal((await send(next, 'bob')).status, 200);
  db.prepare('UPDATE openwatch_support_reports SET received_at = ? WHERE report_id = ?').run(Date.now() - day - 5, report.reportId);
  assert.equal((await send(next)).status, 200);
});

test('a report in flight cannot outlive sign-out, account deletion or an expired session', async t => {
  const { db, env, send, all } = await fixture(t);
  const batch = env.DB.batch;
  env.DB.batch = async ops => {
    db.exec("DELETE FROM openwatch_sessions WHERE user_id = 'alice'");
    db.exec("UPDATE openwatch_sessions SET expires_at = 0 WHERE user_id = 'bob'");
    return batch(ops);
  };
  assert.equal((await send()).status, 401);
  assert.equal((await send(report, 'bob')).status, 401);
  assert.equal(all().length, 0);
});

test('no success on a failed transaction, missing limiter or disabled Worker', async t => {
  const { env, send, all } = await fixture(t);
  const batch = env.DB.batch;
  env.DB.batch = ops => batch([...ops, { execute() { throw new Error('rollback'); } }]);
  assert.equal((await send()).status, 503);
  env.DB.batch = batch;
  env.OPENWATCH_ENABLED = 'false';
  assert.equal((await send()).status, 503);
  env.OPENWATCH_ENABLED = 'true';
  delete env.REPORT_LIMITER;
  assert.equal((await send()).status, 503);
  assert.equal(all().length, 0);
});

test('scheduled cleanup removes expired reports even during maintenance', async t => {
  const { db, env, send, all } = await fixture(t);
  assert.equal((await send({ ...report, screenshotJpegBase64: photo })).status, 200);
  assert.equal((await send(report, 'bob')).status, 200);
  db.prepare("UPDATE openwatch_support_reports SET received_at = ? WHERE user_id = 'alice'").run(Date.now() - 30 * day);
  env.OPENWATCH_ENABLED = 'false';
  await worker.scheduled({}, env, {});
  assert.deepEqual(all().map(row => row.user_id), ['bob']);
});
