import test from 'node:test';
import assert from 'node:assert/strict';
import { DatabaseSync } from 'node:sqlite';
import { readFileSync } from 'node:fs';
import { handle } from './worker.js';
import { deleteAccount } from './account.js';
import { createHash } from 'node:crypto';

function fixture(t) {
  const db = new DatabaseSync(':memory:');
  db.exec(readFileSync(new URL('schema.sql', import.meta.url), 'utf8'));
  t.after(() => db.close());
  const env = {
    OPENWATCH_ENABLED: 'true',
    DB: {
      batch: async statements => { for (const statement of statements) await statement.run(); },
      prepare: sql => ({ bind: (...args) => ({
        first: async () => db.prepare(sql).get(...args) ?? null,
        all: async () => ({ results: db.prepare(sql).all(...args) }),
        run: async () => db.prepare(sql).run(...args),
      }) }),
    },
  };
  const validToken = 'ow_' + 'a'.repeat(64);
  db.prepare("INSERT INTO openwatch_sessions VALUES(?,'alice','','',?)")
    .run(createHash('sha256').update(validToken).digest('hex'), Date.now() + 60000);
  const auth = async (_, token) => {
    assert.equal(token, validToken);
    return { $id: 'alice', email: 'alice@example.invalid', status: true };
  };
  const send = (path, payload, verify = auth, token = 'Bearer ' + validToken) =>
    handle(new Request('https://example.invalid' + path, {
      method: path.startsWith('/tablesdb') ? 'PUT' : 'POST',
      headers: { authorization: token, 'content-type': 'application/json', 'x-appwrite-user-id': 'bob' },
      body: JSON.stringify(payload),
    }), env, {}, verify);
  return { db, env, send };
}
const profile = '/tablesdb/openwatch/tables/profiles/rows/alice';
const days = '/tablesdb/openwatch/tables/days/rows/alice_20261215';
const payload = { data: { userId: 'alice', name: 'Test', goals: ['Sleep'] }, permissions: ['read("any")'] };

test('disabled migration and invalid sessions cannot write', async t => {
  const { send, env, db } = fixture(t);
  env.OPENWATCH_ENABLED = 'false';
  assert.equal((await send(profile, payload)).status, 503);
  env.OPENWATCH_ENABLED = 'true';
  assert.equal((await send(profile, payload, undefined, '')).status, 401);
  assert.equal((await send(profile, payload, async () => null)).status, 401);
  assert.equal((await send(profile, payload, async () => ({ $id:'guest', status:true }))).status, 403);
  assert.equal(db.prepare('select count(*) n from openwatch_rows').get().n, 0);
});
test('only verified owner can upload profile and daily summaries', async t => {
  const { send, db } = fixture(t);
  const reply = await send(profile, payload);
  assert.equal(reply.status, 200);
  assert.equal((await reply.json()).$id, 'alice');
  assert.equal((await send(profile, { data: {userId: 'bob'} })).status, 403);
  assert.equal((await send(profile, { data: {userId: 'alice', unsupported: true} })).status, 403);
  assert.equal((await send(days, {data:{userId:'alice',date:'2026-12-14'}})).status, 403);
  assert.equal((await send(days, {data:{userId:'alice',date:'2026-12-15',steps:20}})).status, 200);
  assert.equal(db.prepare('select count(*) n from openwatch_rows').get().n, 2);
});
test('Android social envelope uses verified identity, no public memory write', async t => {
  const { send } = fixture(t);
  const action = (name, data) => send('/functions/' + name + '/executions', { body:JSON.stringify(data), async:false });
  const response = await (await action('social', {action:'me'})).json();
  assert.equal(response.responseStatusCode, 200);
  assert.equal(JSON.parse(response.responseBody).suggestion.username, 'alice');
  assert.equal((await action('atom-chat', {action:'remember',userId:'bob'})).status, 400);
  assert.equal((await action('atom-chat', {message:'test'})).status, 503);
  assert.equal((await action('unknown', {})).status, 404);
});
test('guest invitation does not read account data', async () => {
  const response = await handle(new Request('https://example.invalid/?u=alice'), {}, {});
  assert.match(await response.text(), /openwatch:\/\/localhost\/friend\/alice/);
});

