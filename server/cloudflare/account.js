// All account changes run together. A failure must leave the session and data intact.
// A shared challenge survives if it still has members. Preserve everyone else's scores.
export async function deleteAccount(db, userId) {
  const filtered = path => `(SELECT json_group_array(value) FROM json_each(data, '$.${path}') WHERE value <> ?1)`;
  const scores = `(SELECT json_group_array(json(value)) FROM json_each(json_extract(data,'$.results'))
    WHERE json_extract(value,'$.userId') <> ?1)`;
  const statements = [
    `DELETE FROM openwatch_sessions WHERE user_id = ?1`,
    `DELETE FROM openwatch_support_reports WHERE user_id = ?1`,
    `DELETE FROM openwatch_rows WHERE owner_id = ?1
      OR (table_id = 'friendships' AND ?1 IN (json_extract(data,'$.userA'),json_extract(data,'$.userB')))
      OR (table_id = 'shares' AND ?1 IN (json_extract(data,'$.ownerId'),json_extract(data,'$.viewerId')))
      OR (table_id = 'nudges' AND ?1 IN (json_extract(data,'$.fromId'),json_extract(data,'$.toId')))`,
    `DELETE FROM openwatch_rows WHERE table_id = 'challenges' AND
      json_array_length(data,'$.memberIds')=1 AND json_extract(data,'$.memberIds[0]')=?1`,
    `UPDATE openwatch_rows SET
      updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now'),
      data = json_set(data,
        '$.creatorId', CASE WHEN json_extract(data,'$.creatorId')=?1
          THEN json_extract(${filtered('memberIds')},'$[0]') ELSE json_extract(data,'$.creatorId') END,
        '$.memberIds', json(${filtered('memberIds')}),
        '$.invitedIds', json(${filtered('invitedIds')}),
        '$.winnerIds', json(${filtered('winnerIds')}),
        '$.results', CASE WHEN json_extract(data,'$.results') IS NULL THEN NULL ELSE CAST(${scores} AS TEXT) END)
      WHERE table_id='challenges' AND (
        json_extract(data,'$.creatorId')=?1
        OR ?1 IN (SELECT value FROM json_each(data,'$.memberIds'))
        OR ?1 IN (SELECT value FROM json_each(data,'$.invitedIds'))
        OR ?1 IN (SELECT value FROM json_each(data,'$.winnerIds'))
        OR ?1 IN (SELECT json_extract(value,'$.userId') FROM json_each(json_extract(data,'$.results'))))`,
  ];
  await db.batch(statements.map(sql => db.prepare(sql).bind(userId)));
}
