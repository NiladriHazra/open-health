// social: friends, sharing, challenges and nudges for OpenWatch.
//
// POST { "action": "...", ... } as the signed-in user (see server/README.md for every action).
// Everything that must not trust the app happens here: username uniqueness, contact matching,
// who may see what, challenge scoring and nudge limits. Rows are written with the API key and
// carry row permissions for exactly the people allowed to read them; friends' health data is only
// ever returned through this function, filtered by what its owner chose to share with the caller.

import { createHash } from 'node:crypto';
import { appwrite, q, read } from './appwrite.js';
import * as R from './rules.js';

class Fail extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}
const fail = (status, code, message) => {
  throw new Fail(status, code, message);
};

const h = (s) => createHash('sha256').update(s).digest('hex').slice(0, 32);
const pairId = (a, b) => 'f' + h([a, b].sort().join(':'));
const shareId = (owner, viewer) => 's' + h(`${owner}>${viewer}`);
const dayId = (user, date) => 'd' + h(`${user}|${date}`);
const contactId = (user, kind) => 'c' + h(`${user}|${kind}`);
const now = () => new Date().toISOString();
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
  const caller = req.headers['x-appwrite-user-id'];
  if (!caller) return res.json({ error: 'sign_in', message: 'Sign in first.' }, 401);
  const body = parse(req);
  return handleSocial({ store: store ?? appwrite(req), userId: caller, body, res, log, error });
};

export async function handleSocial({ store: aw, userId: caller, body, res, log, error }) {
  const ctx = { aw, me: caller, body, today: R.clientToday(body.today), log };
  try {
    const handler = Object.hasOwn(ACTIONS, body.action) && ACTIONS[body.action];
    if (!handler) fail(400, 'bad_request', 'Unknown action.');
    return res.json(await handler(ctx));
  } catch (e) {
    if (e instanceof Fail) return res.json({ error: e.code, message: e.message }, e.status);
    error(e.stack || String(e));
    return res.json({ error: 'server_error', message: 'Something went wrong. Try again.' }, 500);
  }
}

// ---- Who is calling ---------------------------------------------------------------------------

/** The caller's Appwrite user, or a sign_in failure for anonymous sessions. */
async function account(ctx) {
  if (ctx.account) return ctx.account;
  const u = await ctx.aw.user(ctx.me);
  if (!u) fail(401, 'sign_in', 'Sign in first.');
  const real = !!u.email || !!u.phone || (u.labels ?? []).includes('google');
  if (!real) fail(403, 'sign_in', 'Sign in with Google to add friends.');
  ctx.account = u;
  return u;
}

/** The caller's social profile; fails until they have picked a username. */
async function profile(ctx) {
  if (ctx.person) return ctx.person;
  const p = await ctx.aw.get('people', ctx.me);
  if (!p) {
    await account(ctx);
    fail(409, 'no_username', 'Pick a username first.');
  }
  ctx.person = p;
  return p;
}

const publicPerson = (p) => (p ? { userId: p.userId, username: p.username, name: p.name || p.username, color: p.color || 'SKY' } : null);

function mePayload(p) {
  return {
    ...publicPerson(p),
    paused: !!p.paused,
    discoverEmail: p.discoverEmail !== false,
    phoneSet: !!p.phoneSet,
    defaults: R.cleanCategories(p.defaults),
  };
}

async function peopleById(aw, ids) {
  const unique = [...new Set(ids)].filter(Boolean);
  const out = new Map();
  for (let i = 0; i < unique.length; i += 100) {
    for (const p of await aw.listAll('people', [q.equal('userId', unique.slice(i, i + 100))])) out.set(p.userId, p);
  }
  return out;
}

/** Every friendship row that involves the caller and that the caller may see. */
async function relations(ctx) {
  if (ctx.relations) return ctx.relations;
  const [a, b] = await Promise.all([
    ctx.aw.listAll('friendships', [q.equal('userA', ctx.me)]),
    ctx.aw.listAll('friendships', [q.equal('userB', ctx.me)]),
  ]);
  const rows = [...a, ...b].map((r) => ({ ...r, other: r.userA === ctx.me ? r.userB : r.userA }));
  ctx.blocked = new Set(rows.filter(r => r.status === 'blocked').map(r => r.other));
  ctx.relations = rows.filter(r => r.status !== 'blocked' || r.blockedBy === ctx.me);
  return ctx.relations;
}

// Hide shared challenges before loading anyone's scores. Final standings may still
// include a former member, so check the snapshot as well as the current roster.
function visibleChallenge(ctx, c) {
  if (!ctx.blocked.size) return true;
  const ids = [c.creatorId, ...c.memberIds, ...(c.invitedIds ?? []), ...(c.winnerIds ?? [])];
  if (ids.some(id => ctx.blocked.has(id))) return false;
  if (!c.results) return true;
  const results = parseJson(c.results);
  return Array.isArray(results) && !results.some(s => ctx.blocked.has(s.userId));
}

