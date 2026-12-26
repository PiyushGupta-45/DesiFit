import test from 'node:test';
import assert from 'node:assert/strict';
import { summarize, validSteps } from '../src/utils/steps.js';

test('rejects invalid days, counters and unbounded batches', () => {
  assert.ok(validSteps({ '2026-12-26': 5 }));
  for (const value of [null, {}, [], { '2026-02-29': 10 }, { '2026-12-26': -1 },
    { '2026-12-26': 2.4 }, { '2026-12-26': '10' }, { '$set': 5 }]) {
    assert.equal(validSteps(value), false);
  }
  assert.equal(validSteps(Object.fromEntries(Array.from({ length: 32 }, (_, i) =>
    [new Date(2026, 1, 1 + i).toISOString().slice(0, 10), 5]))), false);
});

test('yesterday and today stay separate, including the device checkpoint', () => {
  const days = summarize([
    { day: '2026-12-25', counters: { a: 6700 } },
    { day: '2026-12-26', counters: { a: 34, b: 2 } },
  ], 'a');
  assert.deepEqual(days['2026-12-25'], { total: 6700, own: 6700 });
  assert.deepEqual(days['2026-12-26'], { total: 36, own: 34 });
});
