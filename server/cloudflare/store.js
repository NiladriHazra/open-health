// Internal adapter for the existing server handlers, never a client-accessible query endpoint.
// Social reads and multi-party updates rely on the handlers' friendship and membership checks.
const PRIVATE = new Set(['profiles', 'days', 'memories', 'edges', 'conversations', 'messages']);
const OWNED = new Set([...PRIVATE, 'people', 'handles', 'contact_hashes', 'social_days']);
const TABLES = new Set([...OWNED, 'friendships', 'shares', 'challenges', 'nudges']);
const META = new Map([['$id', 'row_id'], ['$createdAt', 'created_at'], ['$updatedAt', 'updated_at'], ['userId', 'owner_id']]);
const COMPARE = new Map([['notEqual', '!='], ['greaterThan', '>'], ['greaterThanEqual', '>='], ['lessThan', '<'], ['lessThanEqual', '<=']]);
const ID = /^[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}$/;
const FIELD = /^[a-zA-Z][a-zA-Z0-9_]{0,63}$/;

function fail(status, message) {
  throw Object.assign(new Error(message), { status });
}

function id(value) {
  if (typeof value !== 'string' || !ID.test(value)) fail(400, 'Invalid row ID');
  return value;
}

function field(key) {
  if (typeof key !== 'string' || !FIELD.test(key) || key === 'constructor' || key === 'prototype') fail(400, 'Invalid field');
  return key;
}

function column(key) {
  return META.get(key) ?? `json_extract(data, '$.${field(key)}')`;
}

function scalar(value) {
  if (value === null || typeof value === 'boolean' || typeof value === 'string' || Number.isFinite(value)) return value;
  fail(400, 'Invalid field value');
}

function payload(data) {
  if (!data || Object.getPrototypeOf(data) !== Object.prototype || Object.keys(data).length > 48) fail(400, 'Invalid row');
  for (const [key, value] of Object.entries(data)) {
    field(key);
    if (Array.isArray(value)) value.forEach(scalar);
    else scalar(value);
  }
  const json = JSON.stringify(data);
  if (json.length > 256_000) fail(400, 'Row too large');
  return json;
}

function mapped(row) {
  return row && { ...JSON.parse(row.data), $id: row.row_id, $tableId: row.table_id, $databaseId: 'openwatch',
    $createdAt: row.created_at, $updatedAt: row.updated_at };
}

function scope(table, me, write = false) {
  if (!TABLES.has(table)) fail(400, 'Unknown table');
  // Only fixed table names enter SQL. Literal predicates also allow SQLite's partial indexes.
  const owned = (write ? OWNED : PRIVATE).has(table);
  return { where: [`table_id = '${table}'`, ...(owned ? ['owner_id = ?'] : [])], params: owned ? [me] : [] };
}

function parseQuery(query) {
  if (typeof query === 'string') {
    try { query = JSON.parse(query); } catch { fail(400, 'Invalid query'); }
  }
  if (!query || typeof query.method !== 'string') fail(400, 'Invalid query');
  const { method, attribute, values = [] } = query;
  const noValues = ['orderAsc', 'orderDesc', 'isNull'].includes(method);
  if (!Array.isArray(values) || values.length > 1000 ||
      (method !== 'equal' && values.length !== (noValues ? 0 : 1))) {
    fail(400, 'Invalid query values');
  }
  values.forEach(scalar);
  return { method, attribute, values };
}

function count(value, max) {
  if (!Number.isSafeInteger(value) || value < 0 || value > max) fail(400, 'Invalid pagination');
  return value;
}

function select(table, me, queries, cap) {
  if (!Array.isArray(queries) || queries.length > 32) fail(400, 'Invalid queries');
  const { where, params } = scope(table, me);
  const order = [];
  let limit = cap ?? 25;
  let offset = 0;
  let after;
  for (const query of queries) {
    const { method, attribute, values } = parseQuery(query);
    const [value] = values;
    if (method === 'limit') { limit = Math.min(count(value, 2000), cap ?? 2000); continue; }
    if (method === 'offset') { offset = count(value, Number.MAX_SAFE_INTEGER); continue; }
    if (method === 'cursorAfter') { after = id(value); continue; }
    const col = column(attribute);
    if (method === 'orderAsc' || method === 'orderDesc') {
      order.push(col + (method === 'orderAsc' ? ' ASC' : ' DESC'));
    } else if (method === 'isNull') {
      where.push(`${col} IS NULL`);
    } else if (method === 'equal' && values.length !== 1) {
      // A single JSON parameter accommodates the handlers' 100-value contact batches.
      where.push(`${col} IN (SELECT value FROM json_each(?))`);
      params.push(JSON.stringify(values));
    } else if (method === 'contains') {
      where.push(`EXISTS (SELECT 1 FROM json_each(data, '$.${field(attribute)}') WHERE value IS ?)`);
      params.push(typeof value === 'boolean' ? Number(value) : value);
    } else if (method === 'equal' || COMPARE.has(method)) {
      const operator = method === 'equal' ? 'IS' : COMPARE.get(method);
      where.push(`${col} ${operator} ?`);
      params.push(typeof value === 'boolean' ? Number(value) : value);
    } else fail(400, 'Unsupported query');
  }
  if (!order.length) order.push('created_at ASC');
  order.push('row_id ASC');
  const sorted = order.join(', ');
  const from = 'FROM openwatch_rows WHERE ' + where.join(' AND ');
  let sql = `SELECT * ${from} ORDER BY ${sorted}`;
  if (after) {
    sql = `WITH ranked AS (SELECT *, row_number() OVER (ORDER BY ${sorted}) AS pos ${from})
      SELECT * FROM ranked WHERE pos > (SELECT pos FROM ranked WHERE row_id = ?) ORDER BY pos`;
    params.push(after);
  }
  return { sql: sql + ' LIMIT ? OFFSET ?', params: [...params, limit, offset] };
}

