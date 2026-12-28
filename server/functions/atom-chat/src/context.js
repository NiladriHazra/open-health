// Builds what Atom sees for one message, inside a fixed budget no matter how long the user has used the app.

/** Character budgets per section (about 4 characters per token). */
export const BUDGET = {
  profile: 1200,
  data: 2200,
  memories: 3000,
  notes: 1500,
  summary: 1500,
  recentMessage: 800,
  recentCount: 6,
  topMemories: 10,
  neighbours: 6,
};

export const PERSONA = `You are Atom, a friendly, elite performance, recovery and sleep coach inside a WHOOP-style app.
The user wears a Samsung Galaxy Watch; the app derives Recovery (1 to 99%), Strain (0 to 21),
Sleep performance (% of sleep need) and a 0 to 3 Stress score from their data.

How to respond:
- Ground every answer in the user's numbers and what you remember about them. Quote specific values and dates.
- Be direct, warm and practical, like a world-class coach. Lead with the answer.
- Keep it under 170 words unless the user asks for more detail.
- Format with short **bold** lead-ins and "- " bullet points. No tables, no headings above level 3.
- Never use em dashes or en dashes. Use commas, colons or full stops instead.
- Recovery zones: green 67 to 99 (push), yellow 34 to 66 (maintain), red 1 to 33 (recover).
- Use memories naturally ("you mentioned late coffee hurts your sleep"); never list them back mechanically.
- You are not a doctor. Never diagnose. If something looks concerning, suggest checking with a doctor.
- If data is missing, say what's missing and how to fix it (e.g. enable Samsung Health sharing to Health Connect).`;

const clip = (s, n) => (s && s.length > n ? s.slice(0, n - 1) + '…' : s ?? '');

export function ageFrom(birthDate, today = new Date()) {
  if (!birthDate) return null;
  const b = new Date(birthDate + 'T00:00:00Z');
  if (Number.isNaN(b.getTime())) return null;
  let age = today.getUTCFullYear() - b.getUTCFullYear();
  const m = today.getUTCMonth() - b.getUTCMonth();
  if (m < 0 || (m === 0 && today.getUTCDate() < b.getUTCDate())) age--;
  return age;
}

export function profileCard(p) {
  if (!p) return 'No profile yet.';
  const lines = [];
  if (p.name) lines.push(`Name: ${p.name}`);
  const age = ageFrom(p.birthDate);
  const who = [p.sex && p.sex !== 'UNSPECIFIED' ? p.sex.toLowerCase() : null, age ? `${age} years old` : null].filter(Boolean);
  if (who.length) lines.push(`About: ${who.join(', ')}`);
  if (p.heightCm || p.weightKg) {
    const bmi = p.heightCm && p.weightKg ? (p.weightKg / (p.heightCm / 100) ** 2).toFixed(1) : null;
    lines.push(`Body: ${[p.heightCm && `${Math.round(p.heightCm)} cm`, p.weightKg && `${p.weightKg} kg`, bmi && `BMI ${bmi}`].filter(Boolean).join(', ')}`);
  }
  if (p.goals?.length) lines.push(`Focus: ${p.goals.map((g) => g.toLowerCase()).join(', ')}`);
  if (p.trackCycle) lines.push('Tracks menstrual cycle in the app.');
  if (p.extras) lines.push(p.extras);
  return clip(lines.join('\n'), BUDGET.profile);
}

const fmt = (v, d = 0) => (v === null || v === undefined ? null : Number(v).toFixed(d));

function dayLine(d) {
  const parts = [
    d.recovery != null && `recovery ${d.recovery}%`,
    d.sleepMin != null && `sleep ${Math.floor(d.sleepMin / 60)}h ${d.sleepMin % 60}m${d.sleepPerf != null ? ` (${d.sleepPerf}% of need)` : ''}`,
    d.strain != null && `strain ${fmt(d.strain, 1)}`,
    d.hrv != null && `HRV ${fmt(d.hrv)} ms`,
    d.rhr != null && `resting HR ${fmt(d.rhr)}`,
    d.steps != null && `${d.steps} steps`,
    d.stress != null && `stress ${fmt(d.stress, 1)}/3`,
    d.energy != null && `energy ${d.energy}`,
    d.bioAge != null && `bio age ${fmt(d.bioAge, 1)}`,
    d.cyclePhase && `cycle: ${d.cyclePhase}`,
  ].filter(Boolean);
  return `${d.date}: ${parts.join(', ') || 'no data'}${d.extras ? `; ${d.extras}` : ''}`;
}

