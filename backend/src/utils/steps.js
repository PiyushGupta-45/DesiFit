export function validSteps(days) {
  if (!days || typeof days !== 'object' || Array.isArray(days)) return false;
  const entries = Object.entries(days);
  return entries.length > 0 && entries.length <= 31 && entries.every(([day, value]) =>
    /^20\d\d-\d\d-\d\d$/.test(day) && Number.isFinite(Date.parse(day)) &&
    new Date(day).toISOString().slice(0, 10) === day &&
    Number.isSafeInteger(value) && value >= 0 && value <= 1000000);
}

export function summarize(rows, device) {
  return Object.fromEntries(rows.map(({ day, counters }) => [day, {
    total: Object.values(counters).reduce((a, b) => a + b, 0),
    own: counters[device] ?? 0,
  }]));
}
