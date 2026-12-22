import assert from 'node:assert/strict';
import { test } from 'node:test';
import { analyze } from '../src/analyze.js';
import { handle } from '../src/handler.js';
import { createAnalysisServer } from '../src/server.js';

const day = (daysAgo, over = {}) => ({
  daysAgo,
  weekday: ((7 - daysAgo) % 7 + 7) % 7 + 1,
  usedMinutes: 15,
  allowanceMinutes: 30,
  limitReached: false,
  sessions: 2,
  longestSessionMinutes: 6,
  blockedAttempts: 0,
  increaseRequests: 0,
  increasesGranted: 0,
  reductions: 0,
  ...over,
});
const payload = (days, current = 30) => ({ schemaVersion: 1, currentAllowanceMinutes: current, days });
const week = (over = {}) => [1, 2, 3, 4, 5, 6, 7].map((n) => day(n, over));

test('with too little data it says so and suggests nothing', () => {
  const result = analyze(payload([day(1)]));
  assert.equal(result.suggestion, null);
  assert.match(result.observations[0].title, /learning/);
});

test('a comfortable week earns a gradual downward suggestion', () => {
  const result = analyze(payload(week({ usedMinutes: 10 })));
  assert.equal(result.suggestion.minutes, 25, 'never more than a quarter at once');
  assert.equal(result.checkpointExtraPauseSeconds, 0);
});

test('reaching the limit most days never suggests raising it', () => {
  const result = analyze(payload(week({ usedMinutes: 30, limitReached: true })));
  assert.equal(result.suggestion, null);
  assert.ok(result.observations.some((o) => o.title === 'The limit is doing its job'));
});

test('repeated requests lengthen the pause and are reported honestly', () => {
  const days = week({ usedMinutes: 10 });
  days[0].increaseRequests = 3;
  days[0].increasesGranted = 1;
  const result = analyze(payload(days));
  assert.equal(result.checkpointExtraPauseSeconds, 30);
  assert.equal(result.suggestion, null, 'do not push for reductions while the user is struggling');
  assert.ok(result.observations.some((o) => o.title === 'You stepped back'));
});

test('suggestions are always below the current limit', () => {
  for (let current = 1; current <= 120; current += 7) {
    const result = analyze(payload(week({ usedMinutes: 1, allowanceMinutes: current }), current));
    if (result.suggestion) assert.ok(result.suggestion.minutes < current, `current ${current}`);
  }
});

test('invalid requests are rejected', async () => {
  const post = (body) => handle(new Request('https://x/v1/analyze', { method: 'POST', body }));
  assert.equal((await post('not json')).status, 400);
  assert.equal((await post('{"schemaVersion":2,"days":[]}')).status, 400);
  assert.equal((await post(JSON.stringify(payload(new Array(40).fill(day(1)))))).status, 400);
  assert.equal((await post('x'.repeat(70_000))).status, 413);
  assert.equal((await handle(new Request('https://x/v1/analyze'))).status, 405);
  assert.equal((await handle(new Request('https://x/other'))).status, 404);
});

test('the Node server answers end to end', async () => {
  const server = createAnalysisServer();
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  try {
    const base = `http://127.0.0.1:${server.address().port}`;
    const response = await fetch(`${base}/v1/analyze`, { method: 'POST', body: JSON.stringify(payload(week())) });
    assert.equal(response.status, 200);
    assert.equal((await response.json()).schemaVersion, 1);
    assert.equal((await fetch(`${base}/health`)).status, 200);
  } finally {
    server.close();
  }
});
