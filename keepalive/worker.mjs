export default {
  async scheduled(event) {
    event.noRetry();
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