test('chat stores both turns and uses only Flash 1214 for the reply and background memory', async t => {
  const { db, env } = fixture(t);
  const jobs = [];
  const ctx = { waitUntil: job => jobs.push(job) };
  env.AI_GATEWAY_API_KEY = 'fixture';
  env.CHAT_LIMITER = { limit: async ({key}) => ({success: key === 'alice'}) };
  const models = [];
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.ok(url.endsWith('/chat/completions'));
    const body = JSON.parse(options.body);
    models.push(body.model);
    const content = body.response_format ? '{"add":[{"kind":"preference","text":"Enjoys walks","confidence":0.9}],"confirm":[],"retire":[],"links":[]}' : 'A synthetic reply';
    return Response.json({choices:[{message:{content}}]});
  });
  const response = await handle(new Request('https://example.invalid/functions/atom-chat/executions', {
    method:'POST', headers:{authorization:'Bearer ow_'+'a'.repeat(64),'content-type':'application/json'},
    body: JSON.stringify({async:false,body:JSON.stringify({conversationId:'c1',message:'Hello', model:'override'})}),
  }), env, ctx, async () => ({ $id:'alice',email:'alice@example.invalid' }));
  const result = await response.json();
  assert.equal(result.responseStatusCode, 200);
  assert.equal(JSON.parse(result.responseBody).reply, 'A synthetic reply');
  assert.equal(db.prepare("SELECT count(*) n FROM openwatch_rows WHERE table_id='messages' AND owner_id='alice'").get().n, 2);
  assert.equal(jobs.length, 1);
  const [job] = await Promise.all(jobs);
  assert.equal(job.responseStatusCode, 200);
  assert.equal(db.prepare("SELECT count(*) n FROM openwatch_rows WHERE table_id='memories' AND owner_id='alice'").get().n, 1);
  assert.deepEqual(models, Array(2).fill('deepseek/deepseek-v4.1-flash-1214'));
});

test('stateless Atom accepts only authenticated, rate-limited calls, strips overrides and never writes messages', async t => {
  const { env, send, db } = fixture(t);
  const path = '/chat/completions';
  const payload = { messages:[{role:'user',content:'hello'}], model:'override', providerOptions:{}, stream:true };
  assert.equal((await send(path, payload, undefined, '')).status, 401);
  assert.equal((await send(path, payload)).status, 503);
  env.AI_GATEWAY_API_KEY = 'fixture';
  env.CHAT_LIMITER = { limit:async () => ({success:false}) };
  assert.equal((await send(path, payload)).status, 429);
  env.CHAT_LIMITER = { limit:async ({key}) => ({success:key === 'alice'}) };
  const mock = t.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.equal(url, 'https://ai-gateway.vercel.sh/v1/chat/completions');
    assert.equal(options.headers.authorization, 'Bearer fixture');
    const data = JSON.parse(options.body);
    assert.equal(data.model, 'deepseek/deepseek-v4.1-flash-1214');
    assert.equal(data.providerOptions, undefined);
    return new Response('data: [DONE]\n\n');
  });
  const parts = url => ({ messages:[{role:'user',content:[{type:'image_url',image_url:{url}}]}] });
  assert.equal((await send(path, parts('https://example.invalid/picture'))).status, 400);
  assert.equal((await send(path, parts('data:image/jpeg;base64,YWJj'))).status, 200);
  const r = await send(path, payload);
  assert.equal(r.headers.get('content-type'), 'text/event-stream');
  assert.equal(await r.text(), 'data: [DONE]\n\n');
  assert.equal(mock.mock.callCount(), 2);
  assert.equal(db.prepare('select count(*) n from openwatch_rows').get().n, 0);
});

test('a queued Atom job cannot recreate a memory after deletion during model inference', async t => {
  const { db, env } = fixture(t);
  const jobs = [];
  let deleted = false;
  env.AI_GATEWAY_API_KEY = 'fixture';
  env.CHAT_LIMITER = { limit: async () => ({success: true}) };
  t.mock.method(globalThis, 'fetch', async (_, options) => {
    let content = 'A synthetic reply';
    if (JSON.parse(options.body).response_format) {
      await deleteAccount(env.DB, 'alice');
      deleted = true;
      content = JSON.stringify({add:[{kind:'preference',text:'Enjoys walks',confidence:0.9}],confirm:[],retire:[],links:[]});
    }
    return Response.json({choices:[{message:{content}}]});
  });
  const response = await handle(new Request('https://example.invalid/functions/atom-chat/executions', {
    method:'POST', headers:{authorization:'Bearer ow_'+'a'.repeat(64),'content-type':'application/json'},
    body: JSON.stringify({async:false,body:JSON.stringify({conversationId:'c1',message:'Hello'})}),
  }), env, {waitUntil: job => jobs.push(job)});
  assert.equal((await response.json()).responseStatusCode, 200);
  assert.equal(jobs.length, 1);
  await Promise.all(jobs);
  assert.equal(deleted, true);
  assert.equal(db.prepare('SELECT count(*) n FROM openwatch_rows').get().n, 0);
});
