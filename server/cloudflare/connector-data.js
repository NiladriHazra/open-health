// Only return the fields displayed by Open Health. Provider records can include GPS traces,
// account details, device identifiers, custom notes and links containing credentials.
function rows(value) {
  if (!Array.isArray(value)) throw new Error('Invalid connector data');
  return value;
}

function utc(value) {
  if (typeof value !== 'string' ||
      !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:\d{2})?$/.test(value)) return;
  const date = new Date(/(?:Z|[+-]\d{2}:\d{2})$/.test(value) ? value : value + 'Z');
  if (Number.isFinite(date.getTime())) return date.toISOString();
}

const number = n => Number.isFinite(n) && n >= 0 ? n : undefined;
const label = s => typeof s === 'string' && /^[\p{L}\p{N} _'()-]{1,80}$/u.test(s) ? s : undefined;

function strava(activity) {
  const startTime = utc(activity?.start_date);
  if (!startTime || !Number.isSafeInteger(activity.id)) return;
  return {
    id: String(activity.id), startTime, activityName: label(activity.sport_type || activity.type),
    elapsed_time: number(activity.elapsed_time), distance: number(activity.distance),
    averageHeartRate: number(activity.average_heartrate), calories: number(activity.calories),
  };
}

function google(point) {
  const exercise = point?.exercise;
  const startTime = utc(exercise?.interval?.startTime ?? exercise?.interval?.start_time);
  const endTime = utc(exercise?.interval?.endTime ?? exercise?.interval?.end_time);
  if (!startTime || !endTime || endTime < startTime) return;
  const summary = exercise.metricsSummary ?? exercise.metrics_summary;
  const distance = number(summary?.distanceMillimeters ?? summary?.distance_millimeters);
  const hr = summary?.averageHeartRateBeatsPerMinute ?? summary?.average_heart_rate_beats_per_minute;
  return {
    startTime, elapsed_time: (Date.parse(endTime) - Date.parse(startTime)) / 1000,
    activityName: label(exercise.exerciseType ?? exercise.exercise_type),
    distance: distance == null ? undefined : distance / 1000,
    averageHeartRate: typeof hr === 'string' && /^\d+$/.test(hr) ? number(Number(hr)) : number(hr),
    calories: number(summary?.caloriesKcal ?? summary?.calories_kcal),
  };
}

const trends = ['none', 'unknown', 'doubleUp', 'singleUp', 'fortyFiveUp', 'flat', 'fortyFiveDown',
  'singleDown', 'doubleDown', 'notComputable', 'rateOutOfRange'];

function dexcom(record) {
  const systemTime = utc(record?.systemTime);
  if (!systemTime || !['mg/dL', 'mmol/L'].includes(record.unit) || !Number.isFinite(record.value)) return;
  const { value, unit } = record;
  // Only systemTime is UTC. A receiver's displayTime may be offsetless local wall time.
  const displayTime = utc(record.displayTime) && record.displayTime;
  const status = ['unknown', 'high', 'low', 'ok'].includes(record.status) ? record.status : undefined;
  return {
    systemTime, displayTime, value, unit,
    status: unit === 'mg/dL' && value === 39 ? 'low' : unit === 'mg/dL' && value === 401 ? 'high' : status,
    trend: trends.includes(record.trend) ? record.trend : undefined,
  };
}

function exist(metric) {
  if (!label(metric?.name) || !Array.isArray(metric.values)) return;
  return {
    name: metric.name, label: label(metric.label),
    values: metric.values.filter(v => typeof v?.date === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(v.date)
      && Number.isFinite(v.value)).map(({ date, value }) => ({ date, value })),
  };
}

export function projectRead(slug, data) {
  switch (slug) {
    case 'strava': return { activities: rows(data).map(strava).filter(Boolean) };
    case 'google_health': return { activities: rows(data.items).map(google).filter(Boolean) };
    case 'dexcom': return { records: rows(data.records).map(dexcom).filter(Boolean) };
    case 'exist': return { results: rows(data.results).map(exist).filter(Boolean) };
    case 'mindbody': return { locationCount: number(data.total_results) ?? rows(data.items).length };
    default: throw new Error('Unsupported toolkit');
  }
}