/** The relationship row between the caller and [other], including a block by [other]. */
const relationRow = (ctx, other) => ctx.aw.get('friendships', pairId(ctx.me, other));

function stateOf(row, me) {
  if (!row) return 'none';
  if (row.status === 'accepted') return 'friends';
  if (row.status === 'blocked') return row.blockedBy === me ? 'blocked' : 'none';
  return row.requester === me ? 'outgoing' : 'incoming';
}

async function requireFriend(ctx, other) {
  if (!ID.test(String(other ?? ''))) fail(400, 'bad_request', 'Pick a friend.');
  const row = await relationRow(ctx, other);
  if (!row || row.status !== 'accepted') fail(403, 'not_friends', 'You are not friends yet.');
  return row;
}

// ---- Actions ----------------------------------------------------------------------------------

const ACTIONS = {
  /** Signed in? Has a username? Plus a suggested username for first-time setup. */
  async me(ctx) {
    const u = await account(ctx).catch((e) => {
      if (e instanceof Fail && e.code === 'sign_in') return null;
      throw e;
    });
    if (!u) return { signedIn: false, me: null };
    const p = await ctx.aw.get('people', ctx.me);
    if (p) return { signedIn: true, me: mePayload(p) };
    return { signedIn: true, me: null, suggestion: await suggestion(ctx, u) };
  },

  async check(ctx) {
    await account(ctx);
    const username = R.normalizeUsername(ctx.body.username);
    const problem = R.usernameProblem(username);
    if (problem) return { username, available: false, problem };
    const taken = await ctx.aw.get('handles', username);
    const available = !taken || taken.userId === ctx.me;
    return { username, available, problem: available ? null : 'taken', ideas: available ? [] : await freeIdeas(ctx.aw, username) };
  },

  /** First-time setup or a username change. Name and colour may come along. */
  async claim(ctx) {
    const u = await account(ctx);
    const username = R.normalizeUsername(ctx.body.username);
    const problem = R.usernameProblem(username);
    if (problem) fail(400, problem, 'That username is not allowed.');
    const existing = await ctx.aw.get('people', ctx.me);
    const handle = await ctx.aw.get('handles', username);
    if (handle && handle.userId !== ctx.me) fail(409, 'taken', 'That username is taken.');
    if (!handle) {
      const created = await ctx.aw.createOnce('handles', username, { userId: ctx.me, username }, []);
      if (!created) fail(409, 'taken', 'That username is taken.');
    }
    if (existing?.username && existing.username !== username) await ctx.aw.remove('handles', existing.username);
    const color = R.COLORS.includes(ctx.body.color) ? ctx.body.color : existing?.color || 'SKY';
    const name = R.cleanName(ctx.body.name) || existing?.name || R.cleanName(u.name) || username;
    const data = {
      userId: ctx.me,
      username,
      name,
      color,
      paused: existing?.paused ?? false,
      discoverEmail: existing?.discoverEmail ?? true,
      phoneSet: existing?.phoneSet ?? false,
      defaults: existing?.defaults ?? R.DEFAULT_SHARES,
      updatedAt: now(),
    };
    const p = await ctx.aw.upsert('people', ctx.me, data, read(ctx.me));
    if (!existing && data.discoverEmail) await registerEmail(ctx, u);
    return { me: mePayload(p) };
  },

  /** Name, colour, pause, discoverability, phone for contact matching, defaults for new friends. */
  async settings(ctx) {
    const p = await profile(ctx);
    const b = ctx.body;
    const patch = { updatedAt: now() };
    if (b.name !== undefined) patch.name = R.cleanName(b.name) || p.name;
    if (b.color !== undefined && R.COLORS.includes(b.color)) patch.color = b.color;
    if (typeof b.paused === 'boolean') patch.paused = b.paused;
    if (b.defaults !== undefined) patch.defaults = R.cleanCategories(b.defaults);
    if (typeof b.discoverEmail === 'boolean') {
      patch.discoverEmail = b.discoverEmail;
      if (b.discoverEmail) await registerEmail(ctx, await account(ctx));
      else await ctx.aw.remove('contact_hashes', contactId(ctx.me, 'email'));
    }
    if (b.phone !== undefined) {
      const phone = b.phone === null || b.phone === '' ? null : R.normalizePhone(b.phone);
      if (b.phone && !phone) fail(400, 'bad_phone', 'That phone number looks too short.');
      if (phone) {
        const salt = saltOrFail(ctx);
        await ctx.aw.upsert('contact_hashes', contactId(ctx.me, 'phone'), { userId: ctx.me, kind: 'phone', hash: R.contactHash(salt, 'phone', phone) }, []);
      } else {
        await ctx.aw.remove('contact_hashes', contactId(ctx.me, 'phone'));
      }
      patch.phoneSet = !!phone;
    }
    const updated = await ctx.aw.update('people', ctx.me, patch);
    return { me: mePayload(updated) };
  },

  async salt(ctx) {
    await profile(ctx);
    return { salt: saltOrFail(ctx) };
  },

  /** Exact username lookup; a user who blocked the caller is simply not found. */
  async find(ctx) {
    await profile(ctx);
    const username = R.normalizeUsername(ctx.body.username);
    if (R.usernameProblem(username)) return { user: null };
    const handle = await ctx.aw.get('handles', username);
    if (!handle) return { user: null };
    const [p, row] = await Promise.all([ctx.aw.get('people', handle.userId), relationRow(ctx, handle.userId)]);
    if (!p || (row?.status === 'blocked' && row.blockedBy !== ctx.me)) return { user: null };
    return { user: { ...publicPerson(p), state: handle.userId === ctx.me ? 'self' : stateOf(row, ctx.me) } };
  },

  /** Contacts hashed on the phone; nothing uploaded here is stored. */
  async match(ctx) {
    await profile(ctx);
    const hashes = [...new Set((Array.isArray(ctx.body.hashes) ? ctx.body.hashes : []).map(String).filter((x) => R.HASH.test(x)))].slice(0, 3000);
    const found = new Set();
    for (let i = 0; i < hashes.length; i += 100) {
      for (const row of await ctx.aw.listAll('contact_hashes', [q.equal('hash', hashes.slice(i, i + 100))])) {
        if (row.userId !== ctx.me) found.add(row.userId);
      }
    }
    if (!found.size) return { users: [] };
    const ids = [...found];
    const [people, rows] = await Promise.all([
      peopleById(ctx.aw, ids),
      Promise.all(ids.map((id) => relationRow(ctx, id))),
    ]);
    const users = ids
      .map((id, i) => ({ p: people.get(id), row: rows[i] }))
      .filter(({ p, row }) => p && !(row?.status === 'blocked'))
      .map(({ p, row }) => ({ ...publicPerson(p), state: stateOf(row, ctx.me) }));
    return { users };
  },

  async request(ctx) {
    const me = await profile(ctx);
    const other = String(ctx.body.userId ?? '');
    if (!ID.test(other) || other === ctx.me) fail(400, 'bad_request', 'Pick someone else.');
    const them = await ctx.aw.get('people', other);
    if (!them) fail(404, 'not_found', 'No one with that username.');
    const id = pairId(ctx.me, other);
    const row = await ctx.aw.get('friendships', id);
    if (row?.status === 'blocked') {
      if (row.blockedBy === ctx.me) fail(409, 'blocked', 'Unblock them first.');
      return { state: 'outgoing' }; // never reveal a block
    }
    if (row?.status === 'accepted') return { state: 'friends' };
    if (row?.status === 'pending' && row.requester === ctx.me) return { state: 'outgoing' };
    if (row?.status === 'pending') {
      await accept(ctx, row, me, them);
      return { state: 'friends' };
    }
    const outgoing = (await ctx.aw.list('friendships', [q.equal('requester', ctx.me), q.equal('status', 'pending'), q.limit(60)])).length;
    if (outgoing >= 50) fail(429, 'slow_down', 'You have a lot of requests waiting. Try again later.');
    const [a, b] = [ctx.me, other].sort();
    await ctx.aw.createOnce(
      'friendships',
      id,
      { userA: a, userB: b, requester: ctx.me, status: 'pending', blockedBy: null, createdAt: now(), updatedAt: now(), acceptedAt: null },
      read(a, b),
    );
    return { state: 'outgoing' };
  },

  async respond(ctx) {
    const me = await profile(ctx);
    const other = String(ctx.body.userId ?? '');
    const row = ID.test(other) ? await ctx.aw.get('friendships', pairId(ctx.me, other)) : null;
    if (!row || row.status !== 'pending' || row.requester === ctx.me) fail(404, 'not_found', 'That request is gone.');
    if (ctx.body.accept) {
      await accept(ctx, row, me, await ctx.aw.get('people', other));
      return { state: 'friends' };
    }
    await ctx.aw.remove('friendships', row.$id);
    return { state: 'none' };
  },

  /** Unfriend, or cancel a request the caller sent. */
  async remove(ctx) {
    await profile(ctx);
    const other = String(ctx.body.userId ?? '');
    const row = ID.test(other) ? await ctx.aw.get('friendships', pairId(ctx.me, other)) : null;
    if (row && row.status !== 'blocked') {
      await ctx.aw.remove('friendships', row.$id);
      await Promise.all([ctx.aw.remove('shares', shareId(ctx.me, other)), ctx.aw.remove('shares', shareId(other, ctx.me))]);
    }
    return { state: 'none' };
  },

  async block(ctx) {
    await profile(ctx);
    const other = String(ctx.body.userId ?? '');
    if (!ID.test(other) || other === ctx.me) fail(400, 'bad_request', 'Pick someone else.');
    // Do not replace an existing block and let the other party lift it.
    if ((await relationRow(ctx, other))?.status === 'blocked') return { state: 'blocked' };
    const [a, b] = [ctx.me, other].sort();
    await ctx.aw.upsert(
      'friendships',
      pairId(a, b),
      { userA: a, userB: b, requester: ctx.me, status: 'blocked', blockedBy: ctx.me, createdAt: now(), updatedAt: now(), acceptedAt: null },
      read(ctx.me),
    );
    await Promise.all([ctx.aw.remove('shares', shareId(ctx.me, other)), ctx.aw.remove('shares', shareId(other, ctx.me))]);
    return { state: 'blocked' };
  },

  async unblock(ctx) {
    await profile(ctx);
    const other = String(ctx.body.userId ?? '');
    const row = ID.test(other) ? await ctx.aw.get('friendships', pairId(ctx.me, other)) : null;
    if (row?.status === 'blocked' && row.blockedBy === ctx.me) await ctx.aw.remove('friendships', row.$id);
    return { state: 'none' };
  },

  /** What the caller shares with one friend. */
  async share(ctx) {
    await profile(ctx);
    const other = String(ctx.body.userId ?? '');
    await requireFriend(ctx, other);
    const categories = R.cleanCategories(ctx.body.categories ?? []);
    await ctx.aw.upsert('shares', shareId(ctx.me, other), { ownerId: ctx.me, viewerId: other, categories, updatedAt: now() }, read(ctx.me, other));
    return { userId: other, categories };
  },

  /** The app's daily summaries (only categories shared with someone) and streaks. */
  async publish(ctx) {
    const p = await profile(ctx);
    const days = (Array.isArray(ctx.body.days) ? ctx.body.days : []).slice(0, 40).map((d) => R.cleanDay(d, ctx.today)).filter(Boolean);
    for (const d of days) {
      await ctx.aw.upsert('social_days', dayId(ctx.me, d.date), { userId: ctx.me, ...d, updatedAt: now() }, read(ctx.me));
    }
    const streaks = R.filterStreaks(ctx.body.streaks, ['streaks']);
    await ctx.aw.update('people', ctx.me, { streaks: streaks ? JSON.stringify(streaks) : null, publishedAt: now() });
    // Keep about two months.
    const old = await ctx.aw.list('social_days', [q.equal('userId', ctx.me), q.lessEqual('date', R.addDays(ctx.today, -61)), q.limit(100)]);
    await Promise.all(old.map((r) => ctx.aw.remove('social_days', r.$id)));
    return { saved: days.length, paused: !!p.paused };
  },

  /** Everything the Friends screen shows, in one call. */
  async overview(ctx) {
    const u = await account(ctx).catch((e) => {
      if (e instanceof Fail && e.code === 'sign_in') return null;
      throw e;
    });
    if (!u) return { signedIn: false, me: null };
    const me = await ctx.aw.get('people', ctx.me);
    if (!me) return { signedIn: true, me: null, suggestion: await suggestion(ctx, u) };
    ctx.person = me;
    return { signedIn: true, me: mePayload(me), ...(await everything(ctx)) };
  },

  async nudge(ctx) {
    await profile(ctx);
    const other = String(ctx.body.userId ?? '');
    await requireFriend(ctx, other);
    const kind = ctx.body.kind === 'cheer' ? 'cheer' : 'nudge';
    let preset = String(ctx.body.preset ?? '');
    let text = R.cleanNudgeText(ctx.body.text);
    let date = null;
    if (kind === 'cheer') {
      if (!R.CHEERS.includes(preset)) fail(400, 'bad_request', 'Pick a cheer.');
      date = R.isDate(ctx.body.date) && Math.abs(R.daysBetween(ctx.body.date, ctx.today)) <= 7 ? ctx.body.date : ctx.today;
      const same = await ctx.aw.list('nudges', [q.equal('fromId', ctx.me), q.equal('toId', other), q.equal('kind', 'cheer'), q.equal('date', date), q.equal('preset', preset), q.limit(1)]);
      if (same.length) return { sent: false, duplicate: true };
    } else {
      if (preset && !R.NUDGE_PRESETS[preset]) preset = '';
      if (!preset && !text) fail(400, 'bad_request', 'Pick a nudge or write one.');
    }
    const hourAgo = new Date(Date.now() - 3600_000).toISOString();
    const recent = await ctx.aw.list('nudges', [q.equal('fromId', ctx.me), q.equal('toId', other), q.greater('createdAt', hourAgo), q.limit(R.NUDGES_PER_HOUR)]);
    if (recent.length >= R.NUDGES_PER_HOUR) fail(429, 'slow_down', 'That is plenty for this hour.');
    const row = await ctx.aw.create(
      'nudges',
      { fromId: ctx.me, toId: other, kind, preset: preset || null, text, date, createdAt: now(), readAt: null },
      [...read(ctx.me, other), `delete("user:${other}")`],
    );
    return { sent: true, id: row.$id };
  },

  /** Marks the caller's nudges read: the given IDs, or all of them. */
  async read(ctx) {
    await profile(ctx);
    const ids = Array.isArray(ctx.body.ids) ? ctx.body.ids.map(String).filter((x) => ID.test(x)).slice(0, 100) : null;
    const rows = ids
      ? (await Promise.all(ids.map((id) => ctx.aw.get('nudges', id)))).filter(Boolean)
      : await ctx.aw.list('nudges', [q.equal('toId', ctx.me), JSON.stringify({ method: 'isNull', attribute: 'readAt' }), q.limit(100)]);
    const mine = rows.filter((r) => r.toId === ctx.me && !r.readAt);
    await Promise.all(mine.map((r) => ctx.aw.update('nudges', r.$id, { readAt: now() })));
    return { read: mine.length };
  },

  /** Deletes the caller's received nudges: the given IDs, or all of them. */
  async clear(ctx) {
    await profile(ctx);
    const ids = Array.isArray(ctx.body.ids) ? ctx.body.ids.map(String).filter((x) => ID.test(x)).slice(0, 100) : null;
    const rows = ids
      ? (await Promise.all(ids.map((id) => ctx.aw.get('nudges', id)))).filter(Boolean)
      : await ctx.aw.listAll('nudges', [q.equal('toId', ctx.me)], 500);
    const mine = rows.filter((r) => r.toId === ctx.me);
    await Promise.all(mine.map((r) => ctx.aw.remove('nudges', r.$id)));
    return { cleared: mine.length };
  },

  /** New things since [since] for the background check: nudges, requests and challenge invites. */
  async inbox(ctx) {
    await profile(ctx);
    const since = typeof ctx.body.since === 'string' && !Number.isNaN(Date.parse(ctx.body.since)) ? new Date(ctx.body.since).toISOString() : new Date(Date.now() - 86400_000).toISOString();
    const [received, rels, invitations] = await Promise.all([
      ctx.aw.list('nudges', [q.equal('toId', ctx.me), q.greater('createdAt', since), JSON.stringify({ method: 'isNull', attribute: 'readAt' }), q.orderDesc('createdAt'), q.limit(20)]),
      relations(ctx),
      ctx.aw.list('challenges', [q.contains('invitedIds', ctx.me), q.greater('createdAt', since), q.limit(20)]),
    ]);
    const invites = invitations.filter(c => visibleChallenge(ctx, c));
    const nudges = received.filter(n => !ctx.blocked.has(n.fromId));
    const requests = rels.filter((r) => r.status === 'pending' && r.requester !== ctx.me && r.createdAt > since);
    const people = await peopleById(ctx.aw, [...nudges.map((n) => n.fromId), ...requests.map((r) => r.other), ...invites.map((c) => c.creatorId)]);
    return {
      nudges: nudges.map((n) => nudgePayload(n, people)),
      requests: requests.map((r) => ({ ...publicPerson(people.get(r.other)), at: r.createdAt })).filter((r) => r.userId),
      invites: invites.map((c) => ({ id: c.$id, title: c.title, metric: c.metric, from: publicPerson(people.get(c.creatorId)) })),
      at: now(),
    };
  },

  async challenge_create(ctx) {
    await profile(ctx);
    const b = ctx.body;
    const metric = String(b.metric ?? '');
    if (!R.CHALLENGE_METRICS[metric]) fail(400, 'bad_request', 'Pick what to compete on.');
    const length = Number(b.days);
    if (!R.CHALLENGE_DAYS.includes(length)) fail(400, 'bad_request', 'Pick how long it runs.');
    const start = b.start === 'tomorrow' ? R.addDays(ctx.today, 1) : ctx.today;
    const end = R.addDays(start, length - 1);
    const invite = [...new Set((Array.isArray(b.invite) ? b.invite : []).map(String))].filter((x) => x !== ctx.me);
    if (!invite.length) fail(400, 'bad_request', 'Invite at least one friend.');
    if (invite.length > R.MAX_CHALLENGE_MEMBERS - 1) fail(400, 'bad_request', `Up to ${R.MAX_CHALLENGE_MEMBERS} people per challenge.`);
    const rows = await Promise.all(invite.map((id) => relationRow(ctx, id)));
    if (rows.some((r) => !r || r.status !== 'accepted')) fail(403, 'not_friends', 'You can only invite friends.');
    const open = await ctx.aw.list('challenges', [q.equal('creatorId', ctx.me), q.equal('status', 'open'), q.limit(25)]);
    if (open.length >= 20) fail(429, 'slow_down', 'Finish a few challenges first.');
    const row = await ctx.aw.create(
      'challenges',
      {
        creatorId: ctx.me,
        title: R.cleanTitle(b.title) || null,
        metric,
        start,
        end,
        memberIds: [ctx.me],
        invitedIds: invite,
        status: 'open',
        winnerIds: [],
        results: null,
        createdAt: now(),
        updatedAt: now(),
      },
      read(ctx.me, ...invite),
    );
    return { id: row.$id };
  },

  async challenge_respond(ctx) {
    await profile(ctx);
    const c = await ctx.aw.get('challenges', String(ctx.body.id ?? ''));
    if (!c || !(c.invitedIds ?? []).includes(ctx.me)) fail(404, 'not_found', 'That invite is gone.');
    await relations(ctx);
    if (!visibleChallenge(ctx, c)) fail(404, 'not_found', 'That invite is gone.');
    const invitedIds = c.invitedIds.filter((x) => x !== ctx.me);
    if (ctx.body.accept) {
      await ctx.aw.update('challenges', c.$id, { invitedIds, memberIds: [...new Set([...c.memberIds, ctx.me])], updatedAt: now() });
      return { joined: true };
    }
    await ctx.aw.update('challenges', c.$id, { invitedIds, updatedAt: now() }, read(...c.memberIds, ...invitedIds));
    return { joined: false };
  },

  async challenge_leave(ctx) {
    await profile(ctx);
    const c = await ctx.aw.get('challenges', String(ctx.body.id ?? ''));
    if (!c || !(c.memberIds ?? []).includes(ctx.me)) fail(404, 'not_found', 'That challenge is gone.');
    const memberIds = c.memberIds.filter((x) => x !== ctx.me);
    if (!memberIds.length) {
      await ctx.aw.remove('challenges', c.$id);
      return { left: true };
    }
    await ctx.aw.update('challenges', c.$id, { memberIds, updatedAt: now() }, read(...memberIds, ...(c.invitedIds ?? [])));
    return { left: true };
  },

  /** Removes everything social about the caller: profile, username, friends, shares, days, nudges. */
  async leave(ctx) {
    const p = await profile(ctx);
    const rels = await ctx.aw.listAll('friendships', [q.equal('userA', ctx.me)]).then(async (a) => [...a, ...(await ctx.aw.listAll('friendships', [q.equal('userB', ctx.me)]))]);
    for (const r of rels) await ctx.aw.remove('friendships', r.$id);
    for (const table of ['shares']) {
      for (const field of ['ownerId', 'viewerId']) for (const r of await ctx.aw.listAll(table, [q.equal(field, ctx.me)])) await ctx.aw.remove(table, r.$id);
    }
    for (const r of await ctx.aw.listAll('social_days', [q.equal('userId', ctx.me)])) await ctx.aw.remove('social_days', r.$id);
    for (const field of ['fromId', 'toId']) for (const r of await ctx.aw.listAll('nudges', [q.equal(field, ctx.me)])) await ctx.aw.remove('nudges', r.$id);
    for (const c of await ctx.aw.listAll('challenges', [q.contains('memberIds', ctx.me)])) {
      const memberIds = c.memberIds.filter((x) => x !== ctx.me);
      if (memberIds.length) await ctx.aw.update('challenges', c.$id, { memberIds }, read(...memberIds, ...(c.invitedIds ?? [])));
      else await ctx.aw.remove('challenges', c.$id);
    }
    await Promise.all([
      ctx.aw.remove('contact_hashes', contactId(ctx.me, 'email')),
      ctx.aw.remove('contact_hashes', contactId(ctx.me, 'phone')),
      ctx.aw.remove('handles', p.username),
    ]);
    await ctx.aw.remove('people', ctx.me);
    return { left: true };
  },
};

