import { hashSessionToken } from './session.js';

// This table_id is private to this Worker, outside createStore's allowlist. A Google
// identity survives account deletion. Its random provider subject must not.
const table = 'connector_owner';
const active = `EXISTS (SELECT 1 FROM openwatch_sessions WHERE token_hash = ?
  AND user_id = ? AND expires_at > unixepoch() * 1000)`;

export async function connectorOwner(db, user, token) {
  const row = await db.prepare(`SELECT data FROM openwatch_rows
    WHERE table_id = ? AND row_id = ? AND owner_id = ? AND ${active}`)
    .bind(table, user, user, await hashSessionToken(token), user).first();
  if (!row) return null;
  const { subject, deleting } = JSON.parse(row.data);
  return deleting ? null : subject;
}

// Coordinate hosted sign-in and key creation with account deletion across Worker
// instances. A crashed operation releases its lease after the provider timeout.
// The deletion marker survives failures so a retry can finish revocation first.
export async function withConnectorOwner(db, user, token, deleting, operation) {
  const lease = crypto.randomUUID();
  const data = JSON.stringify({
    userId: user, subject: deleting ? null : crypto.randomUUID(), lease, deleting: deleting ? 1 : 0,
  });
  const row = await db.prepare(`INSERT INTO openwatch_rows(table_id, row_id, owner_id, data, created_at, updated_at)
    SELECT ?, ?, ?, json_set(?, '$.until', unixepoch() + 300), datetime('now'), datetime('now') WHERE ${active}
    ON CONFLICT(table_id, row_id) DO UPDATE SET
      data = json_set(data, '$.lease', json_extract(excluded.data,'$.lease'),
        '$.until', json_extract(excluded.data,'$.until'), '$.deleting', json_extract(excluded.data,'$.deleting')),
      updated_at = excluded.updated_at
    WHERE owner_id = excluded.owner_id AND coalesce(json_extract(data,'$.until'),0) <= unixepoch()
      AND (json_extract(excluded.data,'$.deleting') = 1 OR json_extract(data,'$.deleting') = 0)
    RETURNING data`)
    .bind(table, user, user, data, await hashSessionToken(token), user).first();
  if (!row) throw new Error('Connector change unavailable');
  let deleted = false;
  try {
    const result = await operation(JSON.parse(row.data).subject);
    deleted = deleting;
    return result;
  } finally {
    // Successful deletion removes the owner in the same D1 batch as all sessions.
    if (!deleted) await db.prepare(`UPDATE openwatch_rows SET data = json_remove(data, '$.until', '$.lease')
      WHERE table_id = ? AND row_id = ? AND owner_id = ? AND json_extract(data,'$.lease') = ?`)
      .bind(table, user, user, lease).run();
  }
}
