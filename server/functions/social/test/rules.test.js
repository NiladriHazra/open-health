// node --test test/   (no dependencies). The contact-hash and scoring vectors are the same ones
// the app's unit tests use (SocialRulesTest.kt), so phone and server always agree.
import test from 'node:test';
import assert from 'node:assert/strict';
import * as R from '../src/rules.js';

test('usernames', () => {
  assert.equal(R.normalizeUsername('  @Sam.Lee '), 'sam.lee');
  assert.equal(R.usernameProblem('sam.lee'), null);
  assert.equal(R.usernameProblem('sam_lee_99'), null);
  assert.equal(R.usernameProblem('ab'), 'too_short');
  assert.equal(R.usernameProblem('a'.repeat(21)), 'too_long');
  assert.equal(R.usernameProblem('sam lee'), 'bad_chars');
  assert.equal(R.usernameProblem('_sam'), 'bad_start');
  assert.equal(R.usernameProblem('sam.'), 'bad_end');
  assert.equal(R.usernameProblem('sam..lee'), 'double_dot');
  assert.equal(R.usernameProblem('admin'), 'reserved');
  for (const idea of R.usernameIdeas('sam')) assert.equal(R.usernameProblem(idea), null);
});

test('contact normalization and hashing match the app', () => {
  assert.equal(R.normalizeEmail(' John.Doe+runs@GoogleMail.com '), 'johndoe@gmail.com');
  assert.equal(R.normalizeEmail('Ann.Lee@Example.org'), 'ann.lee@example.org');
  assert.equal(R.normalizeEmail('not an email'), null);
  assert.equal(R.normalizePhone('+1 (415) 555-0100'), '4155550100');
  assert.equal(R.normalizePhone('415 555 0100'), '4155550100');
  assert.equal(R.normalizePhone('0044 7700 900123'), '7700900123');
  assert.equal(R.normalizePhone('12345'), null);
  assert.equal(
    R.contactHash('test-salt', 'email', 'johndoe@gmail.com'),
    'ce4155a6f5d4f9972e5826b9cfbe19dc8c6673bc46d4599fa139149e134ee19f',
  );
  assert.equal(
    R.contactHash('test-salt', 'phone', '4155550100'),
    '0b46581ef0d09dc3f2bd7d642d3dae11109f44d6730300f41e22dfa2168b540b',
  );
});

test('a friend only sees the categories shared with them', () => {
  const day = { date: '2026-10-01', recovery: 71, sleepMin: 450, sleepScore: 88, strain: 12.3, steps: 9000, activeKcal: 500, workouts: 1, rhr: 52, hrv: 61, stress: 1.2, cyclePhase: 'LUTEAL', foodKcal: 2100 };
  assert.deepEqual(R.filterDay(day, R.DEFAULT_SHARES), { date: '2026-10-01', recovery: 71, sleepMin: 450, sleepScore: 88, strain: 12.3, steps: 9000, activeKcal: 500, workouts: 1 });
  assert.deepEqual(R.filterDay(day, ['heart']), { date: '2026-10-01', rhr: 52, hrv: 61 });
  assert.equal(R.filterDay(day, []), null);
  assert.equal(R.filterDay({ date: '2026-10-01', recovery: null }, ['recovery']), null);
  assert.deepEqual(R.filterStreaks({ sleep: 4, steps: 2 }, ['streaks']), { sleep: 4, steps: 2 });
  assert.equal(R.filterStreaks({ sleep: 4 }, ['sleep']), null);
  assert.deepEqual(R.cleanCategories(['sleep', 'bogus', 'sleep']), ['sleep']);
  assert.deepEqual(R.cleanCategories(undefined), R.DEFAULT_SHARES);
});

test('days from the app are range-checked', () => {
  const d = R.cleanDay({ date: '2026-10-01', recovery: 140, steps: '9000', strain: 12.345, cyclePhase: 'nope', rhr: 52 }, '2026-10-02');
  assert.equal(d.recovery, null);
  assert.equal(d.steps, 9000);
  assert.equal(d.strain, 12.3);
  assert.equal(d.cyclePhase, null);
  assert.equal(d.hrv, null);
  assert.equal(R.cleanDay({ date: '2025-01-01' }, '2026-10-02'), null);
  assert.equal(R.cleanDay({ date: 'yesterday' }, '2026-10-02'), null);
  assert.equal(R.clientToday('2026-10-02', new Date('2026-10-02T23:00:00Z')), '2026-10-02');
  assert.equal(R.clientToday('2026-10-09', new Date('2026-10-02T23:00:00Z')), '2026-10-02');
});

