// Shared by the SVT scripts (TEST-STRATEGY §5.5): signing in on the end-to-end stack, the seeded
// synthetic users, and the made-up history each one starts with. Nothing here is anyone's real data.

import http from 'k6/http';
import { check, fail } from 'k6';

export const BASE = __ENV.BASE_URL || 'http://localhost:8080';

// Tier 2 (staging on Cloud Run) is private: Cloud Run lets a request in only with an identity token,
// sent in its own header so the app's Authorization header stays the app's.
export const GATE = __ENV.GATE_TOKEN ? { 'X-Serverless-Authorization': `Bearer ${__ENV.GATE_TOKEN}` } : {};
const TIMEZONE = 'Australia/Melbourne';

/** A seeded random source, so every run makes the same users and the same day (mulberry32). */
export function random(seed) {
  let a = seed >>> 0;
  const next = () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
  return {
    next,
    between: (min, max) => min + next() * (max - min),
    int: (min, max) => Math.floor(min + next() * (max - min + 1)),
    pick: (items) => items[Math.floor(next() * items.length)],
  };
}

export function uuid() {
  if (globalThis.crypto && crypto.randomUUID) return crypto.randomUUID();
  const hex = '0123456789abcdef';
  let out = '';
  for (let i = 0; i < 36; i++) {
    if ([8, 13, 18, 23].includes(i)) out += '-';
    else if (i === 14) out += '4';
    else out += hex[Math.floor(Math.random() * 16)];
  }
  return out;
}

/** An ISO date, days before today. */
export function daysAgo(days) {
  const d = new Date(Date.now() - days * 86_400_000);
  return d.toISOString().slice(0, 10);
}

const json = { 'Content-Type': 'application/json', ...GATE };

/** Calls the API as a user. Writes carry an idempotency key, as the app's do. */
export function call(token, method, path, body, params = {}) {
  const headers = { ...json, Authorization: `Bearer ${token}`, ...(params.headers || {}) };
  if (method !== 'GET' && !headers['Idempotency-Key']) headers['Idempotency-Key'] = uuid();
  return http.request(method, `${BASE}${path}`, body === undefined ? null : JSON.stringify(body), {
    ...params,
    headers,
  });
}

function ok(res, what) {
  if (!check(res, { [`${what} ok`]: (r) => r.status >= 200 && r.status < 300 })) {
    fail(`${what} answered ${res.status}: ${String(res.body).slice(0, 200)}`);
  }
  return res;
}

/** Signs a synthetic user in with the e2e profile's made-up Google token. */
export function signIn(subject, inviteCode) {
  const res = http.post(
    `${BASE}/api/v1/auth/google`,
    JSON.stringify({ idToken: `e2e|${subject}`, inviteCode, timezone: TIMEZONE, deviceLabel: 'k6' }),
    { headers: json, tags: { name: 'sign in' } },
  );
  ok(res, 'sign in');
  return res.json();
}

/** Swaps a refresh token for new tokens, as the app does when its access token runs out. */
export function refresh(refreshToken) {
  const res = http.post(`${BASE}/api/v1/auth/refresh`, JSON.stringify({ refreshToken }), {
    headers: json,
    tags: { name: 'refresh' },
  });
  ok(res, 'refresh');
  return res.json();
}

const FOODS = [
  ['Porridge with fruit', 'BREAKFAST', 380, 12, 62, 8],
  ['Toast and eggs', 'BREAKFAST', 420, 22, 34, 20],
  ['Chicken salad', 'LUNCH', 450, 38, 18, 24],
  ['Rice and vegetables', 'LUNCH', 520, 14, 92, 10],
  ['Pasta with sauce', 'DINNER', 640, 22, 96, 16],
  ['Fish and potatoes', 'DINNER', 560, 36, 52, 20],
  ['Yoghurt', 'SNACK', 150, 9, 18, 4],
  ['An apple', 'SNACK', 80, 0, 20, 0],
];

