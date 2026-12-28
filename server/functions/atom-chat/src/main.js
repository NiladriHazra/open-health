// atom-chat: Atom's reply for one message, using a budgeted context built on the server.
//
// POST body (from the app):  { "conversationId": "...", "message": "...", "notes": ["..."] }
// Response:                  { "reply": "...", "model": "...", "conversationId": "...", "memoriesUsed": 7 }
//
// After replying it queues itself with { "action": "remember", ... } to update the memory graph
// and the rolling summary, so the user never waits for that work.

import { appwrite, q, ownerPermissions, readerPermissions } from './appwrite.js';
import { complete, cleanAi } from './ai.js';
import { BUDGET, systemPrompt, pickMemories, recentTurns } from './context.js';
import { loadGraph, updateMemory, foldSummary } from './memory.js';

const ID = /^[A-Za-z0-9][A-Za-z0-9._-]{0,35}$/;

function parse(req) {
  if (req.bodyJson && typeof req.bodyJson === 'object') return req.bodyJson;
  try {
    return JSON.parse(req.bodyText || req.body || '{}');
  } catch {
    return {};
  }
}

export default async ({ req, res, log, error, store }) => {
  const body = parse(req);
  const caller = req.headers['x-appwrite-user-id'];
  // A signed-in caller is always themselves; only the server's own background run may name a user.
  const userId = caller || (body.action === 'remember' ? body.userId : null);
  if (!userId) return res.json({ error: 'Sign in first.' }, 401);
  return handleChat({ store: store ?? appwrite(req), userId: userId, body, res, log, error });
};

export async function handleChat({ store: aw, userId, body, res, log, error }) {

  try {
    if (body.action === 'remember') return res.json(await remember(aw, userId, body, log));
    return res.json(await chat(aw, userId, body, log));
  } catch (e) {
    error(e.stack || String(e));
    return res.json({ error: 'Atom could not answer right now. Try again in a moment.' }, 500);
  }
}

async function chat(aw, userId, body, log) {
  const message = String(body.message ?? '').trim().slice(0, 4000);
  const conversationId = String(body.conversationId ?? '');
  if (!message) throw new Error('empty message');
  if (!ID.test(conversationId)) throw new Error('bad conversationId');
  const notes = Array.isArray(body.notes) ? body.notes.map(String).slice(0, 10) : [];

  const [profile, days, conversation, recent, graph] = await Promise.all([
    aw.get('profiles', userId),
    aw.list('days', [q.equal('userId', userId), q.orderDesc('date'), q.limit(8)]),
    aw.get('conversations', conversationId),
    aw.list('messages', [q.equal('userId', userId), q.equal('conversationId', conversationId), q.orderDesc('createdAt'), q.limit(BUDGET.recentCount)]),
    loadGraph(aw, userId),
  ]);
  if (conversation && conversation.userId !== userId) throw new Error('conversation belongs to someone else');

  const memory = pickMemories(graph.memories, graph.edges, message);
  const system = systemPrompt({
    profile,
    days,
    memory,
    summary: conversation?.summary,
    notes,
    today: new Date().toISOString().slice(0, 10),
  });
  const { text, model } = await complete([
    { role: 'system', content: system },
    ...recentTurns(recent.reverse()),
    { role: 'user', content: message },
  ], { apiKey: aw.apiKey });
  const reply = cleanAi(text);

  const now = Date.now();
  const count = (conversation?.messageCount ?? 0) + 2;
  if (conversation) {
    await aw.update('conversations', conversationId, { updatedAt: new Date(now).toISOString(), messageCount: count });
  } else {
    await aw.create(
      'conversations',
      { userId, title: message.slice(0, 80), summary: '', summarizedCount: 0, messageCount: count, updatedAt: new Date(now).toISOString() },
      ownerPermissions(userId),
      conversationId,
    );
  }
  await aw.create('messages', { userId, conversationId, role: 'user', text: message, createdAt: new Date(now).toISOString() }, readerPermissions(userId));
  await aw.create('messages', { userId, conversationId, role: 'assistant', text: reply.slice(0, 16000), createdAt: new Date(now + 1).toISOString() }, readerPermissions(userId));

  try {
    await aw.runAsync({ action: 'remember', userId, conversationId, exchange: `User: ${message}\nAtom: ${reply}`.slice(0, 6000) });
  } catch (e) {
    log(`could not queue memory update: ${e.message}`);
  }
  log(`chat ok: model ${model}, memories ${memory.top.length}+${memory.neighbours.length}, system ${system.length} chars`);
  return { reply, model, conversationId, memoriesUsed: memory.top.length + memory.neighbours.length };
}

async function remember(aw, userId, body, log) {
  const result = { memory: null, summarized: false };
  if (body.exchange) result.memory = await updateMemory(aw, userId, String(body.exchange), log);
  if (body.conversationId && ID.test(body.conversationId)) {
    const conversation = await aw.get('conversations', body.conversationId);
    if (conversation && conversation.userId === userId) result.summarized = await foldSummary(aw, userId, conversation, BUDGET.recentCount);
  }
  return result;
}
