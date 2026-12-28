import { connectorOwner, withConnectorOwner } from './connector-owner.js';
import { projectRead } from './connector-data.js';

// The client selects a service, never a tool, user, argument, callback, config or URL.
const services = {
  strava: ['Strava', 'STRAVA_LIST_ATHLETE_ACTIVITIES', 'Recent activities', { per_page: 30 }],
  google_health: ['Google Health', 'GOOGLE_HEALTH_LIST_DATA_POINTS', 'Recent exercise', { data_type: 'exercise', page_size: 25 }],
  dexcom: ['Dexcom', 'DEXCOM_LIST_EGVS', 'Glucose readings over 24 hours'],
  exist: ['Exist', 'EXIST_GET_ATTRIBUTES_WITH_VALUES', 'Recent activity and workouts', { groups: 'activity,workouts', limit: 20 }],
  mindbody: ['Mindbody', 'MINDBODY_LIST_LOCATIONS', 'Studio locations', { limit: 1 }],
};
const fields = {
  catalog: [], accounts: [], link: ['toolkit'], connectKey: ['toolkit', 'values'],
  latest: ['toolkit', 'accountId'], disconnect: ['accountId'],
};
const supported = slug => typeof slug === 'string' && Object.hasOwn(services, slug);
const accountId = id => typeof id === 'string' && /^ca_[a-zA-Z0-9_-]{1,120}$/.test(id);
const exact = (obj, keys) => obj && typeof obj === 'object' && !Array.isArray(obj) &&
  Object.keys(obj).length === keys.length && keys.every(k => Object.hasOwn(obj, k));
class Failure extends Error {
  constructor(status, type) { super(type); this.status = status; }
}
function requireResult(ok) {
  if (!ok) throw new Failure(502, 'connector_failed');
}

async function provider(key, path, method = 'GET', body) {
  const response = await fetch('https://backend.composio.dev/api/v3.1' + path, {
    method, headers: { 'x-api-key': key, Accept: 'application/json', 'Content-Type': 'application/json' },
    body: body && JSON.stringify(body), redirect: 'error', signal: AbortSignal.timeout(15000),
  });
  if (response.status === 429) throw new Failure(429, 'rate_limited');
  if (method === 'DELETE' && response.status === 204) return { success: true };
  requireResult(response.ok && response.body);
  let bytes = 0;
  const capped = response.body.pipeThrough(new TransformStream({
    transform(chunk, controller) {
      bytes += chunk.byteLength;
      requireResult(bytes <= 2 * 1024 * 1024);
      controller.enqueue(chunk);
    },
  }));
  return new Response(capped).json();
}

// Use only provisioned auth configs. Never create or change a project's scopes from a phone.
async function configs(api, filter) {
  const params = new URLSearchParams({ toolkit_slug: filter || Object.keys(services).join(','), limit: '200' });
  const result = await api('/auth_configs?' + params);
  requireResult(Array.isArray(result.items));
  const configured = new Map();
  for (const entry of result.items) {
    const slug = entry?.toolkit?.slug;
    if (!supported(slug) || (filter && slug !== filter) || entry.status !== 'ENABLED' ||
        entry.auth_scheme !== (slug === 'mindbody' ? 'API_KEY' : 'OAUTH2') ||
        typeof entry.id !== 'string' || !/^ac_[a-zA-Z0-9_-]{1,120}$/.test(entry.id)) continue;
    // If multiple configs exist, do not guess which permissions to grant.
    configured.set(slug, configured.has(slug) ? null : entry);
  }
  requireResult(!result.next_cursor);
  return configured;
}

async function catalog(api) {
  const configured = await configs(api);
  return { items: Object.entries(services).filter(([slug]) => configured.get(slug)).map(([slug, [name, , description]]) => ({
    slug, name, configured: true,
    composio_managed_auth_schemes: configured.get(slug).is_composio_managed === true ? ['OAUTH2'] : [],
    meta: { description, categories: ['health'], tools_count: 1 },
  })) };
}

async function accounts(api, userId, id, cleanup = false) {
  // v3.1 deprecates user_id in responses. Always intersect the provider's private user filter
  // with an exact account filter for operations instead of fetching an ID by itself.
  const query = new URLSearchParams({ user_ids: userId, account_type: 'PRIVATE', limit: '100' });
  if (id) query.set('connected_account_ids', id);
  const items = [];
  for (let page = 0; page < 5; page++) {
    const result = await api('/connected_accounts?' + query);
    requireResult(Array.isArray(result.items));
    for (const row of result.items) {
      const slug = row?.toolkit?.slug;
      if ((Object.hasOwn(row, 'user_id') && row.user_id !== userId) ||
          (row.experimental?.account_type ?? row.account_type ?? 'PRIVATE') !== 'PRIVATE') continue;
      // Never certify a malformed owned record as a successful deletion.
      if (cleanup) requireResult(supported(slug) && accountId(row.id));
      if (!supported(slug) || !accountId(row.id) || (id && row.id !== id)) continue;
      const disabled = row.is_disabled || row.auth_config?.is_disabled;
      const status = disabled ? 'DISABLED' : row.status;
      if (!cleanup && !['ACTIVE', 'INITIATED', 'INITIALIZING', 'FAILED', 'EXPIRED', 'INACTIVE', 'REVOKED', 'DISABLED'].includes(status)) continue;
      items.push({ id: row.id, toolkit: { slug }, status });
    }
    if (!result.next_cursor) return items;
    requireResult(typeof result.next_cursor === 'string' && result.next_cursor.length < 2048);
    query.set('cursor', result.next_cursor);
  }
  throw new Failure(502, 'connector_failed');
}