/** One food entry, made up, with a mark so the test can find it again. */
export function foodEntry(rng, date, mark) {
  const [name, mealSlot, kcal, proteinG, carbsG, fatG] = rng.pick(FOODS);
  return {
    kind: 'FOOD',
    occurredOn: date,
    time: `${String(rng.int(6, 21)).padStart(2, '0')}:${String(rng.int(0, 59)).padStart(2, '0')}`,
    description: mark ? `${name} ${mark}` : name,
    food: { mealSlot, kcal, proteinG, carbsG, fatG },
  };
}

/**
 * Makes one synthetic user: an account, consents at their current versions, and weeks of made-up
 * history (weights, meals, activities, device totals) and a context section of its own. The seed
 * decides everything, so a run compares like with like.
 */
export function makeUser(index, seed, historyDays) {
  const rng = random(seed * 1000 + index);
  const invite = ok(
    http.post(`${BASE}/api/v1/auth/e2e/invites`, null, { headers: GATE, tags: { name: 'invite' } }),
    'invite',
  );
  const subject = `svt-${seed}-${index}-${uuid().slice(0, 8)}`;
  const tokens = signIn(subject, invite.json().code);
  const token = tokens.accessToken;

  const current = ok(call(token, 'GET', '/api/v1/me/consents'), 'consents').json().consents;
  ok(
    call(token, 'POST', '/api/v1/me/consents', {
      decisions: current
        .filter((c) => ['TERMS', 'PRIVACY', 'HEALTH_DATA', 'AI_PROCESSING'].includes(c.kind))
        .map((c) => ({ kind: c.kind, action: 'GRANT', version: c.currentVersion })),
    }),
    'grant consents',
  );

  // History, oldest first, in batches the API takes (100 entries a request).
  const entries = [];
  let weight = rng.between(60, 110);
  for (let day = historyDays; day >= 1; day--) {
    const date = daysAgo(day);
    weight += rng.between(-0.3, 0.25);
    if (rng.next() < 0.8) {
      entries.push({
        kind: 'MEASUREMENT',
        occurredOn: date,
        time: '07:00',
        measurement: { typeKey: 'weight', value: Math.round(weight * 10) / 10 },
      });
    }
    for (let meal = rng.int(2, 5); meal > 0; meal--) entries.push(foodEntry(rng, date));
    if (rng.next() < 0.4) {
      entries.push({
        kind: 'ACTIVITY',
        occurredOn: date,
        time: '18:00',
        description: 'Walk',
        activity: { type: 'walk', durationMin: rng.int(20, 60), activeKcal: rng.int(80, 300) },
      });
    }
  }
  for (let i = 0; i < entries.length; i += 100) {
    ok(
      call(token, 'POST', '/api/v1/entries', {
        description: 'Synthetic history',
        entries: entries.slice(i, i + 100),
      }),
      'history',
    );
  }

  const days = [];
  for (let day = historyDays; day >= 1; day--) {
    days.push({
      date: daysAgo(day),
      asOf: new Date().toISOString(),
      steps: rng.int(2000, 16000),
      activeKcal: rng.int(150, 900),
    });
  }
  ok(call(token, 'POST', '/api/v1/sync/health-connect', { days }), 'device history');

  const sections = ok(call(token, 'GET', '/api/v1/context/sections'), 'sections').json();
  const list = Array.isArray(sections) ? sections : sections.sections || [];
  if (list.length > 0) {
    const section = list[rng.int(0, list.length - 1)];
    call(token, 'PATCH', `/api/v1/context/sections/${section.id}`, {
      expectedVersion: section.version,
      bodyMd: `Made-up context for a synthetic user, number ${index}. Wants to train ${rng.int(2, 5)} times a week.`,
    });
  }

  // One exercise from the starter catalogue, for the day's training session.
  const catalog = ok(call(token, 'GET', '/api/v1/exercises/catalog'), 'catalogue').json().exercises || [];
  let exerciseId = null;
  if (catalog.length > 0) {
    const added = call(token, 'POST', `/api/v1/exercises/catalog/${catalog[rng.int(0, catalog.length - 1)].key}`);
    if (added.status >= 200 && added.status < 300) exerciseId = added.json().id;
  }

  return { subject, exerciseId };
}
