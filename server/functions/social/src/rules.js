// Pure rules for the social function: usernames, contact hashing, what a friend may see, day
// validation, nudges and challenge scoring. No I/O here, so it is unit tested (test/rules.test.js)
// and the app mirrors the same rules (domain/social) with the same test vectors.

import { createHash } from 'node:crypto';

// ---- Usernames ------------------------------------------------------------------------------

export const RESERVED = new Set([
  'admin', 'administrator', 'root', 'system', 'support', 'help', 'openwatch', 'atom', 'official',
  'moderator', 'mod', 'staff', 'team', 'security', 'privacy', 'null', 'undefined', 'me', 'you',
  'friends', 'settings', 'invite', 'api', 'www',
]);

/** "@Sam.Lee " -> "sam.lee". */
export const normalizeUsername = (raw) => String(raw ?? '').trim().replace(/^@+/, '').toLowerCase();

/**
 * Null when [name] (already normalized) is a valid username, otherwise why not.
 * 3 to 20 characters: letters, digits, underscore and dot; starts with a letter or digit,
 * does not end with a dot, no two dots in a row.
 */
export function usernameProblem(name) {
  if (name.length < 3) return 'too_short';
  if (name.length > 20) return 'too_long';
  if (!/^[a-z0-9._]+$/.test(name)) return 'bad_chars';
  if (!/^[a-z0-9]/.test(name)) return 'bad_start';
  if (name.endsWith('.')) return 'bad_end';
  if (name.includes('..')) return 'double_dot';
  if (RESERVED.has(name)) return 'reserved';
  return null;
}

/** Up to [n] free-looking variants of a taken name; the caller still checks availability. */
export function usernameIdeas(base, n = 3) {
  const clean = normalizeUsername(base).replace(/[^a-z0-9._]/g, '').replace(/\.+$/, '').slice(0, 16) || 'friend';
  const out = [];
  for (const suffix of ['_', '.fit', String(new Date().getUTCFullYear() % 100), '1', '7', '_hq']) {
    const candidate = (clean + suffix).slice(0, 20);
    if (!usernameProblem(candidate) && !out.includes(candidate)) out.push(candidate);
    if (out.length >= n) break;
  }
  return out;
}

export const COLORS = ['SKY', 'LAVENDER', 'BLUSH', 'PEACH', 'LEMON', 'MINT', 'SAND', 'SLATE'];

export const cleanName = (raw) => String(raw ?? '').replace(/\s+/g, ' ').trim().slice(0, 40);

// ---- Contacts -------------------------------------------------------------------------------

/** Lowercased email; Gmail addresses lose dots and +tags so every spelling matches. Null if not an email. */
export function normalizeEmail(raw) {
  const e = String(raw ?? '').trim().toLowerCase();
  const at = e.lastIndexOf('@');
  if (at < 1 || at === e.length - 1 || !e.slice(at + 1).includes('.') || /\s/.test(e)) return null;
  let local = e.slice(0, at);
  let domain = e.slice(at + 1);
  if (domain === 'gmail.com' || domain === 'googlemail.com') {
    local = local.split('+')[0].replace(/\./g, '');
    domain = 'gmail.com';
  }
  return local ? `${local}@${domain}` : null;
}

/**
 * The last 10 digits of a phone number (all digits when shorter), so "+1 (415) 555-0100" and
 * "415 555 0100" match without knowing the country. Null under 7 digits.
 */
export function normalizePhone(raw) {
  const digits = String(raw ?? '').replace(/\D/g, '');
  if (digits.length < 7) return null;
  return digits.length > 10 ? digits.slice(-10) : digits;
}

/** sha256("<salt>|<kind>|<normalized>") in hex; the app computes the same on the phone. */
export const contactHash = (salt, kind, normalized) =>
  createHash('sha256').update(`${salt}|${kind}|${normalized}`).digest('hex');

export const HASH = /^[0-9a-f]{64}$/;

// ---- Sharing --------------------------------------------------------------------------------

/** Which day fields each sharing category reveals. Streaks are not day fields. */
export const CATEGORY_FIELDS = {
  recovery: ['recovery'],
  sleep: ['sleepMin', 'sleepScore'],
  activity: ['strain', 'steps', 'activeKcal', 'workouts', 'workoutList'],
  heart: ['rhr', 'hrv'],
  stress: ['stress'],
  cycle: ['cyclePhase'],
  food: ['foodKcal'],
  streaks: [],
};
export const CATEGORIES = Object.keys(CATEGORY_FIELDS);
/** Shared with a new friend until changed: the competitive basics. Heart, stress, cycle and food stay private. */
export const DEFAULT_SHARES = ['recovery', 'sleep', 'activity', 'streaks'];

