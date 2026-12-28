import { createRemoteJWKSet, jwtVerify } from 'jose';

const google = createRemoteJWKSet(new URL('https://www.googleapis.com/oauth2/v3/certs'));
const sessionLifetime = 30 * 86400 * 1000;
const validSession = token => typeof token === 'string' && /^ow_[a-f0-9]{64}$/.test(token);
const hex = bytes => Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('');
const hash = async text => hex(new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text))));
export const hashSessionToken = token => hash(token);
const identity = (id, email, name) => ({ $id: id, email, name, status: true, labels: ['google'] });
const invalid = () => Object.assign(new Error('Invalid Google ID token'), { status: 401 });

async function verify(env, token, maxAge) {
  const audience = (env.GOOGLE_WEB_CLIENT_ID || '').split(',').map(s => s.trim()).filter(Boolean);
  if (!audience.length) throw Object.assign(new Error('Google login unavailable'), { status: 503 });
  if (typeof token !== 'string' || !token || token.length > 16384) throw invalid();
  let payload;
  try {
    ({ payload } = await jwtVerify(token, google, {
      algorithms: ['RS256'],
      maxTokenAge: maxAge,
      issuer: ['accounts.google.com', 'https://accounts.google.com'],
      audience,
      requiredClaims: ['exp', 'iat', 'sub', 'email', 'email_verified'],
    }));
  } catch (err) {
    // Never propagate token claims or network response bodies to callers.
    if (err instanceof TypeError || err.code === 'ERR_JWKS_TIMEOUT' || err.code === 'ERR_JOSE_GENERIC') {
      throw Object.assign(new Error('Google verification unavailable'), { status: 503 });
    }
    throw invalid();
  }
  const { sub, email, email_verified, iat, exp, aud } = payload;
  if (typeof aud !== 'string' || typeof sub !== 'string' || !/^[!-~]{1,255}$/.test(sub) ||
      !Number.isSafeInteger(iat) || !Number.isSafeInteger(exp) || iat <= 0 ||
      iat > Math.floor(Date.now() / 1000) || exp <= iat ||
      email_verified !== true || typeof email !== 'string' ||
      email.length > 320 || !/^[^\s@]+@[^\s@]+$/.test(email)) throw invalid();

  // Must match google-auth's userIdForSub so existing data retains its owner.
  const id = 'g' + (await hash(sub)).slice(0, 23);
  const name = [payload.name, payload.given_name].find(s => typeof s === 'string' && s.trim());
  return identity(id, email, (name || 'OpenWatch user').slice(0, 128));
}

export async function reauthenticate(env, idToken, userId) {
  const user = await verify(env, idToken, 300);
  if (user.$id !== userId) throw invalid();
}

export async function login(env, idToken) {
  const user = await verify(env, idToken);
  const token = 'ow_' + hex(crypto.getRandomValues(new Uint8Array(32)));
  const now = Date.now();
  await env.DB.prepare('DELETE FROM openwatch_sessions WHERE expires_at <= ?').bind(now).run();
  await env.DB.prepare(`INSERT INTO openwatch_sessions (token_hash, user_id, email, name, expires_at)
    VALUES (?, ?, ?, ?, ?)`).bind(await hashSessionToken(token), user.$id, user.email, user.name, now + sessionLifetime).run();
  return { token, user };
}

export async function account(env, token) {
  if (!validSession(token)) return null;
  const row = await env.DB.prepare(`SELECT user_id, email, name FROM openwatch_sessions
    WHERE token_hash = ? AND expires_at > ?`).bind(await hashSessionToken(token), Date.now()).first();
  return row ? identity(row.user_id, row.email, row.name) : null;
}

export async function logout(env, token) {
  if (!validSession(token)) return;
  await env.DB.prepare('DELETE FROM openwatch_sessions WHERE token_hash = ?').bind(await hashSessionToken(token)).run();
}