// ---- Pieces -----------------------------------------------------------------------------------

function saltOrFail(ctx) {
  const salt = ctx.aw.salt;
  if (!salt) fail(503, 'not_configured', 'Contact matching is not set up yet.');
  return salt;
}

async function registerEmail(ctx, u) {
  const verified = u.emailVerification || (u.labels ?? []).includes('google');
  const email = verified ? R.normalizeEmail(u.email) : null;
  const salt = ctx.aw.salt;
  if (!email || !salt) return;
  await ctx.aw.upsert('contact_hashes', contactId(ctx.me, 'email'), { userId: ctx.me, kind: 'email', hash: R.contactHash(salt, 'email', email) }, []);
}

async function freeIdeas(aw, base) {
  const out = [];
  for (const idea of R.usernameIdeas(base, 6)) {
    if (!(await aw.get('handles', idea))) out.push(idea);
    if (out.length >= 3) break;
  }
  return out;
}

/** A starting username from the Google name or email, already checked as free. */
async function suggestion(ctx, u) {
  const name = R.cleanName(u.name);
  const fromEmail = R.normalizeUsername(String(u.email ?? '').split('@')[0]).replace(/[^a-z0-9._]/g, '');
  const fromName = R.normalizeUsername(name).replace(/\s+/g, '.').replace(/[^a-z0-9._]/g, '');
  for (const base of [fromName, fromEmail]) {
    const clean = base.replace(/\.+/g, '.').replace(/^[._]+|\.+$/g, '').slice(0, 20);
    if (clean && !R.usernameProblem(clean) && !(await ctx.aw.get('handles', clean))) return { name, username: clean };
    const ideas = clean ? await freeIdeas(ctx.aw, clean) : [];
    if (ideas.length) return { name, username: ideas[0] };
  }
  return { name, username: '' };
}

