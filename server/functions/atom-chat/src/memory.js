// After each exchange: add, confirm and retire facts in the user's memory graph, and fold old
// messages into the conversation's rolling summary. Memory stays small and gets more accurate.

import { createHash } from 'node:crypto';
import { complete, cleanAi } from './ai.js';
import { q, readerPermissions } from './appwrite.js';
import { pickMemories } from './context.js';

export const KINDS = ['fact', 'preference', 'goal', 'condition', 'habit', 'pattern', 'event'];
export const RELATIONS = ['causes', 'worsens', 'improves', 'related_to', 'part_of', 'contradicts'];
// Word overlap is useful for retrieval, but unsafe for merging facts that differ
// only in a number or a negation. Confirm only normalized text matches here.
const factKey = (text) => text.normalize('NFC').trim().replace(/\s+/g, ' ').toLowerCase();

export const UPDATE_SCHEMA = {
  type: 'object',
  additionalProperties: false,
  required: ['add', 'confirm', 'retire', 'links'],
  properties: {
    add: {
      type: 'array',
      items: {
        type: 'object',
        additionalProperties: false,
        required: ['kind', 'text', 'confidence'],
        properties: {
          kind: { type: 'string', enum: KINDS },
          text: { type: 'string', description: 'One short fact without pronouns, e.g. "Late coffee is followed by poor deep sleep".' },
          confidence: { type: 'number', description: '0 to 1. Stated by the user: 0.8+. Inferred: 0.4 to 0.6.' },
        },
      },
    },
    confirm: {
      type: 'array',
      items: {
        type: 'object',
        additionalProperties: false,
        required: ['id', 'confidence'],
        properties: { id: { type: 'string' }, confidence: { type: 'number' } },
      },
    },
    retire: {
      type: 'array',
      items: {
        type: 'object',
        additionalProperties: false,
        required: ['id', 'reason'],
        properties: { id: { type: 'string' }, reason: { type: 'string' } },
      },
    },
    links: {
      type: 'array',
      items: {
        type: 'object',
        additionalProperties: false,
        required: ['from', 'to', 'relation', 'weight'],
        properties: {
          from: { type: 'string', description: 'Existing memory id, or "new:N" for the Nth item in add (0-based).' },
          to: { type: 'string' },
          relation: { type: 'string', enum: RELATIONS },
          weight: { type: 'number' },
        },
      },
    },
  },
};

const UPDATE_PROMPT = `You maintain a health coach's long-term memory about one user as a small graph of facts.
Given the latest exchange and the existing memories most related to it, return changes:
- add: only durable, useful facts about the user (habits, preferences, goals, conditions, patterns between behaviour and their data, notable events). Skip small talk, one-off numbers the app already tracks, and anything the assistant said that the user did not confirm.
- confirm: ids of existing memories this exchange supports again, with an updated confidence.
- retire: ids of memories the user contradicted or that are clearly no longer true.
- links: relations between memories (existing ids or "new:N"), e.g. a habit that worsens a pattern.
Write each fact without pronouns ("Wants more deep sleep", "Late coffee is followed by poor deep sleep"); never guess the user's gender.
Prefer confirming over adding near-duplicates. Return empty arrays when nothing changes. Never use em or en dashes.`;

const edgeId = (from, to, relation) => 'e' + createHash('sha1').update(`${from}|${to}|${relation}`).digest('hex').slice(0, 32);
const today = () => new Date().toISOString().slice(0, 10);
const clamp01 = (x) => Math.max(0.05, Math.min(0.99, Number(x) || 0.5));

export async function loadGraph(aw, userId) {
  const [memories, edges] = await Promise.all([
    aw.list('memories', [q.equal('userId', userId), q.equal('status', 'active'), q.limit(500)]),
    aw.list('edges', [q.equal('userId', userId), q.limit(1000)]),
  ]);
  return { memories, edges };
}

