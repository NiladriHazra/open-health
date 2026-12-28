import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { DatabaseSync } from 'node:sqlite';
import { createStore } from './store.js';
import { deleteAccount } from './account.js';
import { q } from '../functions/social/src/appwrite.js';
import { q as chat } from '../functions/atom-chat/src/appwrite.js';

const schema = readFileSync(new URL('./schema.sql', import.meta.url), 'utf8');
function fixture(t) {
  const sqlite = new DatabaseSync(':memory:');
  t.after(() => sqlite.close());
  sqlite.exec(schema);
  sqlite.exec(schema);
  const db = {
    batch: async statements => { for (const statement of statements) await statement.run(); },
    prepare(sql) {
      const stmt = sqlite.prepare(sql);
      return { bind: (...args) => ({
        first: async () => stmt.get(...args) ?? null,
        all: async () => ({ results: stmt.all(...args) }),
        run: async () => stmt.run(...args),
      }) };
    },
  };
  const jobs = [];
  const store = (uid, sessionHash = uid[0].repeat(64)) => {
    sqlite.prepare("INSERT INTO openwatch_sessions VALUES(?,?,'','',?)").run(sessionHash, uid, Date.now() + 60000);
    return createStore(db, { user: { $id: uid }, sessionHash, enqueue: body => jobs.push(body) });
  };
  return { db, sqlite, store, jobs, a: store('alice'), b: store('bob') };
}

test('upsert and patch preserve explicit nulls, booleans, arrays and immutable creation metadata', async t => {
  const { a, sqlite } = fixture(t);
  const row = await a.upsert('profiles', 'alice', { userId: 'alice', goals: ['one'], trackCycle: true, name: 'Jo' }, []);
  assert.equal(row.$id, 'alice');
  assert.equal(row.$tableId, 'profiles');
  assert.equal(row.$databaseId, 'openwatch');
  assert.ok(Date.parse(row.$createdAt));
  const second = await a.upsert('profiles', 'alice', { userId: 'alice', goals: ['new'], trackCycle: false });
  assert.equal(second.$createdAt, row.$createdAt);
  assert.equal(second.name, 'Jo');
  assert.equal(second.trackCycle, false);
  assert.deepEqual(second.goals, ['new']);
  const updated = await a.update('profiles', 'alice', { name: null, trackCycle: true, goals: [] });
  assert.equal(updated.name, null);
  assert.equal(updated.trackCycle, true);
  assert.deepEqual(updated.goals, []);
  assert.deepEqual(await a.get('profiles', 'alice'), updated);
  const storage = sqlite.prepare('SELECT * FROM openwatch_rows').get();
  assert.equal(storage.owner_id, 'alice');
  assert.equal('$id' in JSON.parse(storage.data), false);
});

test('private rows are isolated across reads, lists, mutations and conflicting upserts', async t => {
  const { a, b } = fixture(t);
  const data = { userId: 'alice', name: 'First' };
  await a.upsert('profiles', 'alice', data);
  assert.equal(await b.get('profiles', 'alice'), null);
  assert.deepEqual(await b.listAll('profiles'), []);
  await assert.rejects(b.upsert('profiles', 'alice', { userId: 'bob' }), { status: 409 });
  await assert.rejects(b.update('profiles', 'alice', { name: 'Other' }), { status: 404 });
  await assert.rejects(a.update('profiles', 'alice', { userId: 'bob' }), { status: 403 });
  await b.remove('profiles', 'alice');
  assert.equal((await a.get('profiles', 'alice')).name, 'First');
  await a.remove('profiles', 'alice');
  await a.remove('profiles', 'alice');
  assert.equal(await a.get('profiles', 'alice'), null);
});

test('unique handle claims are atomic, visible for lookup and cannot be removed by another caller', async t => {
  const { a, b } = fixture(t);
  const claim = { userId: 'alice', username: 'sky' };
  assert.equal((await a.createOnce('handles', 'sky', claim, [])).$id, 'sky');
  assert.equal(await b.createOnce('handles', 'sky', { ...claim, userId: 'bob' }, []), null);
  await assert.rejects(b.create('handles', { ...claim, userId: 'bob' }, [], 'sky'), { status: 409 });
  await b.remove('handles', 'sky');
  assert.equal((await b.get('handles', 'sky')).userId, 'alice');
});

test('message order, offset, cursor, and listAll use deterministic pagination', async t => {
  const { a } = fixture(t);
  for (let i = 0; i < 110; i++) {
    await a.create('messages', { userId: 'alice', conversationId: 'abc', createdAt: i, text: 'text' }, []);
  }
  const filters = [chat.equal('conversationId', 'abc'), chat.orderAsc('createdAt')];
  assert.equal((await a.list('messages')).length, 25);
  assert.equal((await a.listAll('messages', filters)).length, 110);
  assert.equal((await a.listAll('messages', filters, 33)).length, 33);
  const page = await a.list('messages', [...filters, chat.offset(60), chat.limit(2)]);
  assert.deepEqual(page.map(r => r.createdAt), [60, 61]);
  const next = await a.list('messages', [...filters, q.cursorAfter(page[1].$id), q.limit(2)]);
  assert.deepEqual(next.map(r => r.createdAt), [62, 63]);
  assert.equal((await a.list('messages', [chat.orderDesc('createdAt'), chat.limit(1)]))[0].createdAt, 109);
});