export const cleanCategories = (list) =>
  Array.isArray(list) ? [...new Set(list.map(String).filter((c) => CATEGORIES.includes(c)))] : [...DEFAULT_SHARES];

/** A day reduced to the fields [categories] allow; null when nothing is left. */
export function filterDay(day, categories) {
  const out = { date: day.date };
  let any = false;
  for (const c of categories) {
    for (const f of CATEGORY_FIELDS[c] ?? []) {
      if (day[f] !== null && day[f] !== undefined) {
        out[f] = day[f];
        any = true;
      }
    }
  }
  return any ? out : null;
}

export function filterStreaks(streaks, categories) {
  if (!categories.includes('streaks') || !streaks || typeof streaks !== 'object') return null;
  const out = {};
  for (const k of ['sleep', 'steps', 'active']) {
    const v = Number(streaks[k]);
    if (Number.isFinite(v) && v >= 0) out[k] = Math.min(3650, Math.round(v));
  }
  return Object.keys(out).length ? out : null;
}

// ---- Day summaries from the app -------------------------------------------------------------

const NUM = {
  recovery: [0, 100, true],
  sleepMin: [0, 1440, true],
  sleepScore: [0, 100, true],
  strain: [0, 21, false],
  steps: [0, 150000, true],
  activeKcal: [0, 10000, true],
  workouts: [0, 30, true],
  rhr: [25, 200, true],
  hrv: [1, 400, false],
  stress: [0, 3, false],
  foodKcal: [0, 15000, true],
};
export const DAY_FIELDS = [...Object.keys(NUM), 'cyclePhase', 'workoutList'];
const PHASES = ['MENSTRUAL', 'FOLLICULAR', 'FERTILE', 'LUTEAL'];
const DATE = /^\d{4}-\d{2}-\d{2}$/;

export const isDate = (s) => typeof s === 'string' && DATE.test(s) && !Number.isNaN(Date.parse(s + 'T00:00:00Z'));
export const addDays = (date, n) => new Date(Date.parse(date + 'T00:00:00Z') + n * 86400000).toISOString().slice(0, 10);
export const daysBetween = (a, b) => Math.round((Date.parse(b + 'T00:00:00Z') - Date.parse(a + 'T00:00:00Z')) / 86400000);

/**
 * A day from the app with every field checked; unknown or out-of-range values become null so a
 * re-publish clears anything the user stopped sharing. Null when the date is unusable.
 */
export function cleanDay(raw, today) {
  if (!raw || !isDate(raw.date)) return null;
  const age = daysBetween(raw.date, today);
  if (age < -1 || age > 60) return null;
  const out = { date: raw.date };
  for (const [k, [lo, hi, int]] of Object.entries(NUM)) {
    const v = raw[k] === null || raw[k] === undefined || raw[k] === '' ? NaN : Number(raw[k]);
    out[k] = Number.isFinite(v) && v >= lo && v <= hi ? (int ? Math.round(v) : Math.round(v * 10) / 10) : null;
  }
  out.cyclePhase = PHASES.includes(raw.cyclePhase) ? raw.cyclePhase : null;
  out.workoutList = cleanWorkouts(raw.workoutList);
  return out;
}

/**
 * A day's workouts as friends see them: type, a short title, minutes and strain, at most 6.
 * Stored as JSON text; null when there are none or nothing usable.
 */
export function cleanWorkouts(raw) {
  let list = raw;
  if (typeof raw === 'string') {
    try {
      list = JSON.parse(raw);
    } catch {
      return null;
    }
  }
  if (!Array.isArray(list)) return null;
  const out = list
    .slice(0, 6)
    .map((w) => ({
      type: String(w?.type ?? '').replace(/[^A-Za-z _-]/g, '').slice(0, 32),
      title: String(w?.title ?? '').replace(/\s+/g, ' ').trim().slice(0, 40),
      min: Math.round(Number(w?.min)),
      strain: Number.isFinite(Number(w?.strain)) && w?.strain !== null ? Math.round(Number(w.strain) * 10) / 10 : null,
    }))
    .filter((w) => w.type && Number.isFinite(w.min) && w.min > 0 && w.min <= 1440)
    .map((w) => ({ ...w, strain: w.strain !== null && w.strain >= 0 && w.strain <= 21 ? w.strain : null }));
  return out.length ? JSON.stringify(out) : null;
}

/** The app's local date, trusted only within a day of the server's UTC date. */
export function clientToday(raw, now = new Date()) {
  const utc = now.toISOString().slice(0, 10);
  if (isDate(raw) && Math.abs(daysBetween(utc, raw)) <= 1) return raw;
  return utc;
}

