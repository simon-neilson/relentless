// Tier 1 SVT (TEST-STRATEGY §5.5): many synthetic users each living a compressed day against the
// end-to-end stack, with Claude simulated. TEST picks the shape: load, stress, soak or failure.
// Every write is also sent twice now and then, as a flaky network would (duplicates), and at the end
// each user's marked entries are counted: each must be there exactly once.
//
//   k6 run -e TEST=load svt/k6/day.js        (svt/README.md)
//
// Never point BASE_URL at prod: the e2e profile it needs refuses to start there.

import http from 'k6/http';
import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { Counter, Rate, Trend } from 'k6/metrics';
import { BASE, GATE, call, daysAgo, foodEntry, makeUser, random, refresh, signIn, uuid } from './lib.js';

const TEST = __ENV.TEST || 'load';
const USERS = Number(__ENV.USERS || 50);
const SEED = Number(__ENV.SEED || 1);
const HISTORY_DAYS = Number(__ENV.HISTORY_DAYS || 60);
const DURATION = __ENV.DURATION || { load: '15m', soak: '2h', failure: '10m', stress: '20m' }[TEST];
// Think time between a user's actions, in seconds. Shorter makes the day denser.
const PAUSE = Number(__ENV.PAUSE || 2);

const SCENARIOS = {
  load: { executor: 'constant-vus', vus: USERS, duration: DURATION },
  soak: { executor: 'constant-vus', vus: USERS, duration: DURATION },
  failure: { executor: 'constant-vus', vus: USERS, duration: DURATION },
  stress: {
    executor: 'ramping-vus',
    startVUs: 10,
    stages: [{ duration: DURATION, target: Number(__ENV.MAX_VUS || 400) }],
  },
};

// What passes (TEST-STRATEGY §5.5). Stress has no pass mark: it stops at the ceiling and records it.
const THRESHOLDS = {
  load: {
    api_ms: ['p(95)<300'],
    coach_first_byte_ms: ['p(95)<800'],
    server_errors: ['count==0'],
    duplicate_entries: ['count==0'],
  },
  soak: { api_ms: ['p(95)<300'], server_errors: ['count==0'], duplicate_entries: ['count==0'] },
  failure: { duplicate_entries: ['count==0'], recovered: ['rate==1'] },
  stress: {
    api_ms: [{ threshold: 'p(95)<1000', abortOnFail: true, delayAbortEval: '30s' }],
    server_errors: [{ threshold: 'count<50', abortOnFail: true }],
  },
};

// Tier 2 runs from a GitHub runner far from Sydney, so times measured here include the trip; the
// workflow reads the real latency from Cloud Run instead (svt/cloudrun.py). Only errors and
// duplicates pass or fail it here.
const TIER2 = __ENV.TIER === '2';
const TIER2_THRESHOLDS = { server_errors: ['count==0'], duplicate_entries: ['count==0'] };

export const options = {
  scenarios: { day: SCENARIOS[TEST] },
  thresholds: TIER2 ? TIER2_THRESHOLDS : THRESHOLDS[TEST],
  setupTimeout: '15m',
  teardownTimeout: '10m',
  summaryTrendStats: ['avg', 'p(50)', 'p(95)', 'p(99)', 'max'],
};

const apiMs = new Trend('api_ms', true);
const coachFirstByte = new Trend('coach_first_byte_ms', true);
const serverErrors = new Counter('server_errors');
const entriesLogged = new Counter('entries_logged');
const entriesFound = new Counter('entries_found');
const duplicateEntries = new Counter('duplicate_entries');
const recovered = new Rate('recovered');

export function setup() {
  const users = [];
  for (let i = 0; i < USERS; i++) users.push(makeUser(i, SEED, HISTORY_DAYS));
  return { users, mark: `svt-${uuid().slice(0, 8)}` };
}

// Each virtual user acts as one synthetic user, signed in on a device of its own, and renews its
// tokens as the app does. More virtual users than users (stress) share users, as two devices would.
let session = null;

function token(data) {
  if (!session) {
    const user = data.users[(exec.vu.idInTest - 1) % data.users.length];
    const tokens = signIn(user.subject);
    session = { access: tokens.accessToken, refreshToken: tokens.refreshToken, at: Date.now() };
  } else if (Date.now() - session.at > 10 * 60_000) {
    const tokens = refresh(session.refreshToken);
    session = { access: tokens.accessToken, refreshToken: tokens.refreshToken, at: Date.now() };
  }
  return session.access;
}

function record(res, ai) {
  if (res.status >= 500) serverErrors.add(1, { name: res.request ? res.request.url : '' });
  if (!ai && res.status < 500) apiMs.add(res.timings.duration);
  return res;
}

function api(data, method, path, body, name, params = {}) {
  const res = call(token(data), method, path, body, { tags: { name }, ...params });
  return record(res, false);
}

/** A streamed AI call: the first byte is when the first words would show. */
function stream(data, path, body, name) {
  const res = call(token(data), 'POST', path, body, {
    tags: { name },
    headers: { Accept: 'text/event-stream' },
    timeout: '120s',
  });
  record(res, true);
  if (res.status === 200) coachFirstByte.add(res.timings.waiting);
  return res;
}

function pause() {
  sleep(PAUSE * (0.5 + Math.random()));
}

