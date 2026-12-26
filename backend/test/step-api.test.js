import test from 'node:test';
import assert from 'node:assert/strict';
import express from 'express';
import mongoose from 'mongoose';
import jwt from 'jsonwebtoken';
import { once } from 'node:events';

test('authenticated day counters survive offline retries and out-of-order writes', async t => {
  process.env.JWT_SECRET = 'local-test-only';
  process.env.MONGODB_URI = 'mongodb://localhost/test';
  const { default: steps } = await import('../src/routes/steps.js');
  const rows = new Map();
  const collection = mongoose.model('DailySteps').collection;
  let offline = true;
  t.mock.method(collection, 'bulkWrite', async operations => {
    if (offline) throw new Error('offline');
    for (const { updateOne: { filter, update } } of operations) {
      const key = filter.userId + '/' + filter.day;
      const row = rows.get(key) ?? { day: filter.day, counters: {} };
      const [[field, n]] = Object.entries(update.$max);
      const device = field.split('.')[1];
      row.counters[device] = Math.max(row.counters[device] ?? 0, n);
      rows.set(key, row);
    }
    return { ok: 1 };
  });
  t.mock.method(collection, 'find', filter => ({
    toArray: async () => [...rows.entries()]
      .filter(([key]) => key.startsWith(filter.userId + '/')).map(([, row]) => row),
  }));
  const app = express();
  app.use(express.json(), steps);
  app.use((error, req, res, next) => res.sendStatus(503));
  const server = app.listen(0, '127.0.0.1');
  t.after(() => server.close());
  await once(server, 'listening');
  const url = 'http://127.0.0.1:' + server.address().port + '/' + 'a'.repeat(32);
  const token = () => jwt.sign({ sub: new mongoose.Types.ObjectId().toString() }, process.env.JWT_SECRET);
  const user = token();
  const send = (n, account = user) => fetch(url, {
    method: n == null ? 'GET' : 'PUT',
    headers: { Authorization: 'Bearer ' + account, 'Content-Type': 'application/json' },
    body: n == null ? undefined : JSON.stringify({ '2026-12-26': n }),
  });
  assert.equal((await fetch(url)).status, 401);
  assert.equal((await send(42)).status, 503);
  offline = false;
  for (const n of [42, 42, 25, 60]) {
    const response = await send(n);
    assert.equal(response.status, 200);
    assert.equal((await response.json()).days['2026-12-26'].total, Math.max(42, n));
  }
  assert.deepEqual((await (await send(null, token())).json()).days, {});
  assert.equal((await (await send()).json()).days['2026-12-26'].total, 60);
});
