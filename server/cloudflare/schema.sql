-- Internal storage for the Worker. Authorization remains in the authenticated handlers.
CREATE TABLE IF NOT EXISTS openwatch_rows (
  table_id TEXT NOT NULL,
  row_id TEXT NOT NULL,
  owner_id TEXT,
  data TEXT NOT NULL CHECK (json_valid(data) AND json_type(data) = 'object'),
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  PRIMARY KEY (table_id, row_id),
  CHECK (owner_id IS json_extract(data, '$.userId'))
);

CREATE INDEX IF NOT EXISTS ow_owner ON openwatch_rows(table_id, owner_id, created_at, row_id);
CREATE INDEX IF NOT EXISTS ow_created ON openwatch_rows(table_id, created_at, row_id);
CREATE UNIQUE INDEX IF NOT EXISTS ow_daily ON openwatch_rows(table_id, owner_id, json_extract(data, '$.date'))
  WHERE table_id IN ('days', 'social_days');
CREATE INDEX IF NOT EXISTS ow_conversation ON openwatch_rows(owner_id, json_extract(data, '$.conversationId'), json_extract(data, '$.createdAt'))
  WHERE table_id = 'messages';
CREATE INDEX IF NOT EXISTS ow_contact ON openwatch_rows(json_extract(data, '$.hash'))
  WHERE table_id = 'contact_hashes';
CREATE INDEX IF NOT EXISTS ow_friend_a ON openwatch_rows(json_extract(data, '$.userA'))
  WHERE table_id = 'friendships';
CREATE INDEX IF NOT EXISTS ow_friend_b ON openwatch_rows(json_extract(data, '$.userB'))
  WHERE table_id = 'friendships';
CREATE INDEX IF NOT EXISTS ow_viewer ON openwatch_rows(json_extract(data, '$.viewerId'))
  WHERE table_id = 'shares';
CREATE INDEX IF NOT EXISTS ow_sender ON openwatch_rows(json_extract(data, '$.fromId'), json_extract(data, '$.createdAt'))
  WHERE table_id = 'nudges';
CREATE INDEX IF NOT EXISTS ow_receiver ON openwatch_rows(json_extract(data, '$.toId'), json_extract(data, '$.createdAt'))
  WHERE table_id = 'nudges';

-- Shared public forecast data only. No session, account, client or precise location.
CREATE TABLE IF NOT EXISTS openwatch_weather_cache (
  cell TEXT PRIMARY KEY NOT NULL CHECK (length(cell) = 64),
  requested_at INTEGER NOT NULL,
  retry_at INTEGER NOT NULL,
  expires_at INTEGER NOT NULL DEFAULT 0,
  backoff_until INTEGER NOT NULL DEFAULT 0,
  last_modified TEXT,
  forecast TEXT CHECK (length(forecast) <= 16384)
);
CREATE INDEX IF NOT EXISTS ow_weather_requests ON openwatch_weather_cache(requested_at);
CREATE INDEX IF NOT EXISTS ow_weather_backoff ON openwatch_weather_cache(backoff_until) WHERE backoff_until > 0;

-- Sessions are private Worker state, never exposed by the row API.
CREATE TABLE IF NOT EXISTS openwatch_sessions (
  token_hash TEXT PRIMARY KEY NOT NULL CHECK (length(token_hash) = 64),
  user_id TEXT NOT NULL,
  email TEXT NOT NULL,
  name TEXT NOT NULL,
  expires_at INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS ow_session_expiry ON openwatch_sessions(expires_at);

-- Private intake only. Keep reports outside the generic row APIs and social/AI context.
CREATE TABLE IF NOT EXISTS openwatch_support_reports (
  user_id TEXT NOT NULL,
  report_id TEXT NOT NULL CHECK (length(report_id) = 36),
  kind TEXT NOT NULL CHECK (kind IN ('bug', 'template', 'feature')),
  description TEXT NOT NULL CHECK (length(description) BETWEEN 1 AND 2000),
  app_version TEXT CHECK (length(app_version) BETWEEN 1 AND 64),
  screenshot_jpeg_base64 TEXT CHECK (length(screenshot_jpeg_base64) BETWEEN 1 AND 699052),
  payload_hash TEXT NOT NULL CHECK (length(payload_hash) = 64),
  received_at INTEGER NOT NULL,
  PRIMARY KEY (user_id, report_id)
);
CREATE INDEX IF NOT EXISTS ow_report_expiry ON openwatch_support_reports(received_at);
CREATE INDEX IF NOT EXISTS ow_report_quota ON openwatch_support_reports(user_id, received_at);