/** A write, now and then sent twice with the same key, as a retry after a lost answer would be. */
function write(data, path, body, name) {
  const key = uuid();
  const res = api(data, 'POST', path, body, name, { headers: { 'Idempotency-Key': key } });
  if (Math.random() < 0.2) api(data, 'POST', path, body, `${name} (again)`, { headers: { 'Idempotency-Key': key } });
  return res;
}

export default function (data) {
  const rng = random(SEED * 7919 + exec.vu.idInTest * 31 + exec.vu.iterationInScenario);
  const today = daysAgo(0);

  // Open the app.
  api(data, 'GET', `/api/v1/stats/days/${today}`, undefined, 'stats day');
  api(data, 'GET', `/api/v1/days/${today}`, undefined, 'day');
  api(data, 'GET', `/api/v1/goals?date=${today}`, undefined, 'goals');
  api(data, 'GET', `/api/v1/stats/days/${today}/tiles?metrics=measurement.weight&metrics=activity.steps`, undefined, 'tiles');
  pause();

  // About 8 food logs: most typed to the coach, some tapped in.
  const conversation = api(data, 'POST', '/api/v1/conversations', { task: 'assistant' }, 'start conversation');
  const conversationId = conversation.status < 300 ? conversation.json().id : null;
  for (let i = 0; i < 8; i++) {
    if (conversationId && rng.next() < 0.6) {
      stream(data, `/api/v1/conversations/${conversationId}/messages`, { text: 'Had a bowl of soup and bread', clientId: uuid() }, 'log by chat');
    } else {
      const res = write(data, '/api/v1/entries', { description: 'Tapped in', entries: [foodEntry(rng, today, `${data.mark}-${uuid().slice(0, 8)}`)] }, 'log a food');
      if (res.status >= 200 && res.status < 300) entriesLogged.add(1);
    }
    pause();
    // A device sync every couple of logs, as Health Connect's every 15 minutes would.
    if (i % 2 === 1) {
      write(data, '/api/v1/sync/health-connect', { days: [{ date: today, asOf: new Date().toISOString(), steps: 1000 * (i + 1), activeKcal: 40 * (i + 1) }] }, 'sync');
    }
  }

  // A training session of about 25 sets.
  const user = data.users[(exec.vu.idInTest - 1) % data.users.length];
  if (user.exerciseId) {
    const started = api(data, 'POST', '/api/v1/workouts', { name: 'Training', startedAt: new Date().toISOString(), exerciseIds: [user.exerciseId] }, 'start session');
    if (started.status < 300) {
      const workout = started.json();
      const exercise = (workout.exercises || [])[0];
      for (let set = 1; exercise && set <= 25; set++) {
        api(data, 'POST', `/api/v1/workouts/${workout.id}/sets`, { workoutExerciseId: exercise.id, setNo: set, reps: rng.int(5, 12), loadEntered: rng.int(10, 80) }, 'log a set');
        sleep(PAUSE / 4);
      }
      api(data, 'POST', `/api/v1/workouts/${workout.id}/finish`, {}, 'finish session');
    }
  }
  pause();

  // The day's briefing and a question to the coach.
  stream(data, '/api/v1/briefings/today', undefined, 'briefing');
  pause();
  stream(data, '/api/v1/coach/questions', { question: 'How is my week going?' }, 'question');
  pause();
}

/** Each user's marked entries, counted: every one logged must be there exactly once. */
export function teardown(data) {
  const today = daysAgo(0);
  for (const user of data.users) {
    const tokens = signIn(user.subject);
    const res = http.get(`${BASE}/api/v1/entries?from=${daysAgo(1)}&to=${today}`, {
      headers: { ...GATE, Authorization: `Bearer ${tokens.accessToken}` },
      tags: { name: 'count entries' },
    });
    recovered.add(res.status === 200);
    if (res.status !== 200) continue;
    const seen = new Map();
    for (const entry of res.json().entries || []) {
      if (entry.deleted || !String(entry.description || '').includes(data.mark)) continue;
      // Each logged food carries a mark of its own, so two with the same mark are one log saved twice.
      seen.set(entry.description, (seen.get(entry.description) || 0) + 1);
      entriesFound.add(1);
    }
    for (const count of seen.values()) if (count > 1) duplicateEntries.add(count - 1);
  }
}

export function handleSummary(data) {
  const value = (name, stat) => (data.metrics[name] ? data.metrics[name].values[stat] : null);
  const result = {
    test: TEST,
    users: USERS,
    seed: SEED,
    apiP95Ms: value('api_ms', 'p(95)'),
    coachFirstByteP95Ms: value('coach_first_byte_ms', 'p(95)'),
    requests: value('http_reqs', 'count'),
    serverErrors: value('server_errors', 'count') || 0,
    entriesLogged: value('entries_logged', 'count') || 0,
    entriesFound: value('entries_found', 'count') || 0,
    duplicateEntries: value('duplicate_entries', 'count') || 0,
    maxVus: value('vus_max', 'max'),
  };
  return {
    stdout: `\n${JSON.stringify(result, null, 2)}\n`,
    'svt-result.json': JSON.stringify(result, null, 2),
    'svt-summary.json': JSON.stringify(data, null, 2),
  };
}