// ---- Nudges ---------------------------------------------------------------------------------

export const NUDGE_PRESETS = {
  move: 'Time to move',
  bed: 'Go to bed',
  water: 'Drink some water',
  outside: 'Get some fresh air',
  breathe: 'Take a breather',
  proud: 'Nice work',
  // Quick replies to a nudge.
  thanks: 'Thanks',
  onit: 'On it',
};
export const CHEERS = ['clap', 'fire', 'strong', 'heart'];
export const NUDGES_PER_HOUR = 6;

/** Custom text: one line, at most 120 characters, no links. Null when nothing usable is left. */
export function cleanNudgeText(raw) {
  const t = String(raw ?? '')
    .replace(/https?:\/\/\S+/gi, '')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 120);
  return t || null;
}

// ---- Challenges -----------------------------------------------------------------------------

/**
 * What each challenge measures. `sum` adds the days, `avg` averages days with data, `streak` is
 * the longest run of consecutive days at or above `min` (ties broken by how many days made it).
 */
export const CHALLENGE_METRICS = {
  steps: { field: 'steps', agg: 'sum', category: 'activity' },
  active_kcal: { field: 'activeKcal', agg: 'sum', category: 'activity' },
  workouts: { field: 'workouts', agg: 'sum', category: 'activity' },
  recovery: { field: 'recovery', agg: 'avg', category: 'recovery' },
  sleep7: { field: 'sleepMin', agg: 'streak', min: 420, category: 'sleep' },
};
export const CHALLENGE_DAYS = [3, 7, 14, 28];
export const MAX_CHALLENGE_MEMBERS = 10;

/**
 * One member's score over [start, min(end, today)] from their days (any order, extra dates
 * ignored). Returns { score, tiebreak, days } with score null when nothing counted yet.
 */
export function scoreMember(metricKey, days, start, end, today) {
  const m = CHALLENGE_METRICS[metricKey];
  if (!m) throw new Error('unknown metric');
  const last = end < today ? end : today;
  const inWindow = days.filter((d) => d && isDate(d.date) && d.date >= start && d.date <= last);
  const values = new Map();
  for (const d of inWindow) {
    const v = d[m.field];
    if (v !== null && v !== undefined && Number.isFinite(Number(v))) values.set(d.date, Number(v));
  }
  if (!values.size) return { score: null, tiebreak: 0, days: 0 };
  if (m.agg === 'sum') {
    let total = 0;
    for (const v of values.values()) total += v;
    return { score: Math.round(total), tiebreak: 0, days: values.size };
  }
  if (m.agg === 'avg') {
    let total = 0;
    for (const v of values.values()) total += v;
    return { score: Math.round((total / values.size) * 10) / 10, tiebreak: values.size, days: values.size };
  }
  // streak
  let best = 0;
  let run = 0;
  let hits = 0;
  if (last >= start) {
    for (let d = start; d <= last; d = addDays(d, 1)) {
      const v = values.get(d);
      if (v !== undefined && v >= m.min) {
        run++;
        hits++;
        best = Math.max(best, run);
      } else {
        run = 0;
      }
    }
  }
  return { score: best, tiebreak: hits, days: values.size };
}

/**
 * Members ordered best first with a 1-based rank; equal score and tiebreak share a rank, members
 * without a score come last without a rank. Winners are rank 1 when that score is above zero.
 */
export function rank(entries) {
  const scored = entries.filter((e) => e.score !== null && e.score !== undefined);
  const unscored = entries.filter((e) => e.score === null || e.score === undefined);
  scored.sort((a, b) => b.score - a.score || b.tiebreak - a.tiebreak || String(a.userId).localeCompare(String(b.userId)));
  let prev = null;
  let place = 0;
  const ranked = scored.map((e, i) => {
    if (!prev || prev.score !== e.score || prev.tiebreak !== e.tiebreak) place = i + 1;
    prev = e;
    return { ...e, rank: place };
  });
  const winners = ranked.filter((e) => e.rank === 1 && e.score > 0).map((e) => e.userId);
  return { standings: [...ranked, ...unscored.map((e) => ({ ...e, rank: null }))], winners };
}

/** upcoming, active or ended for [today]; a challenge is final the day after it ends (late syncs land). */
export function challengePhase(start, end, today) {
  if (today < start) return 'upcoming';
  if (today <= end) return 'active';
  return 'ended';
}
export const isFinal = (end, serverToday) => serverToday > addDays(end, 1);

export const cleanTitle = (raw) => String(raw ?? '').replace(/\s+/g, ' ').trim().slice(0, 48);
