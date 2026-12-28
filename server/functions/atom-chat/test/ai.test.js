import assert from 'node:assert/strict';
import test from 'node:test';
import { complete } from '../src/ai.js';

const model = 'deepseek/deepseek-v4.1-flash-1214';
const messages = [{ role: 'user', content: 'How was my week?' }];

function gateway(t, content, status = 200) {
  const key = process.env.AI_GATEWAY_API_KEY;
  process.env.AI_GATEWAY_API_KEY = 'offline-test';
  t.after(() => {
    if (key === undefined) delete process.env.AI_GATEWAY_API_KEY;
    else process.env.AI_GATEWAY_API_KEY = key;
  });
  const calls = [];
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    const body = JSON.parse(options.body);
    calls.push(body);
    assert.ok(url.endsWith('/chat/completions'));
    assert.equal(body.model, model);
    return Response.json({ choices: [{ message: { content } }] }, { status });
  });
  return calls;
}

test('chat ignores singular and plural model overrides', async (t) => {
  const calls = gateway(t, '  hello  ');
  const result = await complete(messages, { model: 'override', models: ['override'] });
  assert.deepEqual(result, { text: 'hello', model });
  assert.deepEqual(calls, [{ model, messages, stream: false, reasoning: { effort: 'high' } }]);
});

test('structured memory and rolling summaries share the fixed chat model', async (t) => {
  const calls = gateway(t, '{}');
  const schema = { type: 'object', properties: {} };
  await complete(messages, { schema, schemaName: 'memory_update', effort: 'medium' });
  await complete(messages, { effort: 'low' });
  assert.equal(calls.length, 2);
  assert.deepEqual(calls[0].response_format, {
    type: 'json_schema', json_schema: { name: 'memory_update', strict: true, schema },
  });
  assert.deepEqual(calls.map((call) => call.reasoning.effort), ['medium', 'low']);
});

test('gateway failure returns the error after one request', async (t) => {
  const calls = gateway(t, '', 503);
  await assert.rejects(complete(messages), /gateway .* 503/);
  assert.equal(calls.length, 1);
});

test('an empty response stops after one request', async (t) => {
  const calls = gateway(t, '   ');
  await assert.rejects(complete(messages), /empty reply/);
  assert.equal(calls.length, 1);
});

test('local retrieval ranks legacy and new text without requests or vector parsing', async (t) => {
  const { pickMemories } = await import('../src/context.js');
  const network = t.mock.method(globalThis, 'fetch', () => { throw new Error('unexpected network request'); });
  const unrelated = Array.from({ length: 12 }, (_, i) => ({ $id: String(i), text: 'Climbs hills' }));
  const legacy = { $id: 'legacy', text: 'Morning coffee', embedding: 'legacy value' };
  const fresh = { $id: 'fresh', text: 'Evening COFFEE' };
  const memories = [...unrelated, legacy, fresh];
  const original = structuredClone(memories);
  const graph = [{ source: 'legacy', target: '11', relation: 'related_to' }];
  const result = pickMemories(memories, graph, 'Morning coffee?');
  assert.deepEqual(result.top.slice(0, 2), [legacy, fresh]);
  assert.equal(result.top.length, 10);
  assert.deepEqual(result.neighbours, [unrelated[11]]);
  assert.deepEqual(memories, original);
  assert.equal(network.mock.callCount(), 0);
});