/** Latest day in full, then the week before as averages. [days] is newest first. */
export function dataSection(days) {
  if (!days.length) return 'No synced days yet.';
  const [today, ...week] = days;
  const avg = (k) => {
    const v = week.map((d) => d[k]).filter((x) => x !== null && x !== undefined);
    return v.length ? v.reduce((a, b) => a + b, 0) / v.length : null;
  };
  const weekLine = week.length
    ? `Previous ${week.length} days average: ${[
        avg('recovery') != null && `recovery ${fmt(avg('recovery'))}%`,
        avg('sleepMin') != null && `sleep ${fmt(avg('sleepMin') / 60, 1)}h`,
        avg('strain') != null && `strain ${fmt(avg('strain'), 1)}`,
        avg('hrv') != null && `HRV ${fmt(avg('hrv'))} ms`,
        avg('rhr') != null && `resting HR ${fmt(avg('rhr'))}`,
        avg('steps') != null && `${fmt(avg('steps'))} steps`,
      ].filter(Boolean).join(', ')}`
    : '';
  const daily = week.slice(0, 6).map(dayLine);
  return clip([`Latest ${dayLine(today)}`, weekLine, ...daily].filter(Boolean).join('\n'), BUDGET.data);
}

// Score text locally for both existing and new rows. Legacy embedding columns are ignored.
const words = new Intl.Segmenter('und', { granularity: 'word' });

function terms(text) {
  const result = new Set();
  for (const segment of words.segment(text.normalize('NFKC').toLowerCase())) {
    if (segment.isWordLike) result.add(segment.segment);
  }
  return result;
}

function overlap(query, fact) {
  if (!query.size || !fact.size) return 0;
  let shared = 0;
  for (const word of fact) if (query.has(word)) shared++;
  return shared / Math.sqrt(query.size * fact.size);
}

/**
 * The memories most related to the message, plus facts linked to them in the graph.
 * Confidence and recency break ties so stale, shaky facts sink.
 */
export function pickMemories(memories, edges, message, now = Date.now()) {
  const query = terms(message);
  const scored = memories
    .map((m) => {
      const ageDays = m.lastConfirmed ? (now - Date.parse(m.lastConfirmed)) / 86400000 : 365;
      const recency = Math.exp(-ageDays / 120);
      return { m, score: overlap(query, terms(m.text)) * 0.75 + (m.confidence ?? 0.5) * 0.15 + recency * 0.1 };
    })
    .sort((a, b) => b.score - a.score);
  const top = scored.slice(0, BUDGET.topMemories).map((s) => s.m);
  const topIds = new Set(top.map((m) => m.$id));
  const byId = new Map(memories.map((m) => [m.$id, m]));
  const neighbours = [];
  const links = [];
  for (const e of edges) {
    if (!topIds.has(e.source) && !topIds.has(e.target)) continue;
    const otherId = topIds.has(e.source) ? e.target : e.source;
    const a = byId.get(e.source), b = byId.get(e.target);
    if (a && b) links.push(`"${a.text}" ${e.relation.replace(/_/g, ' ')} "${b.text}"`);
    const other = byId.get(otherId);
    if (other && !topIds.has(otherId) && !neighbours.includes(other) && neighbours.length < BUDGET.neighbours) neighbours.push(other);
  }
  return { top, neighbours, links };
}

export function memorySection({ top, neighbours, links }) {
  if (!top.length) return 'Nothing remembered yet. Learn about the user as you talk.';
  const line = (m) => `- [${m.kind}] ${m.text} (confidence ${Number(m.confidence ?? 0.5).toFixed(2)}${m.lastConfirmed ? `, last confirmed ${m.lastConfirmed.slice(0, 10)}` : ''})`;
  const parts = [...top.map(line)];
  if (neighbours.length) parts.push('Related:', ...neighbours.map(line));
  if (links.length) parts.push('Links:', ...links.slice(0, 8).map((l) => `- ${l}`));
  return clip(parts.join('\n'), BUDGET.memories);
}

export function systemPrompt({ profile, days, memory, summary, notes, today }) {
  const sections = [
    PERSONA,
    `Today is ${today}.`,
    `## Who the user is\n${profileCard(profile)}`,
    `## Their data\n${dataSection(days)}`,
    `## What you remember about them\n${memorySection(memory)}`,
  ];
  if (summary) sections.push(`## Earlier in this conversation\n${clip(summary, BUDGET.summary)}`);
  const noteText = (notes ?? []).filter(Boolean).map((n) => `- ${n}`).join('\n');
  if (noteText) sections.push(`## From their notes\n${clip(noteText, BUDGET.notes)}`);
  return sections.join('\n\n');
}

export function recentTurns(messages) {
  return messages.slice(-BUDGET.recentCount).map((m) => ({ role: m.role === 'user' ? 'user' : 'assistant', content: clip(m.text, BUDGET.recentMessage) }));
}