export function createStore(db, { user, sessionHash, enqueue, salt, apiKey }) {
  if (!user?.$id || typeof sessionHash !== 'string' || !/^[a-f0-9]{64}$/.test(sessionHash)) fail(401, 'Sign in first');
  const me = id(user.$id);
  // Check the original session inside every mutation, including deferred memory jobs.
  // Deletion and a subsequent sign-in for this same user must never revive an old job.
  const active = `EXISTS (SELECT 1 FROM openwatch_sessions WHERE token_hash = ? AND user_id = ?
    AND expires_at > (julianday('now') - 2440587.5) * 86400000)`;
  async function requireActive() {
    // Only distinguish revocation from a conflict after a write matched no rows.
    if (!await db.prepare(`SELECT 1 WHERE ${active}`).bind(sessionHash, me).first()) fail(401, 'Session ended');
  }

  async function list(table, queries = [], cap) {
    const { sql, params } = select(table, me, queries, cap);
    const { results } = await db.prepare(sql).bind(...params).all();
    return results.map(mapped);
  }

  async function write(mode, table, rowId, data) {
    const { where, params } = scope(table, me, true);
    id(rowId);
    const json = payload(data);
    if (OWNED.has(table)) {
      if ((mode !== 'update' || Object.hasOwn(data, 'userId')) && data.userId !== me) fail(403, 'Invalid owner');
    } else if (Object.hasOwn(data, 'userId')) fail(400, 'Unexpected owner');
    const now = new Date().toISOString();
    // Merge individual fields atomically. json_patch would delete explicit nulls, and
    // json_extract would turn booleans into numbers. The -> operator preserves JSON types.
    const keys = Object.keys(data);
    const merge = value => keys.length
      ? `json_set(data, ${keys.map(k => `'$.${k}', ${value(k)}`).join(', ')})` : 'data';
    if (mode === 'update') {
      const row = await db.prepare(`UPDATE openwatch_rows SET data = ${merge(() => 'json(?)')}, updated_at = ?
        WHERE ${where.join(' AND ')} AND row_id = ? AND ${active} RETURNING *`)
        .bind(...keys.map(k => JSON.stringify(data[k])), now, ...params, rowId, sessionHash, me).first();
      if (!row) {
        await requireActive();
        fail(404, 'Row not found');
      }
      return mapped(row);
    }
    const conflict = mode === 'upsert'
      ? `DO UPDATE SET data = ${merge(k => `excluded.data -> '$.${k}'`)}, updated_at = excluded.updated_at
           WHERE openwatch_rows.owner_id IS excluded.owner_id`
      : 'DO NOTHING';
    const row = await db.prepare(`INSERT INTO openwatch_rows(table_id, row_id, owner_id, data, created_at, updated_at)
      SELECT ?, ?, ?, ?, ?, ? WHERE ${active} ON CONFLICT(table_id, row_id) ${conflict} RETURNING *`)
      .bind(table, rowId, data.userId ?? null, json, now, now, sessionHash, me).first();
    if (!row) {
      await requireActive();
      if (mode !== 'once') fail(409, 'Row ID unavailable');
    }
    return mapped(row);
  }

  return {
    salt, apiKey,
    user: async userId => userId === me ? user : null,
    async get(table, rowId) {
      const { where, params } = scope(table, me);
      return mapped(await db.prepare(`SELECT * FROM openwatch_rows WHERE ${where.join(' AND ')} AND row_id = ?`)
        .bind(...params, id(rowId)).first());
    },
    list: (table, queries) => list(table, queries),
    listAll: (table, queries, cap = 2000) => list(table, queries, count(cap, 2000)),
    create: (table, data, permissions, rowId = 'unique()') =>
      write('create', table, rowId === 'unique()' ? crypto.randomUUID() : rowId, data),
    createOnce: (table, rowId, data) => write('once', table, rowId, data),
    update: (table, rowId, data) => write('update', table, rowId, data),
    upsert: (table, rowId, data) => write('upsert', table, rowId, data),
    async remove(table, rowId) {
      const { where, params } = scope(table, me, true);
      const removed = await db.prepare(`DELETE FROM openwatch_rows WHERE ${where.join(' AND ')} AND row_id = ?
        AND ${active} RETURNING row_id`).bind(...params, id(rowId), sessionHash, me).first();
      if (!removed) await requireActive();
    },
    async runAsync(body) {
      if (body?.action !== 'remember' || body.userId !== me) fail(403, 'Invalid background task');
      return enqueue(body);
    },
  };
}
