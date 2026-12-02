import { expect, test as base, type APIRequestContext, type Page } from '@playwright/test';

// Each journey signs in as an account of its own, made through the same endpoints as the phone and
// the web. The e2e profile takes `e2e|<subject>` as a Google token and hands out invites, and
// refuses to run with prod (TEST-STRATEGY §5.4).

const CLIENT = { 'X-Relentless-Client': 'web/e2e' };
const TIMEZONE = 'Australia/Melbourne';

export interface Account {
  subject: string;
  /** An access token for calling the API directly, to set up a journey. */
  accessToken: string;
}

/** Makes an account with an invite, as the phone does at first sign-in. */
export async function newAccount(request: APIRequestContext): Promise<Account> {
  const invite = await request.post('/api/v1/auth/e2e/invites');
  expect(invite.status(), 'the API should run with the e2e profile').toBe(201);
  const { code } = (await invite.json()) as { code: string };
  const subject = `journey-${crypto.randomUUID()}`;
  const created = await request.post('/api/v1/auth/google', {
    data: { idToken: `e2e|${subject}`, inviteCode: code, timezone: TIMEZONE, deviceLabel: 'Playwright' },
  });
  expect(created.ok()).toBe(true);
  const { accessToken } = (await created.json()) as { accessToken: string };
  return { subject, accessToken };
}

/** Signs the browser in, as Google's button would, and opens a page. */
export async function signIn(page: Page, account: Account, path = '/'): Promise<void> {
  const response = await page.request.post('/api/v1/auth/web/google', {
    headers: CLIENT,
    data: { idToken: `e2e|${account.subject}`, timezone: TIMEZONE, sharedComputer: false },
  });
  expect(response.ok()).toBe(true);
  await page.goto(path);
}

/** Calls the API as the account, to set up what a journey starts from. */
export async function call(
  request: APIRequestContext,
  account: Account,
  method: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE',
  path: string,
  data?: unknown,
) {
  const response = await request.fetch(path, {
    method,
    data,
    headers: { Authorization: `Bearer ${account.accessToken}`, 'Idempotency-Key': crypto.randomUUID() },
  });
  expect(response.ok(), `${method} ${path} answered ${response.status()}: ${await response.text()}`).toBe(
    true,
  );
  return response.status() === 204 ? null : ((await response.json()) as unknown);
}

/** Agrees to the terms, health data and AI processing, as the phone asks at first sign-in. */
export async function consent(request: APIRequestContext, account: Account): Promise<void> {
  // Each at its current version, which goes up when a document changes.
  const { consents } = (await call(request, account, 'GET', '/api/v1/me/consents')) as {
    consents: { kind: string; currentVersion: number }[];
  };
  await call(request, account, 'POST', '/api/v1/me/consents', {
    decisions: consents
      .filter((c) => ['TERMS', 'PRIVACY', 'HEALTH_DATA', 'AI_PROCESSING'].includes(c.kind))
      .map((c) => ({ kind: c.kind, action: 'GRANT', version: c.currentVersion })),
  });
}

/** A journey with a fresh account that has agreed to everything, and no errors on the page. */
export const test = base.extend<{ account: Account }>({
  account: async ({ request }, provide) => {
    const account = await newAccount(request);
    await consent(request, account);
    await provide(account);
  },
  page: async ({ page }, provide) => {
    const errors: string[] = [];
    page.on('pageerror', (error) => errors.push(error.message));
    await provide(page);
    expect(errors, 'the page threw').toEqual([]);
  },
});

export { expect };