async function accept(ctx, row, mine, theirs) {
  await ctx.aw.update('friendships', row.$id, { status: 'accepted', acceptedAt: now(), updatedAt: now() }, read(row.userA, row.userB));
  const other = row.userA === ctx.me ? row.userB : row.userA;
  // Each side starts with their own defaults for new friends.
  await Promise.all([
    ctx.aw.upsert('shares', shareId(ctx.me, other), { ownerId: ctx.me, viewerId: other, categories: R.cleanCategories(mine?.defaults), updatedAt: now() }, read(ctx.me, other)),
    ctx.aw.upsert('shares', shareId(other, ctx.me), { ownerId: other, viewerId: ctx.me, categories: R.cleanCategories(theirs?.defaults), updatedAt: now() }, read(ctx.me, other)),
  ]);
}

const parseJson = (s) => {
  try {
    return s ? JSON.parse(s) : null;
  } catch {
    return null;
  }
};

function nudgePayload(n, people) {
  return {
    id: n.$id,
    from: publicPerson(people.get(n.fromId)) ?? { userId: n.fromId, username: '', name: 'A friend', color: 'SKY' },
    kind: n.kind,
    preset: n.preset,
    text: n.text,
    date: n.date,
    at: n.createdAt,
    read: !!n.readAt,
  };
}