test('nudge text', () => {
  assert.equal(R.cleanNudgeText('  go   walk https://x.y/z now '), 'go walk now');
  assert.equal(R.cleanNudgeText('   '), null);
  assert.equal(R.cleanNudgeText('a'.repeat(200)).length, 120);
});

const days = [
  { date: '2026-10-01', steps: 8000, sleepMin: 430, recovery: 60, workouts: 1 },
  { date: '2026-10-02', steps: 12000, sleepMin: 400, recovery: 70, workouts: 0 },
  { date: '2026-10-03', steps: 5000, sleepMin: 425, recovery: null, workouts: 2 },
  { date: '2026-10-04', steps: 9000, sleepMin: 440 },
  { date: '2026-10-05', steps: 7000, sleepMin: 421 },
  { date: '2026-09-30', steps: 99999, sleepMin: 600 },
];

test('challenge scoring', () => {
  assert.deepEqual(R.scoreMember('steps', days, '2026-10-01', '2026-10-07', '2026-10-05'), { score: 41000, tiebreak: 0, days: 5 });
  // Today caps the window.
  assert.deepEqual(R.scoreMember('steps', days, '2026-10-01', '2026-10-07', '2026-10-02'), { score: 20000, tiebreak: 0, days: 2 });
  assert.deepEqual(R.scoreMember('recovery', days, '2026-10-01', '2026-10-07', '2026-10-05'), { score: 65, tiebreak: 2, days: 2 });
  assert.deepEqual(R.scoreMember('workouts', days, '2026-10-01', '2026-10-07', '2026-10-05'), { score: 3, tiebreak: 0, days: 3 });
  // 7h+ nights: 1st yes, 2nd no, 3rd-5th yes -> longest run 3, 4 nights in all.
  assert.deepEqual(R.scoreMember('sleep7', days, '2026-10-01', '2026-10-07', '2026-10-05'), { score: 3, tiebreak: 4, days: 5 });
  assert.deepEqual(R.scoreMember('steps', [], '2026-10-01', '2026-10-07', '2026-10-05'), { score: null, tiebreak: 0, days: 0 });
  assert.equal(R.scoreMember('sleep7', days, '2026-10-06', '2026-10-07', '2026-10-05').score, null);
});

test('ranking shares places on ties and needs a score above zero to win', () => {
  const { standings, winners } = R.rank([
    { userId: 'b', score: 10, tiebreak: 2 },
    { userId: 'a', score: 10, tiebreak: 2 },
    { userId: 'c', score: 12, tiebreak: 0 },
    { userId: 'd', score: null, tiebreak: 0 },
    { userId: 'e', score: 10, tiebreak: 1 },
  ]);
  assert.deepEqual(standings.map((s) => [s.userId, s.rank]), [['c', 1], ['a', 2], ['b', 2], ['e', 4], ['d', null]]);
  assert.deepEqual(winners, ['c']);
  assert.deepEqual(R.rank([{ userId: 'a', score: 0, tiebreak: 0 }]).winners, []);
  assert.deepEqual(R.rank([{ userId: 'a', score: 5, tiebreak: 0 }, { userId: 'b', score: 5, tiebreak: 0 }]).winners, ['a', 'b']);
});

test('challenge phases', () => {
  assert.equal(R.challengePhase('2026-10-05', '2026-10-11', '2026-10-04'), 'upcoming');
  assert.equal(R.challengePhase('2026-10-05', '2026-10-11', '2026-10-11'), 'active');
  assert.equal(R.challengePhase('2026-10-05', '2026-10-11', '2026-10-12'), 'ended');
  assert.equal(R.isFinal('2026-10-11', '2026-10-12'), false);
  assert.equal(R.isFinal('2026-10-11', '2026-10-13'), true);
});

