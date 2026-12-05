import { act, render, renderHook, screen } from '@testing-library/react';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { fakeApi, json, signedInApi, testClient, type FakeApi } from '../test/fakeApi';
import { AuthGate } from './AuthGate';
import { readBrowserReturn } from './browser';
import { accountOf, session } from './session';
import { useIdleLock } from './useIdleLock';

// Signing in, staying signed in, and the idle lock (FR-WEB-02, FR-WEB-03, FR-WEB-11).
let server: FakeApi;

afterEach(() => {
  vi.useRealTimers();
  server.restore();
});

let router: ReturnType<typeof createMemoryRouter>;

function gate(client = testClient(), at = '/') {
  router = createMemoryRouter(
    [
      {
        path: '*',
        element: (
          <AuthGate>
            <p>The app</p>
          </AuthGate>
        ),
      },
    ],
    { initialEntries: [at] },
  );
  render(
    <QueryClientProvider client={client}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  );
  return client;
}

/** An access token shaped like the server's, for a made-up account. Only its subject is read. */
function tokenFor(account: string): string {
  const part = (json: object) => btoa(JSON.stringify(json)).replace(/=+$/, '');
  return `${part({ alg: 'none' })}.${part({ sub: account })}.sig`;
}

/** Answers sign-in and the cookie's refresh with a token for whoever `who` names at the time. */
function signsIn(who: () => string) {
  const token = () => ({ accessToken: tokenFor(who()), tokenType: 'Bearer', expiresIn: 900 });
  return {
    'POST /api/v1/auth/web/refresh': token,
    'POST /api/v1/auth/web/google': token,
    'POST /api/v1/auth/web/logout': () => json(204),
    'GET /api/v1/settings': () => ({ settings: [] }),
  };
}

describe('the sign-in gate', () => {
  it('shows the app when the cookie still holds a session', async () => {
    server = fakeApi({ 'GET /api/v1/settings': () => ({ settings: [] }) });

    gate();

    expect(await screen.findByText('The app')).toBeInTheDocument();
  });

  it('shows sign-in when there’s no session', async () => {
    server = fakeApi({ 'POST /api/v1/auth/web/refresh': () => json(401) });

    gate();

    expect(await screen.findByRole('heading', { name: 'Your coach, at your desk' })).toBeInTheDocument();
    expect(screen.queryByText('The app')).not.toBeInTheDocument();
  });

  it('forgets everything loaded when the session ends', async () => {
    server = fakeApi({ 'GET /api/v1/settings': () => ({ settings: [] }) });
    const client = gate();
    await screen.findByText('The app');
    client.setQueryData(['day', '2026-11-20'], { kcal: 1800 });

    await act(async () => session.signOut());

    expect(client.getQueryData(['day', '2026-11-20'])).toBeUndefined();
    expect(server.to('POST /api/v1/auth/web/logout')).toHaveLength(1);
  });
});

describe('coming back from Microsoft or Apple', () => {
  function arrive(hash: string, pending?: object) {
    if (pending) sessionStorage.setItem('relentless-browser-sign-in', JSON.stringify(pending));
    window.history.replaceState(null, '', `/${hash}`);
    readBrowserReturn();
  }

  it('hands in the ticket with the verifier, and lands where the person left', async () => {
    server = fakeApi({
      'POST /api/v1/auth/web/refresh': () => json(401),
      'POST /api/v1/auth/web/browser': () => ({ accessToken: 't', tokenType: 'Bearer', expiresIn: 900 }),
      'GET /api/v1/settings': () => ({ settings: [] }),
    });
    arrive('#signin-ticket=abc_DEF-123', {
      verifier: 'v'.repeat(43),
      sharedComputer: true,
      returnTo: '/trends',
    });

    gate();

    expect(await screen.findByText('The app')).toBeInTheDocument();
    expect(server.to('POST /api/v1/auth/web/browser')[0]?.body).toMatchObject({
      ticket: 'abc_DEF-123',
      verifier: 'v'.repeat(43),
      sharedComputer: true,
    });
    expect(window.location.pathname).toBe('/trends');
    expect(window.location.hash).toBe('');
    expect(sessionStorage.getItem('relentless-browser-sign-in')).toBeNull();
  });

  it('says why when the account has no Relentless account yet', async () => {
    server = fakeApi({
      'POST /api/v1/auth/web/refresh': () => json(401),
      'POST /api/v1/auth/web/browser': () => json(403),
    });
    arrive('#signin-ticket=abc', { verifier: 'v'.repeat(43), sharedComputer: false, returnTo: '/' });

    gate();

    expect(await screen.findByText(/no Relentless account for that account yet/)).toBeInTheDocument();
  });

  it('says nothing when the person cancelled, and why otherwise', async () => {
    server = fakeApi({ 'POST /api/v1/auth/web/refresh': () => json(401) });
    arrive('#signin-error=too-many');

    gate();

    expect(await screen.findByText(/Too many tries/)).toBeInTheDocument();
  });
});