async function owned(api, userId, id, slug) {
  const rows = await accounts(api, userId, id);
  if (rows.length !== 1 || (slug && rows[0].toolkit.slug !== slug)) throw new Failure(404, 'connection_not_found');
  return rows[0];
}

async function execute(api, userId, id, slug) {
  const [, tool, name, args] = services[slug];
  const now = Date.now();
  const result = await api('/tools/execute/' + tool, 'POST', {
    connected_account_id: id, user_id: userId,
    arguments: args ?? { start_time: new Date(now - 86400000).toISOString(), end_time: new Date(now).toISOString() },
  });
  requireResult(result.successful === true && !result.error && result.data != null);
  return { tool: { slug: tool, name }, data: projectRead(slug, result.data) };
}

async function run(api, input, db, user, token) {
  const { action, toolkit, accountId: id, values } = input;
  if (typeof action !== 'string' || !Object.hasOwn(fields, action) || !exact(input, ['action', ...fields[action]]) ||
      (fields[action].includes('accountId') && !accountId(id))) throw new Failure(400, 'invalid_request');
  if (action === 'catalog') return catalog(api);
  if (action !== 'accounts' && action !== 'disconnect' && !supported(toolkit)) throw new Failure(422, 'unsupported_connector');
  if (['accounts', 'latest', 'disconnect'].includes(action)) {
    const subject = await connectorOwner(db, user, token);
    if (!subject) {
      if (action === 'accounts') return { items: [] };
      throw new Failure(404, 'connection_not_found');
    }
    return existing(api, 'openwatch:' + subject, action, id, toolkit);
  }
  if ((action === 'connectKey') !== (toolkit === 'mindbody')) throw new Failure(422, 'unsupported_connector');
  if (action === 'connectKey' && (!exact(values, ['generic_api_key', 'generic_id']) ||
      typeof values.generic_api_key !== 'string' || !/^[!-~]{1,512}$/.test(values.generic_api_key) ||
      typeof values.generic_id !== 'string' || !/^-?\d{1,12}$/.test(values.generic_id))) throw new Failure(400, 'invalid_request');
  const config = (await configs(api, toolkit)).get(toolkit);
  if (!config) throw new Failure(422, 'connector_setup_required');
  return withConnectorOwner(db, user, token, false, subject =>
    create(api, 'openwatch:' + subject, action, toolkit, config, values));
}

async function existing(api, userId, action, id, toolkit) {
  if (action === 'accounts') return { items: await accounts(api, userId) };
  if (action === 'disconnect') {
    await owned(api, userId, id);
    const result = await api('/connected_accounts/' + id, 'DELETE');
    requireResult(result.success === true);
    return { ok: true };
  }
  const connection = await owned(api, userId, id, toolkit);
  if (connection.status !== 'ACTIVE') throw new Failure(409, 'connection_inactive');
  return execute(api, userId, id, toolkit);
}

async function create(api, userId, action, toolkit, config, values) {
  if (action === 'link') {
    const link = await api('/connected_accounts/link', 'POST', {
      auth_config_id: config.id, user_id: userId, callback_url: 'openwatch://localhost/composio',
    });
    requireResult(typeof link.redirect_url === 'string' && /^https:\/\/connect\.composio\.dev\/link\/ln_[a-zA-Z0-9_-]+$/.test(link.redirect_url)
      && accountId(link.connected_account_id));
    return { redirect_url: link.redirect_url, connected_account_id: link.connected_account_id };
  }
  const created = await api('/connected_accounts', 'POST', {
    auth_config: { id: config.id },
    connection: { user_id: userId, state: { authScheme: 'API_KEY', val: { status: 'ACTIVE', ...values } } },
  });
  requireResult(accountId(created.id));
  const connection = await owned(api, userId, created.id, toolkit);
  try {
    if (connection.status !== 'ACTIVE') throw new Failure(409, 'connection_inactive');
    await execute(api, userId, created.id, toolkit);
  } catch (error) {
    // Only discard the newly created and owner-checked Mindbody connection.
    await api('/connected_accounts/' + created.id, 'DELETE').catch(() => {});
    throw error;
  }
  return { id: created.id };
}

// Called only after fresh Google verification. Keep the D1 owner and login on
// failure so another deletion request can finish the remaining grants.
export async function revokeConnectors(subject, key) {
  if (!subject) return;
  requireResult(key?.trim());
  const api = (...args) => provider(key, ...args);
  const owner = 'openwatch:' + subject;
  const grants = await accounts(api, owner, null, true);
  if (!grants.length) return;
  // Leave capacity for pagination and verification in each Worker request.
  const ids = [...new Set(grants.map(grant => grant.id))].slice(0, 25);
  for (let i = 0; i < ids.length; i += 5) {
    await Promise.allSettled(ids.slice(i, i + 5).map(id => api('/connected_accounts/' + id, 'DELETE')));
  }
  // Confirm upstream state even on timeouts, partial failures or duplicate responses.
  requireResult((await accounts(api, owner, null, true)).length === 0);
}

export async function connectors(input, user, key, db, token) {
  if (typeof user !== 'string' || !/^[a-zA-Z0-9_.-]{1,36}$/.test(user)) return { status: 401, error: 'invalid_session' };
  try {
    return { body: await run((...args) => provider(key, ...args), input, db, user, token) };
  } catch (error) {
    return error instanceof Failure ? { status: error.status, error: error.message } : { status: 502, error: 'connector_failed' };
  }
}