test('social membership, null, numeric and 100-value lookups use exact matches', async t => {
  const { a, b } = fixture(t);
  const row = await a.create('challenges', { memberIds: ['alice'], invitedIds: ['bob'], results: null, createdAt: 10 });
  assert.equal((await b.list('challenges', [q.contains('invitedIds', 'bob')])).length, 1);
  assert.equal((await b.list('challenges', [q.contains('invitedIds', 'bo')])).length, 0);
  await b.update('challenges', row.$id, { invitedIds: [], memberIds: ['alice', 'bob'] });
  assert.equal((await a.listAll('challenges', [q.contains('memberIds', 'bob'), q.greater('createdAt', 9),
    q.lessEqual('createdAt', 10), { method: 'isNull', attribute: 'results' }])).length, 1);
  await a.upsert('social_days', 'd1', { userId: 'alice', date: '2026-10-09' });
  const ids = ['alice', ...Array.from({ length: 99 }, (_, i) => 'other' + i)];
  const days = await b.listAll('social_days', [q.equal('userId', ids), q.greaterEqual('date', '2026-10-09')]);
  assert.equal(days[0].userId, 'alice');
});

test('only the validated caller can resolve their account and enqueue remember', async t => {
  const { a, jobs } = fixture(t);
  assert.equal(await a.user('bob'), null);
  assert.equal((await a.user('alice')).$id, 'alice');
  const body = { action: 'remember', userId: 'alice', conversationId: 'chat1' };
  await a.runAsync(body);
  await assert.rejects(a.runAsync({ ...body, userId: 'bob' }), { status: 403 });
  await assert.rejects(a.runAsync({ ...body, action: 'other' }), { status: 403 });
  assert.deepEqual(jobs, [body]);
});

test('malformed identifiers, values, unsupported filters and forged metadata fail closed', async t => {
  const { a } = fixture(t);
  assert.throws(() => createStore({}, {}), { status: 401 });
  await assert.rejects(a.get('unsupported', 'x'), { status: 400 });
  for (const filter of ['broken', q.equal('a.b', 'no'), q.limit(-1), { method: 'other', attribute: 'status', values: [1] }]) {
    await assert.rejects(a.list('messages', [filter]), { status: 400 });
  }
  for (const data of [{ $id: 'fake' }, { name: {} }, { score: NaN }, { nested: [[]] }]) {
    await assert.rejects(a.create('messages', { ...data, userId: 'alice' }), { status: 400 });
  }
});

test('social handler allows only the recipient to accept and creates both share directions', async t => {
  const { default: social } = await import('../functions/social/src/main.js');
  const { a, b } = fixture(t);
  await a.upsert('people', 'alice', { userId: 'alice', username: 'alice' });
  await b.upsert('people', 'bob', { userId: 'bob', username: 'bob' });
  const invoke = (store, caller, bodyJson) => social({
    store, req: { headers: { 'x-appwrite-user-id': caller }, bodyJson },
    res: { json: (body, status = 200) => ({ body, status }) }, error: assert.fail, log: () => {},
  });
  const request = await invoke(a, 'alice', { action: 'request', userId: 'bob' });
  assert.equal(request.body.state, 'outgoing');
  const selfAccept = await invoke(a, 'alice', { action: 'respond', userId: 'bob', accept: true });
  assert.equal(selfAccept.status, 404);
  assert.equal((await a.list('shares')).length, 0);
  const accept = await invoke(b, 'bob', { action: 'respond', userId: 'alice', accept: true });
  assert.equal(accept.body.state, 'friends');
  const shares = await a.list('shares');
  assert.deepEqual(shares.map(r => r.ownerId).sort(), ['alice', 'bob']);
});

test('Atom graph loader filters retired memories and isolates private edges', async t => {
  const { loadGraph } = await import('../functions/atom-chat/src/memory.js');
  const { a, b } = fixture(t);
  await a.create('memories', { userId: 'alice', status: 'active' });
  await a.create('memories', { userId: 'alice', status: 'retired' });
  await a.create('edges', { userId: 'alice' });
  const graph = await loadGraph(a, 'alice');
  assert.equal(graph.memories.length, 1);
  assert.equal(graph.edges.length, 1);
  assert.deepEqual(await loadGraph(b, 'alice'), { memories: [], edges: [] });
});


test('an old request cannot rewrite deleted data or mutate a later session for the same owner', async t => {
  const { db, sqlite, store, a } = fixture(t);
  await a.upsert('profiles', 'alice', { userId: 'alice', name: 'Old' });
  await deleteAccount(db, 'alice');
  await assert.rejects(a.create('memories', { userId: 'alice', text: 'stale job' }), { status: 401 });
  await assert.rejects(a.createOnce('handles', 'alice', { userId: 'alice' }), { status: 401 });
  assert.equal(sqlite.prepare('SELECT count(*) n FROM openwatch_rows').get().n, 0);
  const fresh = store('alice', 'c'.repeat(64));
  await fresh.upsert('profiles', 'alice', { userId: 'alice', name: 'New' });
  await assert.rejects(a.upsert('profiles', 'alice', { userId: 'alice', name: 'Stale' }), { status: 401 });
  await assert.rejects(a.update('profiles', 'alice', { name: 'Stale' }), { status: 401 });
  await assert.rejects(a.remove('profiles', 'alice'), { status: 401 });
  assert.equal((await fresh.get('profiles', 'alice')).name, 'New');
});

test('writes require the original unexpired session and its owner', async t => {
  const { sqlite, a } = fixture(t);
  const write = () => a.create('nudges', { fromId: 'alice', toId: 'bob' });
  sqlite.exec("UPDATE openwatch_sessions SET user_id='bob' WHERE user_id='alice'");
  await assert.rejects(write(), { status: 401 });
  sqlite.exec("UPDATE openwatch_sessions SET user_id='alice', expires_at=0");
  await assert.rejects(write(), { status: 401 });
  assert.equal(sqlite.prepare('SELECT count(*) n FROM openwatch_rows').get().n, 0);
});
