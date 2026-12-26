import test from 'node:test';
import assert from 'node:assert/strict';
import worker from './worker.mjs';
import { readFileSync } from 'node:fs';

test('all 240 daily triggers run every four minutes from 07:00 to 22:56 IST', () => {
  const config = JSON.parse(readFileSync(new URL('./wrangler.json', import.meta.url)));
  const times = [];
  for (const cron of config.triggers.crons) {
    const [minutes, hours] = cron.split(' ');
    const [start, end = start] = hours.split('-').map(Number);
    for (let hour = start; hour <= end; hour++) {
      for (const minute of minutes.split(',')) times.push(hour * 60 + Number(minute) + 330);
    }
  }
  assert.deepEqual(times, Array.from({ length: 240 }, (_, i) => 420 + i * 4));
});

test('skip night and delayed requests, report failed checks', async t => {
  const start = Date.parse('2026-12-26T07:00:00+05:30');
  const end = start + 16 * 3600000;
  let now = start;
  t.mock.method(Date, 'now', () => now);
  const run = (scheduledTime = now) => worker.scheduled({ scheduledTime, noRetry() {} });
  const request = t.mock.method(globalThis, 'fetch', async () => Response.json({ ok: true }));
  await run(start - 1);
  await run();
  now = end - 240000;
  await run();
  now = end;
  await run();
  await run(end - 240000);
  assert.equal(request.mock.callCount(), 2);
  assert.equal(request.mock.calls[0].arguments[0], 'https://desifit-86xs.onrender.com/health');
  request.mock.mockImplementation(async () => Response.json({ ok: false }));
  now = start;
  await assert.rejects(run());
});
