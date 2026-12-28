// Minimal Appwrite REST client for the social function (same style as atom-chat's).
// Uses the per-execution dynamic API key, so no long-lived secret lives in the function.

export const DB = 'openwatch';

const enc = encodeURIComponent;

export const q = {
  equal: (attribute, values) => JSON.stringify({ method: 'equal', attribute, values: Array.isArray(values) ? values : [values] }),
  notEqual: (attribute, value) => JSON.stringify({ method: 'notEqual', attribute, values: [value] }),
  contains: (attribute, value) => JSON.stringify({ method: 'contains', attribute, values: [value] }),
  greaterEqual: (attribute, value) => JSON.stringify({ method: 'greaterThanEqual', attribute, values: [value] }),
  lessEqual: (attribute, value) => JSON.stringify({ method: 'lessThanEqual', attribute, values: [value] }),
  greater: (attribute, value) => JSON.stringify({ method: 'greaterThan', attribute, values: [value] }),
  orderDesc: (attribute) => JSON.stringify({ method: 'orderDesc', attribute }),
  orderAsc: (attribute) => JSON.stringify({ method: 'orderAsc', attribute }),
  limit: (n) => JSON.stringify({ method: 'limit', values: [n] }),
  cursorAfter: (id) => JSON.stringify({ method: 'cursorAfter', values: [id] }),
};

export const read = (...userIds) => [...new Set(userIds)].map((u) => `read("user:${u}")`);

export function appwrite(req) {
  const endpoint = process.env.APPWRITE_FUNCTION_API_ENDPOINT;
  const project = process.env.APPWRITE_FUNCTION_PROJECT_ID;
  const key = req.headers['x-appwrite-key'];

  async function call(method, path, body) {
    const res = await fetch(endpoint + path, {
      method,
      headers: { 'X-Appwrite-Project': project, 'X-Appwrite-Key': key, 'Content-Type': 'application/json' },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    const text = await res.text();
    let data = {};
    try {
      data = text ? JSON.parse(text) : {};
    } catch {
      data = { message: text };
    }
    if (!res.ok) {
      const err = new Error(`${method} ${path.split('?')[0]} ${res.status}: ${data.message ?? text}`);
      err.status = res.status;
      throw err;
    }
    return data;
  }

  const base = (table) => `/tablesdb/${DB}/tables/${table}/rows`;
  const qs = (queries) => (queries.length ? '?' + queries.map((x) => 'queries[]=' + enc(x)).join('&') : '');

  /** Every matching row, following the cursor; [cap] keeps a runaway query bounded. */
  async function listAll(table, queries = [], cap = 2000) {
    const out = [];
    let after = null;
    for (;;) {
      const page = (await call('GET', base(table) + qs([...queries, q.limit(100), ...(after ? [q.cursorAfter(after)] : [])]))).rows ?? [];
      out.push(...page);
      if (page.length < 100 || out.length >= cap) return out;
      after = page[page.length - 1].$id;
    }
  }

  return {
    salt: process.env.SOCIAL_CONTACT_SALT,
    call,
    list: async (table, queries = []) => (await call('GET', base(table) + qs(queries))).rows ?? [],
    listAll,
    get: async (table, id) => {
      try {
        return await call('GET', `${base(table)}/${enc(id)}`);
      } catch (e) {
        if (e.status === 404) return null;
        throw e;
      }
    },
    /** Creates with a fixed ID; returns null when the ID is taken (409). */
    createOnce: async (table, id, data, permissions) => {
      try {
        return await call('POST', base(table), { rowId: id, data, permissions });
      } catch (e) {
        if (e.status === 409) return null;
        throw e;
      }
    },
    create: (table, data, permissions, id = 'unique()') => call('POST', base(table), { rowId: id, data, permissions }),
    upsert: (table, id, data, permissions) => call('PUT', `${base(table)}/${enc(id)}`, { data, permissions }),
    update: (table, id, data, permissions) =>
      call('PATCH', `${base(table)}/${enc(id)}`, permissions ? { data, permissions } : { data }),
    remove: async (table, id) => {
      try {
        await call('DELETE', `${base(table)}/${enc(id)}`);
      } catch (e) {
        if (e.status !== 404) throw e;
      }
    },
    user: async (id) => {
      try {
        return await call('GET', `/users/${enc(id)}`);
      } catch (e) {
        if (e.status === 404) return null;
        throw e;
      }
    },
  };
}