async function everything(ctx) {
  const { aw, me, today } = ctx;
  const serverToday = new Date().toISOString().slice(0, 10);
  const [rels, toMe, fromMe, challengesIn, challengesInvited, received, myCheers] = await Promise.all([
    relations(ctx),
    aw.listAll('shares', [q.equal('viewerId', me)]),
    aw.listAll('shares', [q.equal('ownerId', me)]),
    aw.listAll('challenges', [q.contains('memberIds', me)]),
    aw.listAll('challenges', [q.contains('invitedIds', me)]),
    aw.list('nudges', [q.equal('toId', me), q.orderDesc('createdAt'), q.limit(30)]),
    aw.list('nudges', [q.equal('fromId', me), q.equal('kind', 'cheer'), q.greaterEqual('date', R.addDays(today, -7)), q.limit(100)]),
  ]);
  const accepted = rels.filter((r) => r.status === 'accepted');
  const friendIds = accepted.map((r) => r.other);
  const nudges = received.filter(n => !ctx.blocked.has(n.fromId));
  const challenges = [...challengesIn, ...challengesInvited.filter((c) => !challengesIn.some((x) => x.$id === c.$id))]
    .filter(c => visibleChallenge(ctx, c));
  const people = await peopleById(aw, [
    ...rels.map((r) => r.other),
    ...challenges.flatMap((c) => [...c.memberIds, ...(c.invitedIds ?? []), c.creatorId]),
    ...nudges.map((n) => n.fromId),
  ]);
  const sharesWithMe = new Map(toMe.map((s) => [s.ownerId, R.cleanCategories(s.categories)]));
  const iShare = new Map(fromMe.map((s) => [s.viewerId, R.cleanCategories(s.categories)]));

  // Friends' last 14 days, filtered by what each one shares with the caller.
  const visible = friendIds.filter((id) => !people.get(id)?.paused && (sharesWithMe.get(id) ?? []).length);
  const recent = new Map(visible.map((id) => [id, []]));
  for (let i = 0; i < visible.length; i += 100) {
    const rows = await aw.listAll('social_days', [q.equal('userId', visible.slice(i, i + 100)), q.greaterEqual('date', R.addDays(today, -13))]);
    for (const r of rows) recent.get(r.userId)?.push(r);
  }
  const friends = accepted.map((r) => {
    const p = people.get(r.other);
    const cats = sharesWithMe.get(r.other) ?? [];
    const paused = !!p?.paused;
    const days = paused
      ? []
      : (recent.get(r.other) ?? [])
          .map((d) => R.filterDay(d, cats))
          .filter(Boolean)
          .map((d) => (d.workoutList ? { ...d, workoutList: parseJson(d.workoutList) ?? [] } : d))
          .sort((a, b) => a.date.localeCompare(b.date));
    return {
      ...publicPerson(p ?? { userId: r.other, username: '', name: 'Friend' }),
      since: r.acceptedAt,
      paused,
      sharesWithMe: paused ? [] : cats,
      iShare: iShare.get(r.other) ?? R.cleanCategories(ctx.person?.defaults),
      updatedAt: paused ? null : p?.publishedAt ?? null,
      streaks: paused ? null : R.filterStreaks(parseJson(p?.streaks), cats),
      days,
      cheered: myCheers.filter((n) => n.toId === r.other).map((n) => ({ date: n.date, preset: n.preset })),
    };
  });

  const out = [];
  for (const c of challenges) out.push(await challengePayload(ctx, c, people, serverToday));

  const person = (id) => publicPerson(people.get(id));
  return {
    friends,
    incoming: await Promise.all(
      rels
        .filter((r) => r.status === 'pending' && r.requester !== me)
        .slice(0, 20)
        .map(async (r) => ({ ...person(r.other), at: r.createdAt, mutual: await mutualNames(aw, r.other, friendIds, people) })),
    ).then((list) => list.filter((x) => x.userId)),
    outgoing: rels.filter((r) => r.status === 'pending' && r.requester === me).map((r) => ({ ...person(r.other), at: r.createdAt })).filter((x) => x.userId),
    blocked: rels.filter((r) => r.status === 'blocked').map((r) => person(r.other) ?? { userId: r.other, username: '', name: 'Someone', color: 'SLATE' }),
    challenges: out.sort((a, b) => (a.phase === 'ended') - (b.phase === 'ended') || b.end.localeCompare(a.end)),
    nudges: nudges.map((n) => nudgePayload(n, people)),
  };
}

