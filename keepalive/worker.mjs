// 07:00–23:00 IST corresponds to 01:30–17:30 UTC.
function inWindow(time) {
  const date = new Date(time);
  const minute = date.getUTCHours() * 60 + date.getUTCMinutes();
  return minute >= 90 && minute < 1050;
}

export default {
  async scheduled(event) {
    event.noRetry();
    if (!inWindow(event.scheduledTime) || !inWindow(Date.now())) return;
    const response = await fetch('https://desifit-86xs.onrender.com/health', {
      redirect: 'manual',
      signal: AbortSignal.timeout(90000),
      cf: { cacheTtl: 0 },
    });
    if (!response.ok || (await response.json()).ok !== true) {
      throw new Error(`DesiFit health check failed (HTTP ${response.status})`);
    }
  },
};