test('memory updates call only DeepSeek and distinguish changed numbers and negation', async (t) => {
  const { updateMemory } = await import('../src/memory.js');
  const old = { $id: 'old', kind: 'habit', text: 'Runs 5 km', embedding: '[0,1]', confidence: 0.7 };
  const created = [], updated = [];
  const aw = {
    list: async (table) => table === 'memories' ? [old] : [],
    update: async (table, id, patch) => updated.push({ table, id, patch }),
    create: async (table, row) => {
      assert.equal(table, 'memories');
      created.push(row);
      return { ...row, $id: String(created.length) };
    },
  };
  const add = [' Runs  5 KM ', 'Runs 10 km', 'No longer runs 5 km'].map((text) => ({ kind: 'habit', text, confidence: 0.9 }));
  const calls = gateway(t, JSON.stringify({ add, confirm: [], retire: [], links: [] }));
  await updateMemory(aw, 'test', 'I run 10 km now');
  assert.equal(calls.length, 1);
  assert.equal(updated.length, 1);
  assert.equal(updated[0].id, 'old');
  assert.ok(!('embedding' in updated[0].patch));
  assert.deepEqual(created.map((row) => row.text), ['Runs 10 km', 'No longer runs 5 km']);
  assert.ok(created.every((row) => !('embedding' in row)));
});

test('chat handler sends one model request with locally selected memories', async (t) => {
  const { default: handler } = await import('../src/main.js');
  const previous = process.env.AI_GATEWAY_API_KEY;
  process.env.AI_GATEWAY_API_KEY = 'offline-test';
  t.after(() => {
    if (previous === undefined) delete process.env.AI_GATEWAY_API_KEY;
    else process.env.AI_GATEWAY_API_KEY = previous;
  });
  const requests = [];
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    if (url.includes('/tablesdb/')) {
      if (url.includes('/memories/rows?')) {
        return Response.json({ rows: [{ $id: 'm', kind: 'habit', text: 'Runs at sunrise', embedding: 'legacy' }] });
      }
      if (url.includes('/rows/')) return Response.json({}, { status: 404 });
      return Response.json({ rows: [] });
    }
    if (url.endsWith('/executions')) return Response.json({});
    requests.push({ url, body: JSON.parse(options.body) });
    return Response.json({ choices: [{ message: { content: 'Good morning.' } }] });
  });
  const response = await handler({
    req: {
      headers: { 'x-appwrite-user-id': 'tester' },
      bodyJson: { conversationId: 'test', message: 'When do I run?', model: 'override', models: ['override'] },
    },
    res: { json: (body) => body },
    log: () => {},
    error: (message) => assert.fail(message),
  });
  assert.deepEqual(response, { reply: 'Good morning.', model, conversationId: 'test', memoriesUsed: 1 });
  assert.equal(requests.length, 1);
  assert.ok(requests[0].url.endsWith('/chat/completions'));
  assert.equal(requests[0].body.model, model);
  assert.match(requests[0].body.messages[0].content, /Runs at sunrise/);
});

test('the Worker store supplies the key for chat, memory and summaries', async (t) => {
  const { default: handler } = await import('../src/main.js');
  const { updateMemory, foldSummary } = await import('../src/memory.js');
  const attempts = [];
  t.mock.method(globalThis, 'fetch', async (url, options) => {
    assert.equal(url, 'https://ai-gateway.vercel.sh/v1/chat/completions');
    assert.equal(options.headers.Authorization, 'Bearer fixture-key');
    const body = JSON.parse(options.body);
    assert.equal(body.apiKey, undefined);
    attempts.push(body.reasoning.effort);
    const content = body.response_format
      ? '{"add":[],"confirm":[],"retire":[],"links":[]}' : 'OK';
    return Response.json({ choices: [{ message: { content } }] });
  });
  const store = {
    apiKey: 'fixture-key',
    get: async () => null,
    list: async (table) => table === 'messages' ? [{ role: 'user', text: 'Hello' }] : [],
    create: async () => {},
    update: async () => {},
    runAsync: async () => {},
  };
  const response = await handler({
    store, log: () => {}, error: (message) => assert.fail(message),
    req: {
      headers: { 'x-appwrite-user-id': 'tester' },
      bodyJson: { conversationId: 'test', message: 'Hello', apiKey: 'ignored' },
    },
    res: { json: body => body },
  });
  assert.equal(response.reply, 'OK');
  await updateMemory(store, 'tester', 'Hello');
  assert.equal(await foldSummary(store, 'tester', { $id: 'test', messageCount: 4 }, 2), true);
  assert.deepEqual(attempts, ['high', 'medium', 'low']);
});
