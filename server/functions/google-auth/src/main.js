// google-auth: exchange a Google ID token (from Android Credential Manager) for an Appwrite session.
//
// POST body: { "idToken": "..." }   (call it with the app's current anonymous session, if any)
// Response:  { "userId": "...", "secret": "...", "created": true, "migrated": 42 }
// The app then calls account.createSession(userId, secret).
//
// The Appwrite user ID is derived from Google's stable `sub`, so every sign-in lands on the same
// user. If the caller is an anonymous user, their rows move to the Google user and the anonymous
// user is deleted, so nothing logged before signing in is lost.

import { createHash } from 'node:crypto';
import { OAuth2Client } from 'google-auth-library';

const DB = 'openwatch';
const ISSUERS = ['accounts.google.com', 'https://accounts.google.com'];
/** table -> how the user's rows are permissioned; days and profiles have IDs derived from the user. */
const TABLES = {
  profiles: 'owner',
  days: 'owner',
  conversations: 'owner',
  memories: 'reader',
  edges: 'reader',
  messages: 'reader',
};

export const userIdForSub = (sub) => 'g' + createHash('sha256').update(String(sub)).digest('hex').slice(0, 23);

const perms = (kind, userId) =>
  kind === 'owner'
    ? [`read("user:${userId}")`, `update("user:${userId}")`, `delete("user:${userId}")`]
    : [`read("user:${userId}")`, `delete("user:${userId}")`];

function api(req) {
  const endpoint = process.env.APPWRITE_FUNCTION_API_ENDPOINT;
  const project = process.env.APPWRITE_FUNCTION_PROJECT_ID;
  const key = req.headers['x-appwrite-key'];
  return async (method, path, body) => {
    const res = await fetch(endpoint + path, {
      method,
      headers: { 'X-Appwrite-Project': project, 'X-Appwrite-Key': key, 'Content-Type': 'application/json' },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    const text = await res.text();
    const data = text ? JSON.parse(text) : {};
    if (!res.ok) {
      const err = new Error(`${method} ${path.split('?')[0]} ${res.status}: ${data.message ?? text}`);
      err.status = res.status;
      throw err;
    }
    return data;
  };
}

const query = (o) => 'queries[]=' + encodeURIComponent(JSON.stringify(o));

function parse(req) {
  if (req.bodyJson && typeof req.bodyJson === 'object') return req.bodyJson;
  try {
    return JSON.parse(req.bodyText || req.body || '{}');
  } catch {
    return {};
  }
}

export default async ({ req, res, log, error }) => {
  const audiences = (process.env.GOOGLE_WEB_CLIENT_ID || '').split(',').map((s) => s.trim()).filter(Boolean);
  if (!audiences.length) {
    return res.json({ error: 'not_configured', message: 'Google sign-in is not configured yet: set GOOGLE_WEB_CLIENT_ID on the google-auth function.' }, 503);
  }
  const { idToken } = parse(req);
  if (!idToken || typeof idToken !== 'string') return res.json({ error: 'bad_request', message: 'idToken is required.' }, 400);

  let payload;
  try {
    const ticket = await new OAuth2Client().verifyIdToken({ idToken, audience: audiences });
    payload = ticket.getPayload();
  } catch (e) {
    log(`token rejected: ${e.message}`);
    return res.json({ error: 'invalid_token', message: 'That Google sign-in could not be verified.' }, 401);
  }
  if (!payload?.sub || !ISSUERS.includes(payload.iss)) return res.json({ error: 'invalid_token', message: 'Unexpected token issuer.' }, 401);
  if (payload.email && payload.email_verified !== true) return res.json({ error: 'unverified_email', message: 'Verify your Google email first.' }, 403);

  const call = api(req);
  try {
    const userId = userIdForSub(payload.sub);
    const created = await ensureUser(call, userId, payload);
    let migrated = 0;
    const caller = req.headers['x-appwrite-user-id'];
    if (caller && caller !== userId && (await isAnonymous(call, caller))) {
      migrated = await migrate(call, caller, userId);
      await call('DELETE', `/users/${caller}`);
      log(`moved ${migrated} rows from anonymous ${caller}`);
    }
    const token = await call('POST', `/users/${userId}/tokens`, { length: 64, expire: 300 });
    return res.json({ userId, secret: token.secret, created, migrated });
  } catch (e) {
    error(e.stack || String(e));
    return res.json({ error: 'server_error', message: 'Sign-in failed on the server. Try again.' }, 500);
  }
};

async function ensureUser(call, userId, p) {
  let created = false;
  try {
    await call('GET', `/users/${userId}`);
  } catch (e) {
    if (e.status !== 404) throw e;
    const base = { userId, name: (p.name || p.given_name || 'OpenWatch user').slice(0, 128) };
    try {
      await call('POST', '/users', p.email ? { ...base, email: p.email } : base);
    } catch (conflict) {
      // The email may already belong to another login method; the Google user still gets its own account.
      if (conflict.status !== 409) throw conflict;
      await call('POST', '/users', base);
    }
    await call('PUT', `/users/${userId}/labels`, { labels: ['google'] });
    created = true;
  }
  await call('PATCH', `/users/${userId}/prefs`, {
    prefs: {
      googleSub: p.sub,
      email: p.email ?? '',
      name: p.name ?? '',
      givenName: p.given_name ?? '',
      picture: p.picture ?? '',
      lastSignIn: new Date().toISOString(),
    },
  });
  return created;
}

async function isAnonymous(call, userId) {
  try {
    const u = await call('GET', `/users/${userId}`);
    return !u.email && !u.phone && !(u.labels ?? []).includes('google');
  } catch {
    return false;
  }
}

/** Moves every row the anonymous user owns to [to]. Row IDs are kept so graph edges stay valid. */
async function migrate(call, from, to) {
  let moved = 0;
  for (const [table, kind] of Object.entries(TABLES)) {
    for (;;) {
      const page = await call('GET', `/tablesdb/${DB}/tables/${table}/rows?${query({ method: 'equal', attribute: 'userId', values: [from] })}&${query({ method: 'limit', values: [100] })}`);
      const rows = page.rows ?? [];
      if (!rows.length) break;
      for (const row of rows) {
        const data = Object.fromEntries(Object.entries(row).filter(([k]) => !k.startsWith('$')));
        data.userId = to;
        let id = row.$id;
        if (table === 'profiles') id = to;
        if (table === 'days') id = `${to}_${String(row.date).replace(/-/g, '')}`;
        await call('DELETE', `/tablesdb/${DB}/tables/${table}/rows/${encodeURIComponent(row.$id)}`);
        await call('PUT', `/tablesdb/${DB}/tables/${table}/rows/${encodeURIComponent(id)}`, { data, permissions: perms(kind, to) });
        moved++;
      }
    }
  }
  return moved;
}
