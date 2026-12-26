import test from 'node:test';
import assert from 'node:assert/strict';
import worker from './worker.mjs';
import { readFileSync } from 'node:fs';

test('DesiFit health check every four minutes, including midnight', async t => {
  const config = JSON.parse(readFileSync(new URL('./wrangler.json', import.meta.url)));
  assert.deepEqual(config.triggers.crons, ['*/4 * * * *']);
  const request = t.mock.method(globalThis, 'fetch', async () => Response.json({ ok: true }));
  await worker.scheduled({ noRetry() {} });
  assert.equal(request.mock.calls[0].arguments[0], 'https://desifit-86xs.onrender.com/health');
  request.mock.mockImplementation(async () => Response.json({ ok: false }));
  await assert.rejects(worker.scheduled({ noRetry() {} }));
});
