const endpoint = 'https://api.met.no/weatherapi/locationforecast/2.0/compact';
const hour = 3600000;
const day = 24 * hour;
const unavailable = { status: 503, error: 'weather_unavailable' };
const limited = { status: 429, error: 'rate_limited' };
const inRange = (n, low, high) => Number.isFinite(n) && n >= low && n <= high;
const rounded = (n, max) => inRange(n, -max, max) && n === Number(n.toFixed(1));

// Only next_1_hours symbols. MET also uses the legacy "lightssleet" and "lightssnow" spellings.
const symbolCode = /^(?:cloudy|fog|(?:light|heavy)?(?:rain|sleet|snow)(?:andthunder)?|(?:clearsky|fair|partlycloudy|(?:light|heavy)?(?:rain|sleet|snow)showers(?:andthunder)?|lights(?:sleet|snow)showersandthunder)(?:_(?:day|night|polartwilight))?)$/;

function instant(value) {
  if (typeof value !== 'string' || !/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,3})?Z$/.test(value)) return NaN;
  const ms = Date.parse(value);
  return Number.isFinite(ms) && new Date(ms).toISOString().slice(0, 19) === value.slice(0, 19) ? ms : NaN;
}

function httpDate(value) {
  const time = Date.parse(value);
  return Number.isFinite(time) && new Date(time).toUTCString() === value ? time : 0;
}

function sanitize(properties, now) {
  const updated = instant(properties?.meta?.updated_at);
  const units = properties?.meta?.units;
  const series = properties?.timeseries;
  if (!inRange(updated, now - day, now + 300000) || !Array.isArray(series) ||
      units?.air_temperature !== 'celsius' || units.wind_speed !== 'm/s') return null;
  const start = Math.floor(now / hour) * hour;
  const rows = new Map();
  for (const entry of series) {
    const time = instant(entry?.time);
    // Keep enough public hours to slide the window on subsequent cache hits.
    if (!inRange(time, start, start + 2 * day) || time % hour) continue;
    if (rows.has(time)) { rows.set(time, null); continue; }
    const details = entry?.data?.instant?.details;
    const next = entry?.data?.next_1_hours;
    const temperatureC = details?.air_temperature;
    const windMps = details?.wind_speed;
    const symbol = next?.summary?.symbol_code;
    const amount = next?.details?.precipitation_amount;
    if (!inRange(temperatureC, -100, 70) || !inRange(windMps, 0, 150) ||
        typeof symbol !== 'string' || symbol.length > 64 || !symbolCode.test(symbol)) {
      rows.set(time, null);
      continue;
    }
    rows.set(time, {
      at: new Date(time).toISOString(), temperatureC, symbol, windMps,
      precipitationMm: units.precipitation_amount === 'mm' && inRange(amount, 0, 2000) ? amount : null,
    });
  }
  const hours = [...rows.values()].filter(Boolean).sort((a, b) => a.at.localeCompare(b.at));
  return hours.length ? { updatedAt: new Date(updated).toISOString(), hours } : null;
}

function windowFor(data, expires, now) {
  const start = Math.floor(now / hour) * hour;
  if (!data || expires <= now || !inRange(instant(data.updatedAt), now - day, now + 300000)) return unavailable;
  const hours = data.hours.filter(row => inRange(instant(row.at), start, start + day));
  return hours.length ? { body: {
    source: 'MET Norway', updatedAt: data.updatedAt, expiresAt: new Date(expires).toISOString(), hours,
  } } : unavailable;
}

async function digest(cell) {
  const bytes = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(cell));
  return Array.from(new Uint8Array(bytes), n => n.toString(16).padStart(2, '0')).join('');
}

async function requestForecast(query, modified) {
  // Never forward client headers, account credentials or a caller-supplied URL.
  const headers = {
    'User-Agent': 'OpenHealth/1.0 (+https://github.com/NiladriHazra/open-health)',
    'Accept': 'application/json',
    'Accept-Encoding': 'gzip, deflate',
    'CF-Connecting-IP': '0.0.0.0',
  };
  if (modified) headers['If-Modified-Since'] = modified;
  const init = { method: 'GET', headers, redirect: 'manual', cache: 'no-store', signal: AbortSignal.timeout(6000) };
  const url = endpoint + '?' + query;
  const response = await fetch(url, init);
  if (![301, 302, 303, 307, 308].includes(response.status)) return response;
  await response.body?.cancel();
  // Permit one canonicalization redirect, never a different endpoint, cell or extra parameter.
  const target = new URL(response.headers.get('location') || '', url);
  const actual = new URLSearchParams(target.search);
  actual.sort();
  if (target.href === url || target.origin + target.pathname !== endpoint || target.username || target.password ||
      target.hash || actual.toString() !== query) return null;
  return fetch(target.href, init);
}