test('shared workouts are cleaned and capped', () => {
  const raw = [{ type: 'Running', title: ' Morning   run ', min: 42.4, strain: 11.26 }, { type: 'Walk<script>', min: 0 }, { type: 'Yoga', min: 30, strain: 99 }];
  assert.deepEqual(JSON.parse(R.cleanWorkouts(raw)), [
    { type: 'Running', title: 'Morning run', min: 42, strain: 11.3 },
    { type: 'Yoga', title: '', min: 30, strain: null },
  ]);
  assert.equal(R.cleanWorkouts([]), null);
  assert.equal(R.cleanWorkouts('nope'), null);
  assert.equal(R.filterDay({ date: '2026-10-01', workoutList: '[]', recovery: 50 }, ['recovery']).workoutList, undefined);
});

test('contact discovery uses the same Worker salt for email registration, phone and lookup', async () => {
  const { default: handler } = await import('../src/main.js');
  const hashes = new Map();
  const store = {
    salt: 'fixture-salt',
    user: async () => ({ email: 'alice@example.org', labels: ['google'] }),
    get: async (table) => table === 'people' ? { userId: 'alice' } : null,
    upsert: async (table, id, row) => {
      assert.equal(table, 'contact_hashes');
      hashes.set(row.kind, row.hash);
    },
    update: async (table, id, patch) => ({ userId: id, ...patch }),
  };
  const invoke = (action, data = {}) => handler({
    store, log: () => {}, error: message => assert.fail(message),
    req: {
      headers: { 'x-appwrite-user-id': 'alice' },
      bodyJson: { action, ...data, salt: 'ignored' },
    },
    res: { json: (body, status = 200) => ({ body, status }) },
  });
  assert.equal((await invoke('salt')).body.salt, store.salt);
  assert.equal((await invoke('settings', { discoverEmail: true, phone: '+1 415 555 0100' })).status, 200);
  assert.equal(hashes.get('email'), R.contactHash(store.salt, 'email', 'alice@example.org'));
  assert.equal(hashes.get('phone'), R.contactHash(store.salt, 'phone', '4155550100'));
  store.salt = undefined;
  assert.equal((await invoke('salt')).status, 503);
});

test('a block hides active and final scores, invitations and nudges in both directions', async () => {
  const { default: handler } = await import('../src/main.js');
  const block = { userA: 'alice', userB: 'bob', status: 'blocked', blockedBy: 'alice' };
  const joined = { creatorId: 'alice', memberIds: ['alice', 'bob'] };
  const final = { creatorId: 'charlie', memberIds: ['bob'], results: '[{"userId":"alice","score":345}]' };
  const invite = { ...joined, invitedIds: ['bob'] };
  for (const me of ['bob', 'alice']) {
    const other = me === 'bob' ? 'alice' : 'bob';
    const store = {
      user: async () => ({ email: me + '@example.invalid' }),
      get: async table => ({ people: { userId: me }, challenges: invite, friendships: block })[table],
      listAll: async (table, queries) => {
        if (table === 'friendships') return JSON.parse(queries[0]).attribute === 'userA' ? [block] : [];
        if (table === 'challenges') return me === 'bob' ? [joined, final, invite] : [joined];
        if (table === 'social_days') assert.fail('must not load blocked scores');
        return [];
      },
      list: async table => {
        if (table === 'nudges') return [{ fromId: other }];
        return table === 'challenges' ? [invite] : [];
      },
    };
    const invoke = action => handler({
      store, log: () => {}, error: message => assert.fail(message),
      req: { headers: { 'x-appwrite-user-id': me }, bodyJson: { action, userId: other, id: 'test', accept: true } },
      res: { json: (body, status = 200) => ({ body, status }) },
    });
    const overview = await invoke('overview');
    assert.deepEqual(overview.body.challenges, []);
    assert.deepEqual(overview.body.nudges, []);
    const inbox = await invoke('inbox');
    assert.deepEqual(inbox.body.invites, []);
    assert.deepEqual(inbox.body.nudges, []);
    if (me === 'bob') {
      assert.equal((await invoke('challenge_respond')).status, 404);
      assert.equal((await invoke('block')).status, 200);
      assert.equal((await invoke('unblock')).status, 200);
    }
  }
});
