import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { NoAccountError, resetSessionForTests, session } from './session';

function json(status: number, body?: unknown): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('the web session', () => {
  const fetchMock = vi.fn<typeof fetch>();

  beforeEach(() => {
    resetSessionForTests();
    vi.stubGlobal('fetch', fetchMock);
  });

  afterEach(() => {
    fetchMock.mockReset();
    vi.unstubAllGlobals();
  });

  it('picks up an existing session from the cookie', async () => {
    fetchMock.mockResolvedValueOnce(json(200, { accessToken: 'a1', tokenType: 'Bearer', expiresIn: 900 }));

    await session.restore();

    expect(session.getState().status).toBe('signedIn');
    expect(await session.accessToken()).toBe('a1');
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe('/api/v1/auth/web/refresh');
    expect(new Headers(init?.headers).get('X-Relentless-Client')).toMatch(/^web\//);
  });

  it('shows sign-in when there is no session', async () => {
    fetchMock.mockResolvedValueOnce(json(401));

    await session.restore();

    expect(session.getState()).toEqual({ status: 'signedOut', reason: undefined });
  });

  it('never sends the refresh token itself: the body of a refresh is empty', async () => {
    fetchMock.mockResolvedValueOnce(json(200, { accessToken: 'a1', tokenType: 'Bearer', expiresIn: 900 }));

    await session.restore();

    expect(fetchMock.mock.calls[0]![1]?.body).toBeUndefined();
  });

  it('shares one renewal between callers', async () => {
    fetchMock.mockResolvedValue(json(200, { accessToken: 'a2', tokenType: 'Bearer', expiresIn: 900 }));

    await Promise.all([session.refresh(), session.refresh(), session.refresh()]);

    expect(fetchMock).toHaveBeenCalledTimes(1);
  });

  it('tells someone with no account to start in the app', async () => {
    fetchMock.mockResolvedValueOnce(json(403));

    await expect(session.signIn('google-id-token', false)).rejects.toBeInstanceOf(NoAccountError);
  });

  it('sends the shared-computer choice and the time zone when signing in', async () => {
    fetchMock.mockResolvedValueOnce(json(200, { accessToken: 'a3', tokenType: 'Bearer', expiresIn: 900 }));

    await session.signIn('google-id-token', true);

    const body = JSON.parse(fetchMock.mock.calls[0]![1]!.body as string) as Record<string, unknown>;
    expect(body).toMatchObject({ idToken: 'google-id-token', sharedComputer: true });
    expect(typeof body.timezone).toBe('string');
    expect(session.getState().status).toBe('signedIn');
  });

  it('signing out forgets the token and ends the session on the server', async () => {
    fetchMock.mockResolvedValueOnce(json(200, { accessToken: 'a4', tokenType: 'Bearer', expiresIn: 900 }));
    await session.restore();
    fetchMock.mockResolvedValueOnce(json(204));

    await session.signOut('locked');

    expect(session.getState()).toEqual({ status: 'signedOut', reason: 'locked' });
    expect(fetchMock.mock.calls[1]![0]).toBe('/api/v1/auth/web/logout');
    expect(await session.accessToken()).toBeUndefined();
  });
});