/** Names of the caller's friends who are also friends with [other] (at most 3, plus a count). */
async function mutualNames(aw, other, friendIds, people) {
  if (!friendIds.length) return { count: 0, names: [] };
  const mine = new Set(friendIds);
  const [a, b] = await Promise.all([
    aw.listAll('friendships', [q.equal('userA', other), q.equal('status', 'accepted')], 500),
    aw.listAll('friendships', [q.equal('userB', other), q.equal('status', 'accepted')], 500),
  ]);
  const shared = [...a.map((r) => r.userB), ...b.map((r) => r.userA)].filter((id) => mine.has(id));
  return { count: shared.length, names: shared.slice(0, 3).map((id) => people.get(id)?.name).filter(Boolean) };
}

async function challengePayload(ctx, c, people, serverToday) {
  const { aw, me, today } = ctx;
  const phase = R.challengePhase(c.start, c.end, today);
  let standings;
  let winners = c.winnerIds ?? [];
  const final = c.status === 'done';
  if (final && c.results) {
    standings = parseJson(c.results) ?? [];
  } else {
    const live = c.memberIds.filter((id) => !people.get(id)?.paused);
    const rows = live.length && phase !== 'upcoming' ? await aw.listAll('social_days', [q.equal('userId', live), q.greaterEqual('date', c.start), q.lessEqual('date', c.end)]) : [];
    const byUser = new Map(c.memberIds.map((id) => [id, []]));
    for (const r of rows) byUser.get(r.userId)?.push(r);
    const scored = R.rank(
      c.memberIds.map((id) => ({ userId: id, ...(people.get(id)?.paused ? { score: null, tiebreak: 0, days: 0 } : R.scoreMember(c.metric, byUser.get(id), c.start, c.end, today)) })),
    );
    standings = scored.standings;
    winners = scored.winners;
    if (R.isFinal(c.end, serverToday)) {
      await aw.update('challenges', c.$id, { status: 'done', winnerIds: winners, results: JSON.stringify(standings), updatedAt: new Date().toISOString() });
    }
  }
  const person = (id) => publicPerson(people.get(id)) ?? { userId: id, username: '', name: 'Someone', color: 'SLATE' };
  return {
    id: c.$id,
    title: c.title,
    metric: c.metric,
    start: c.start,
    end: c.end,
    phase,
    final: final || R.isFinal(c.end, serverToday),
    creator: person(c.creatorId),
    joined: c.memberIds.includes(me),
    invited: (c.invitedIds ?? []).includes(me),
    pending: (c.invitedIds ?? []).map(person),
    standings: standings.map((s) => ({ ...person(s.userId), score: s.score, tiebreak: s.tiebreak, days: s.days, rank: s.rank, paused: !!people.get(s.userId)?.paused })),
    winners,
  };
}