describe('the idle lock', () => {
  it('locks after the set minutes without input, and signs out everywhere', async () => {
    server = await signedInApi({ 'POST /api/v1/auth/web/logout': () => json(204) });
    vi.useFakeTimers();
    const onLock = vi.fn();

    renderHook(() => useIdleLock(5, onLock));
    await act(async () => vi.advanceTimersByTime(4 * 60_000));
    expect(onLock).not.toHaveBeenCalled();
    await act(async () => vi.advanceTimersByTime(61_000));

    expect(onLock).toHaveBeenCalled();
    expect(session.getState()).toMatchObject({ status: 'signedOut', reason: 'locked' });
  });

  it('starts again with any input', async () => {
    server = await signedInApi({});
    vi.useFakeTimers();
    const onLock = vi.fn();

    renderHook(() => useIdleLock(5, onLock));
    await act(async () => vi.advanceTimersByTime(4 * 60_000));
    window.dispatchEvent(new KeyboardEvent('keydown'));
    await act(async () => vi.advanceTimersByTime(4 * 60_000));

    expect(onLock).not.toHaveBeenCalled();
    expect(session.getState().status).toBe('signedIn');
  });
});

describe('another account signing in (FR-WEB-03)', () => {
  // Made-up accounts.
  const accountA = '00000000-0000-4000-8000-00000000000a';
  const accountB = '00000000-0000-4000-8000-00000000000b';
  let who = accountA;

  /** Signed in as A, on one of A's pages, with something of A's loaded. */
  async function onAPage() {
    who = accountA;
    server = fakeApi(signsIn(() => who));
    const client = gate(testClient(), '/goals/a-goal');
    await screen.findByText('The app');
    client.setQueryData(['goal', 'a-goal'], { name: 'Made-up goal' });
    return client;
  }

  async function signInAs(account: string) {
    who = account;
    await act(async () => session.signIn('google-id-token', false));
    await screen.findByText('The app');
  }

  it('reads the account a token was issued to', () => {
    expect(accountOf(tokenFor(accountB))).toBe(accountB);
    expect(accountOf('test-token')).toBeUndefined();
    expect(accountOf('a.not json.c')).toBeUndefined();
    expect(accountOf(undefined)).toBeUndefined();
  });

  it('signing out on purpose leaves the page, so the next person starts at home', async () => {
    const client = await onAPage();

    await act(async () => session.signOut());
    expect(router.state.location.pathname).toBe('/');
    expect(client.getQueryData(['goal', 'a-goal'])).toBeUndefined();

    await signInAs(accountB);
    expect(router.state.location.pathname).toBe('/');
    expect(client.getQueryData(['goal', 'a-goal'])).toBeUndefined();
  });

  it('after the lock, the same account carries on where it was', async () => {
    await onAPage();

    await act(async () => session.signOut('locked'));
    await signInAs(accountA);

    expect(router.state.location.pathname).toBe('/goals/a-goal');
  });

  it('after the lock, a different account starts at home with nothing of the first one’s', async () => {
    const client = await onAPage();

    await act(async () => session.signOut('locked'));
    await signInAs(accountB);

    expect(router.state.location.pathname).toBe('/');
    expect(client.getQueryData(['goal', 'a-goal'])).toBeUndefined();
  });

  it('a token for another account with no sign-out between still starts afresh', async () => {
    const client = await onAPage();

    await signInAs(accountB);

    expect(session.getState()).toMatchObject({ status: 'signedIn', account: accountB });
    expect(router.state.location.pathname).toBe('/');
    expect(client.getQueryData(['goal', 'a-goal'])).toBeUndefined();
  });
});
