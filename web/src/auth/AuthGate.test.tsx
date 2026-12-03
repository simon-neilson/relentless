import { act, render, renderHook, screen } from '@testing-library/react';
import { QueryClientProvider } from '@tanstack/react-query';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { fakeApi, json, signedInApi, testClient, type FakeApi } from '../test/fakeApi';
import { AuthGate } from './AuthGate';
import { readBrowserReturn } from './browser';
import { session } from './session';
import { useIdleLock } from './useIdleLock';

// Signing in, staying signed in, and the idle lock (FR-WEB-02, FR-WEB-03, FR-WEB-11).
let server: FakeApi;

afterEach(() => {
  vi.useRealTimers();
  server.restore();
});

function gate(client = testClient()) {
  render(
    <QueryClientProvider client={client}>
      <AuthGate>
        <p>The app</p>
      </AuthGate>
    </QueryClientProvider>,
  );
  return client;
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
