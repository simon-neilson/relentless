import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { authFetch } from './client';
import { resetSessionForTests, session } from '../auth/session';
import { resetProblemsForTests, waitingProblems } from '../problems/reporter';

const token = (accessToken: string) =>
  new Response(JSON.stringify({ accessToken, tokenType: 'Bearer', expiresIn: 900 }), { status: 200 });

describe('calling the API', () => {
  const fetchMock = vi.fn<typeof fetch>();

  beforeEach(async () => {
    resetSessionForTests();
    resetProblemsForTests();
    vi.stubGlobal('fetch', fetchMock);
    fetchMock.mockResolvedValueOnce(token('first'));
    await session.restore();
  });

  afterEach(() => {
    fetchMock.mockReset();
    vi.unstubAllGlobals();
  });

  it('sends the access token and says which client it is', async () => {
    fetchMock.mockResolvedValueOnce(new Response('{}', { status: 200 }));

    await authFetch(new Request('http://localhost/api/v1/me'));

    const sent = fetchMock.mock.calls[1]![0] as Request;
    expect(sent.headers.get('Authorization')).toBe('Bearer first');
    expect(sent.headers.get('X-Relentless-Client')).toMatch(/^web\//);
  });

  it('renews once when the token is refused, then retries', async () => {
    fetchMock
      .mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(token('second'))
      .mockResolvedValueOnce(new Response('{}', { status: 200 }));

    const response = await authFetch(new Request('http://localhost/api/v1/me'));

    expect(response.status).toBe(200);
    expect((fetchMock.mock.calls[3]![0] as Request).headers.get('Authorization')).toBe('Bearer second');
  });

  it('ends the session when the server refuses even a renewed token', async () => {
    fetchMock
      .mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(token('second'))
      .mockResolvedValueOnce(new Response(null, { status: 401 }));

    await authFetch(new Request('http://localhost/api/v1/me'));

    expect(session.getState()).toEqual({ status: 'signedOut', reason: 'expired' });
  });

  it('reports a failed request, but not a 404 that means "you have none"', async () => {
    fetchMock
      .mockResolvedValueOnce(new Response(null, { status: 404 }))
      .mockResolvedValueOnce(new Response(null, { status: 404 }))
      .mockResolvedValueOnce(new Response(null, { status: 404 }))
      .mockResolvedValueOnce(new Response(null, { status: 404 }));

    await authFetch(new Request('http://localhost/api/v1/me/manager'));
    await authFetch(new Request('http://localhost/api/v1/me/shares'));
    await authFetch(new Request('http://localhost/api/v1/money/settings'));
    await authFetch(new Request('http://localhost/api/v1/goals'));

    expect(waitingProblems().map((p) => p.route)).toEqual(['/api/v1/goals']);
  });
});
