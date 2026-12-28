import { forecast, purgeWeather } from './weather.js';
import { withConnectorOwner } from './connector-owner.js';
import { connectors, revokeConnectors } from './connectors.js';
import { relay } from './gateway.js';
import { deleteAccount } from './account.js';
import { purgeReports, reportBodyLimit, saveReport } from './reports.js';
import { login, account, logout, reauthenticate, hashSessionToken } from './session.js';
import { handleChat as chat } from '../functions/atom-chat/src/main.js';
import { handleSocial as social } from '../functions/social/src/main.js';
import invite from '../functions/invite/src/main.js';
import { createStore } from './store.js';

const sizeLimit = 96 * 1024;
const responses = {
  json: (body, status = 200) => ({ responseBody: JSON.stringify(body), responseStatusCode: status }),
  text: (text, status, headers) => new Response(text, { status, headers }),
};
const json = (body, status = 200) => Response.json(body, { status, headers: { 'cache-control': 'private, no-store' } });
const fail = (status, type) => json({ type, message: type.replaceAll('_', ' ') }, status);
const object = value => value && typeof value === 'object' && !Array.isArray(value);

const common = { userId: 36, updatedAt: 40, extras: 1000 };
const fields = {
  profiles: { ...common, name: 128, sex: 24, birthDate: 10, heightCm: 'number', weightKg: 'number', goals: 'array', trackCycle: 'boolean', units: 12 },
  days: { ...common, date: 10, sleepMin: 'number', sleepPerf: 'number', recovery: 'number', strain: 'number', hrv: 'number', rhr: 'number', steps: 'number', stress: 'number', energy: 'number', bioAge: 'number', cyclePhase: 24 },
};
function validData(table, row, userId, data) {
  if (!object(data) || data.userId !== userId) return false;
  if (table === 'profiles' && row !== userId) return false;
  if (table === 'days') {
    if (!/^\d{4}-\d{2}-\d{2}$/.test(data.date)) return false;
    const day = new Date(data.date);
    if (!Number.isFinite(day.getTime()) || day.toISOString().slice(0,10) !== data.date) return false;
    if (row !== userId + '_' + data.date.replaceAll('-', '')) return false;
  }
  return Object.entries(data).every(([k,v]) => {
    if (!Object.hasOwn(fields[table], k)) return false;
    const type = fields[table][k];
    if (type === 'number') return Number.isFinite(v);
    if (type === 'array') return Array.isArray(v) && v.length <= 50 && v.every(x => typeof x === 'string' && x.length <= 32);
    if (type === 'boolean') return typeof v === 'boolean';
    return typeof v === 'string' && v.length <= type;
  });
}

const oversized = Symbol('oversized');
async function body(request, limit = sizeLimit, oversizeResult = null, type = /^application\/json(?:;|$)/i) {
  if (!request.body || !type.test(request.headers.get('content-type') || '')) return null;
  if (Number(request.headers.get('content-length')) > limit) return oversizeResult;
  const reader = request.body.getReader();
  let total = 0;
  let text = '';
  const decoder = new TextDecoder('utf-8', { fatal: oversizeResult === oversized });
  for (;;) {
    const chunk = await reader.read();
    if (chunk.done) break;
    total += chunk.value.length;
    if (total > limit) { await reader.cancel(); return oversizeResult; }
    try { text += decoder.decode(chunk.value, { stream: true }); }
    catch { await reader.cancel(); return null; }
  }
  try { return JSON.parse(text + decoder.decode()); } catch { return null; }
}