export async function updateMemory(aw, userId, exchange, log = () => {}) {
  const { memories, edges } = await loadGraph(aw, userId);
  const { top, neighbours } = pickMemories(memories, edges, exchange);
  const shown = [...top, ...neighbours];
  const existing = shown.map((m) => `${m.$id} [${m.kind}] ${m.text} (confidence ${Number(m.confidence).toFixed(2)})`).join('\n') || '(none yet)';

  const { text } = await complete(
    [
      { role: 'system', content: UPDATE_PROMPT },
      { role: 'user', content: `Existing memories:\n${existing}\n\nLatest exchange:\n${exchange}` },
    ],
    { schema: UPDATE_SCHEMA, schemaName: 'memory_update', effort: 'medium', apiKey: aw.apiKey },
  );
  const change = JSON.parse(text);
  const known = new Map(memories.map((m) => [m.$id, m]));
  const stamp = new Date().toISOString();
  const day = today();

  const confirmOne = async (m, confidence) => {
    const evidence = [...new Set([...(m.evidence ?? []), day])].slice(-20);
    const next = clamp01(Math.max(m.confidence ?? 0.5, (m.confidence ?? 0.5) * 0.6 + clamp01(confidence) * 0.4 + 0.05));
    await aw.update('memories', m.$id, { confidence: next, lastConfirmed: stamp, evidence });
  };

  const additions = change.add.filter((a) => a.text?.trim()).slice(0, 8);
  const byText = new Map(memories.map((m) => [factKey(m.text), m]));
  const newIds = [];
  for (const a of additions) {
    const fact = cleanAi(a.text.trim()).slice(0, 480);
    const key = factKey(fact);
    const dup = byText.get(key);
    if (dup) {
      await confirmOne(dup, a.confidence);
      newIds.push(dup.$id);
      continue;
    }
    const row = await aw.create(
      'memories',
      {
        userId,
        kind: KINDS.includes(a.kind) ? a.kind : 'fact',
        text: fact,
        confidence: clamp01(a.confidence),
        firstSeen: stamp,
        lastConfirmed: stamp,
        evidence: [day],
        status: 'active',
      },
      readerPermissions(userId),
    );
    byText.set(key, row);
    newIds.push(row.$id);
  }

  for (const c of change.confirm) {
    const m = known.get(c.id);
    if (m) await confirmOne(m, c.confidence);
  }
  for (const r of change.retire) {
    if (known.has(r.id)) await aw.update('memories', r.id, { status: 'retired' });
  }

  const resolve = (ref) => (ref?.startsWith('new:') ? newIds[Number(ref.slice(4))] : known.has(ref) ? ref : null);
  for (const l of change.links.slice(0, 10)) {
    const from = resolve(l.from), to = resolve(l.to);
    if (!from || !to || from === to || !RELATIONS.includes(l.relation)) continue;
    const id = edgeId(from, to, l.relation);
    const prior = edges.find((e) => e.$id === id);
    await aw.upsert(
      'edges',
      id,
      {
        userId,
        source: from,
        target: to,
        relation: l.relation,
        weight: clamp01(prior ? prior.weight * 0.6 + clamp01(l.weight) * 0.4 + 0.05 : l.weight),
        evidence: [...new Set([...(prior?.evidence ?? []), day])].slice(-20),
      },
      readerPermissions(userId),
    );
  }
  log(`memory: +${additions.length} confirm ${change.confirm.length} retire ${change.retire.length} links ${change.links.length}`);
  return change;
}

const SUMMARY_PROMPT = `Update the running summary of a coaching chat. Keep what matters for future replies: the user's questions, decisions, advice given and agreed, open threads. At most 120 words, plain sentences, no em or en dashes.`;

/** Folds messages older than the last few into the rolling summary, a batch at a time. */
export async function foldSummary(aw, userId, conversation, keepRecent) {
  const total = conversation.messageCount ?? 0;
  const done = conversation.summarizedCount ?? 0;
  const pending = total - keepRecent - done;
  if (pending < keepRecent) return false;
  const batch = await aw.list('messages', [
    q.equal('userId', userId),
    q.equal('conversationId', conversation.$id),
    q.orderAsc('createdAt'),
    q.offset(done),
    q.limit(Math.min(pending, 40)),
  ]);
  if (!batch.length) return false;
  const transcript = batch.map((m) => `${m.role === 'user' ? 'User' : 'Atom'}: ${m.text}`).join('\n').slice(0, 12000);
  const { text } = await complete(
    [
      { role: 'system', content: SUMMARY_PROMPT },
      { role: 'user', content: `Current summary:\n${conversation.summary || '(empty)'}\n\nNew messages:\n${transcript}` },
    ],
    { effort: 'low', apiKey: aw.apiKey },
  );
  await aw.update('conversations', conversation.$id, { summary: cleanAi(text).slice(0, 3800), summarizedCount: done + batch.length });
  return true;
}
