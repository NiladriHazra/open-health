import { checkScreenshot } from './report-jpeg.js';

const day = 86_400_000;
const retention = 30 * day;
const dailyLimit = 5;
const fields = ['reportId', 'type', 'description', 'appVersion', 'screenshotJpegBase64'];
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const invalid = { status: 400, error: 'invalid_report' };
const session = `EXISTS (SELECT 1 FROM openwatch_sessions WHERE token_hash = ? AND user_id = ?
  AND expires_at > (julianday('now') - 2440587.5) * 86400000)`;

// Allow enough room for the encoded image and JSON-escaped text. Other endpoints
// keep their smaller body limits.
export const reportBodyLimit = 768 * 1024;

export async function saveReport(db, userId, sessionHash, input) {
  if (!input || typeof input !== 'object' || Array.isArray(input) ||
      Object.keys(input).some(key => !fields.includes(key))) return invalid;
  const { reportId, type, description, appVersion, screenshotJpegBase64: photo } = input;
  if (typeof reportId !== 'string' || !uuid.test(reportId) ||
      !['bug', 'template', 'feature'].includes(type) ||
      typeof description !== 'string' || !description || description.length > 2000 ||
      description !== description.trim() || /[\u0000\ud800-\udfff]/u.test(description)) return invalid;
  if (appVersion !== undefined && (typeof appVersion !== 'string' ||
      !/^[ -~]{1,64}$/.test(appVersion) || appVersion !== appVersion.trim())) return invalid;
  if (photo !== undefined) {
    const status = checkScreenshot(photo);
    if (status !== 200) return { status, error: status === 413 ? 'report_too_large' : 'invalid_screenshot' };
  }

  // Compare the reviewed values, independent of JSON field order or escaping.
  const canonical = JSON.stringify([type, description, appVersion ?? null, photo ?? null]);
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(canonical));
  const hash = Array.from(new Uint8Array(digest), b => b.toString(16).padStart(2, '0')).join('');
  const now = Date.now();
  const auth = [sessionHash, userId];
  // A D1 batch is one transaction. Re-check the original session inside it,
  // including on replays, so a slow upload cannot outlive sign-out or deletion.
  const result = await db.batch([
    db.prepare(`DELETE FROM openwatch_support_reports
      WHERE user_id = ? AND report_id = ? AND received_at <= ? AND ${session}`)
      .bind(userId, reportId, now - retention, ...auth),
    db.prepare(`INSERT INTO openwatch_support_reports
      (user_id, report_id, kind, description, app_version, screenshot_jpeg_base64, payload_hash, received_at)
      SELECT ?, ?, ?, ?, ?, ?, ?, ?
      WHERE ${session} AND (SELECT count(*) FROM openwatch_support_reports
        WHERE user_id = ? AND received_at > ?) < ?
      ON CONFLICT(user_id, report_id) DO NOTHING`)
      .bind(userId, reportId, type, description, appVersion ?? null, photo ?? null, hash, now,
        ...auth, userId, now - day, dailyLimit),
    db.prepare(`SELECT report_id, received_at, payload_hash = ? AS matches
      FROM (SELECT 1 WHERE ${session}) LEFT JOIN openwatch_support_reports
        ON user_id = ? AND report_id = ?`)
      .bind(hash, ...auth, userId, reportId),
  ]);
  if (result.length !== 3 || result.some(r => !r.success)) throw new Error('Report storage unavailable');
  const receipt = result[2].results[0];
  if (!receipt) return { status: 401, error: 'invalid_session' };
  if (receipt.report_id == null) return { status: 429, error: 'rate_limited' };
  if (receipt.matches !== 1) return { status: 409, error: 'report_id_conflict' };
  return { body: { reportId: receipt.report_id, receivedAt: new Date(receipt.received_at).toISOString(), status: 'received' } };
}

// Scheduled independently of incoming reports and of the API maintenance gate.
export async function purgeReports(db) {
  await db.prepare('DELETE FROM openwatch_support_reports WHERE received_at <= ?')
    .bind(Date.now() - retention).run();
}