export async function handle(request, env, ctx, resolveAccount = account) {
  const url = new URL(request.url);
  const path = url.pathname;
  if (path === '/' && request.method === 'GET')
    return invite({ req: { query: { u: url.searchParams.get('u') } }, res: responses });
  const put = request.method === 'PUT' && /^\/tablesdb\/openwatch\/tables\/(profiles|days)\/rows\/([A-Za-z0-9_.-]+)$/.exec(path);
  const call = request.method === 'POST' && /^\/functions\/(social|atom-chat)\/executions$/.exec(path);
  const signIn = path === '/session/google' && request.method === 'POST';
  const signOut = path === '/session' && request.method === 'DELETE';
  const connector = path === '/connectors' && request.method === 'POST';
  const completion = path === '/chat/completions' && request.method === 'POST';
  const remove = path === '/account/delete' && request.method === 'POST';
  const me = path === '/account' && request.method === 'GET';
  const weather = path === '/weather' && request.method === 'POST';
  const report = path === '/support/reports' && request.method === 'POST';
  if (!put && !call && !signIn && !signOut && !me && !completion && !connector && !remove && !report && !weather) return fail(404, 'not_found');
  if (!env.DB || env.OPENWATCH_ENABLED !== 'true') return fail(503, 'sync_not_ready');
  try {
    if (signIn) {
      if (!env.LOGIN_LIMITER || !env.GOOGLE_WEB_CLIENT_ID) return fail(503, 'login_unavailable');
      const { success } = await env.LOGIN_LIMITER.limit({ key: request.headers.get('CF-Connecting-IP') || 'unknown' });
      if (!success) return fail(429, 'rate_limited');
      const credentials = await body(request);
      if (typeof credentials?.idToken !== 'string' || credentials.idToken.length > 16384) return fail(400, 'invalid_token');
      try {
        return json(await login(env, credentials.idToken));
      } catch (err) {
        if (err.status === 401) return fail(401, 'invalid_token');
        throw err;
      }
    }
    if (signOut) {
      const token = request.headers.get('Authorization')?.match(/^Bearer (ow_[0-9a-f]{64})$/)?.[1];
      if (!token) return fail(401, 'invalid_session');
      await logout(env, token);
      return json({});
    }
    const token = request.headers.get('Authorization')?.match(/^Bearer (ow_[0-9a-f]{64})$/)?.[1];
    if (!token) return fail(401, 'invalid_session');
    const user = await resolveAccount(env, token);
    if (!user) return fail(401, 'invalid_session');
    // Only a verified server-side identity may read or write a row.
    if (!user.email && !user.phone && !user.labels?.includes('google')) return fail(403, 'sign_in_required');
    if (me) return json({ $id: user.$id, email: user.email, name: user.name });
    if (weather) {
      if (env.WEATHER_ENABLED !== 'true' || !env.WEATHER_LIMITER) return fail(503, 'weather_unavailable');
      if (!(await env.WEATHER_LIMITER.limit({ key: user.$id })).success) return fail(429, 'rate_limited');
      const input = await body(request, 256);
      if (url.search || !object(input)) return fail(400, 'invalid_request');
      // The session may have expired while the request body was in flight.
      if ((await resolveAccount(env, token))?.$id !== user.$id) return fail(401, 'invalid_session');
      const result = await forecast(env.DB, input, (response, limit, type) => body(response, limit, null, type));
      return result.error ? fail(result.status, result.error) : json(result.body);
    }
    if (report) {
      if (url.search) return fail(400, 'invalid_request');
      if (!env.REPORT_LIMITER) return fail(503, 'reports_unavailable');
      if (!(await env.REPORT_LIMITER.limit({ key: user.$id })).success) return fail(429, 'rate_limited');
      const input = await body(request, reportBodyLimit, oversized);
      if (input === oversized) return fail(413, 'report_too_large');
      const result = await saveReport(env.DB, user.$id, await hashSessionToken(token), input);
      return result.error ? fail(result.status, result.error) : json(result.body);
    }
    if (connector) {
      if (!env.COMPOSIO_API_KEY?.trim() || !env.CONNECTOR_LIMITER) return fail(503, 'connectors_unavailable');
      if (!(await env.CONNECTOR_LIMITER.limit({ key: user.$id })).success) return fail(429, 'rate_limited');
      const input = await body(request, 8192);
      if (!object(input) || url.search) return fail(400, 'invalid_request');
      const result = await connectors(input, user.$id, env.COMPOSIO_API_KEY, env.DB, token);
      return result.error ? fail(result.status, result.error) : json(result.body);
    }
    const limitChat = async () => {
      if (!env.AI_GATEWAY_API_KEY || !env.CHAT_LIMITER) return fail(503, 'chat_unavailable');
      const { success } = await env.CHAT_LIMITER.limit({ key: user.$id });
      if (!success) return fail(429, 'rate_limited');
    };
    if (completion) {
      const denied = await limitChat();
      if (denied) return denied;
    }
    // The app renders up to 8 MiB of JPEG pages, plus base64 and JSON framing.
    const payload = await body(request, completion ? 12 * 1024 * 1024 : sizeLimit);
    if (!object(payload)) return fail(400, 'invalid_request');
    if (remove) {
      if (payload.confirm !== 'delete' || typeof payload.idToken !== 'string') return fail(400, 'confirmation_required');
      if (!env.LOGIN_LIMITER || !env.GOOGLE_WEB_CLIENT_ID) return fail(503, 'login_unavailable');
      if (!(await env.LOGIN_LIMITER.limit({ key:user.$id })).success) return fail(429, 'rate_limited');
      try {
        await reauthenticate(env, payload.idToken, user.$id);
      } catch (err) {
        if (err.status === 401) return fail(403, 'verification_failed');
        throw err;
      }
      try {
        await withConnectorOwner(env.DB, user.$id, token, true, async subject => {
          await revokeConnectors(subject, env.COMPOSIO_API_KEY);
          await deleteAccount(env.DB, user.$id);
        });
      } catch {
        return fail(503, 'deletion_incomplete_retry');
      }
      return json({ deleted:true });
    }
    if (completion) return await relay(payload, env.AI_GATEWAY_API_KEY);
    const invoke = (fn, data) => fn({
      store, userId: user.$id, body: data,
      res: responses, log: () => {}, error: () => {},
    });
    const enqueue = async task => {
      if (task.action !== 'remember' || task.userId !== user.$id) throw new Error('invalid job');
      ctx.waitUntil(invoke(chat, task));
    };
    const store = createStore(env.DB, { user, sessionHash: await hashSessionToken(token), enqueue, salt: env.SOCIAL_CONTACT_SALT, apiKey: env.AI_GATEWAY_API_KEY });
    if (put) {
      if (!validData(put[1], put[2], user.$id, payload.data)) return fail(403, 'invalid_row');
      return json(await store.upsert(put[1], put[2], payload.data, []));
    }
    if (typeof payload.body !== 'string' || payload.async !== false) return fail(400, 'invalid_execution');
    let data;
    try { data = JSON.parse(payload.body); } catch { return fail(400, 'invalid_execution'); }
    if (!object(data) || data.action === 'remember') return fail(400, 'invalid_action');
    if (call[1] === 'atom-chat') {
      const denied = await limitChat();
      if (denied) return denied;
    }
    return json(await invoke(call[1] === 'social' ? social : chat, data));
  } catch (error) {
    if (error.status === 401) return fail(401, 'invalid_session');
    return fail(503, 'service_unavailable');
  }
}
export default {
  fetch: (request, env, ctx) => handle(request, env, ctx),
  scheduled: (_event, env) => Promise.all([purgeReports(env.DB), purgeWeather(env.DB)]),
};
