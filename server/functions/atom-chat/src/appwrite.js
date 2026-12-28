// Minimal Appwrite REST client for functions: TablesDB rows plus self-execution.
// Uses the per-execution dynamic API key, so no long-lived secret lives in the function.

export const DB = 'openwatch';

export const q = {
  equal: (attribute, values) => JSON.stringify({ method: 'equal', attribute, values: Array.isArray(values) ? values : [values] }),
  orderDesc: (attribute) => JSON.stringify({ method: 'orderDesc', attribute }),
  orderAsc: (attribute) => JSON.stringify({ method: 'orderAsc', attribute }),
  limit: (n) => JSON.stringify({ method: 'limit', values: [n] }),
  offset: (n) => JSON.stringify({ method: 'offset', values: [n] }),
};

export const ownerPermissions = (userId) => [
  `read("user:${userId}")`,
  `update("user:${userId}")`,
  `delete("user:${userId}")`,
];

/** Read-only for the user: rows only the server may change (messages, memory graph). */
export const readerPermissions = (userId) => [`read("user:${userId}")`, `delete("user:${userId}")`];

export function appwrite(req) {
  const endpoint = process.env.APPWRITE_FUNCTION_API_ENDPOINT;
  const project = process.env.APPWRITE_FUNCTION_PROJECT_ID;
  const key = req.headers['x-appwrite-key'];

  async function call(method, path, body) {
    const res = await fetch(endpoint + path, {
      method,
      headers: {
        'X-Appwrite-Project': project,
        'X-Appwrite-Key': key,
        'Content-Type': 'application/json',
      },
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
  }

  const base = (table) => `/tablesdb/${DB}/tables/${table}/rows`;
  const qs = (queries) => (queries.length ? '?' + queries.map((x) => 'queries[]=' + encodeURIComponent(x)).join('&') : '');

  return {
    call,
    list: async (table, queries = []) => (await call('GET', base(table) + qs(queries))).rows ?? [],
    get: async (table, id) => {
      try {
        return await call('GET', `${base(table)}/${encodeURIComponent(id)}`);
      } catch (e) {
        if (e.status === 404) return null;
        throw e;
      }
    },
    create: (table, data, permissions, id = 'unique()') => call('POST', base(table), { rowId: id, data, permissions }),
    upsert: (table, id, data, permissions) => call('PUT', `${base(table)}/${encodeURIComponent(id)}`, { data, permissions }),
    update: (table, id, data) => call('PATCH', `${base(table)}/${encodeURIComponent(id)}`, { data }),
    remove: (table, id) => call('DELETE', `${base(table)}/${encodeURIComponent(id)}`),
    /** Queue another run of this same function in the background. */
    runAsync: (body) =>
      call('POST', `/functions/${process.env.APPWRITE_FUNCTION_ID}/executions`, {
        body: JSON.stringify(body),
        async: true,
        path: '/',
        method: 'POST',
        headers: { 'content-type': 'application/json' },
      }),
  };
}