function cacheTimes(headers, now, retry) {
  const expires = httpDate(headers.get('expires'));
  const control = headers.get('cache-control') || '';
  const maxAge = control.match(/(?:^|,)\s*s-maxage="?(\d+)"?\s*(?:,|$)/i) ??
    control.match(/(?:^|,)\s*max-age="?(\d+)"?\s*(?:,|$)/i);
  const age = Number(headers.get('age') || 0);
  const validAge = Number.isSafeInteger(age) && age >= 0;
  const born = Math.min(httpDate(headers.get('date')) || now, validAge ? now - age * 1000 : now);
  const ageLimit = maxAge ? Math.min(born + Number(maxAge[1]) * 1000, Number.MAX_SAFE_INTEGER) : expires;
  return {
    until: !validAge || /\b(no-store|no-cache|private)\b/i.test(control) ? 0 : Math.min(expires, now + day, ageLimit),
    retryAt: Math.max(now + 3 * hour, expires, ageLimit, retry),
  };
}

function retryAfter(header, now) {
  if (!header) return 0;
  if (/^\d+$/.test(header)) return Math.min(now + Number(header) * 1000, Number.MAX_SAFE_INTEGER);
  return httpDate(header);
}

export async function purgeWeather(db) {
  const now = Date.now();
  // Never remove an active cooldown. A scheduled purge does not fetch anything.
  await db.prepare('DELETE FROM openwatch_weather_cache WHERE requested_at < ? AND retry_at <= ? AND backoff_until <= ?')
    .bind(now - day, now, now).run();
}

export async function forecast(db, input, readJson) {
  const { latitude, longitude } = input;
  if (Object.keys(input).length !== 2 || !rounded(latitude, 90) || !rounded(longitude, 180))
    return { status: 400, error: 'invalid_request' };
  const query = 'lat=' + latitude.toFixed(1) + '&lon=' + longitude.toFixed(1);
  const cell = await digest(query);
  const cached = await db.prepare('SELECT * FROM openwatch_weather_cache WHERE cell = ?').bind(cell).first();
  const now = Date.now();
  if (cached?.expires_at > now) return windowFor(JSON.parse(cached.forecast), cached.expires_at, now);
  if (cached?.retry_at > now) return unavailable;

  // Atomic D1 reservation across all regions. At most six new fetches per second
  // (each may follow one redirect), 4096 cells total, and no concurrent refresh of a cell.
  const reserved = await db.prepare('INSERT INTO openwatch_weather_cache (cell, requested_at, retry_at) ' +
    'SELECT ?, ?, ? WHERE (SELECT count(*) FROM openwatch_weather_cache WHERE requested_at > ?) < 6 ' +
    'AND NOT EXISTS (SELECT 1 FROM openwatch_weather_cache WHERE backoff_until > 0 AND backoff_until > ?) ' +
    'AND (EXISTS (SELECT 1 FROM openwatch_weather_cache WHERE cell = ?) OR (SELECT count(*) FROM openwatch_weather_cache) < 4096) ' +
    'ON CONFLICT(cell) DO UPDATE SET requested_at = excluded.requested_at, retry_at = excluded.retry_at ' +
    'WHERE openwatch_weather_cache.retry_at <= ? RETURNING last_modified, forecast')
    .bind(cell, now, now + 3 * hour, now - 1000, now, cell, now).first();
  if (!reserved) return limited;

  const previous = reserved.forecast && JSON.parse(reserved.forecast);
  const modified = previous && instant(previous.updatedAt) > now - day &&
    inRange(httpDate(reserved.last_modified), 1, now) ? reserved.last_modified : null;
  const response = await requestForecast(query, modified).catch(() => null);
  if (!response) return unavailable;
  const { status, headers } = response;
  const checked = Date.now();
  const retry = retryAfter(headers.get('retry-after'), checked);
  const backoff = status === 429 ? Math.max(checked + 60000, retry) : (status === 503 ? retry : 0);
  const { until, retryAt } = cacheTimes(headers, checked, retry);
  let data = null;
  if (until > checked && status === 304 && modified) data = previous;
  if (until > checked && status === 200) {
    const raw = await readJson(response, 512 * 1024, /^application\/(?:geo\+)?json(?:;|$)/i).catch(() => null);
    data = sanitize(raw?.properties, checked);
  }
  if (!response.bodyUsed) await response.body?.cancel();
  const freshUntil = data ? Math.min(until, instant(data.updatedAt) + day) : 0;
  const validator = headers.get('last-modified') ?? (status === 304 ? modified : null);
  const lastModified = data && inRange(httpDate(validator), 1, checked) ? validator : null;
  await db.prepare('UPDATE openwatch_weather_cache SET retry_at = ?, expires_at = ?, backoff_until = ?, ' +
    'last_modified = ?, forecast = ? WHERE cell = ? AND requested_at = ?')
    .bind(retryAt, freshUntil, backoff, lastModified, data ? JSON.stringify(data) : null, cell, now).run();
  return status === 429 ? limited : windowFor(data, freshUntil, Date.now());
}
