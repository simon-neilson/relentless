// The API client (SPEC §8.8). Types come from backend/openapi.json (`npm run gen:api`), so a change
// to the API that the web doesn't follow fails the type check.

import createClient from 'openapi-fetch';
import type { paths } from './schema';
import { session } from '../auth/session';
import { CLIENT_ID } from '../lib/client-id';

/**
 * Adds the client header and the access token, and renews the token once if the server refuses it.
 * A second refusal means the session is over, and the page shows sign-in.
 */
export async function authFetch(request: Request): Promise<Response> {
  const retry = request.clone();
  const used = await session.accessToken();
  const first = await send(request, used);
  if (first.status !== 401) return first;
  const renewed = await session.refresh(used);
  if (!renewed) return first;
  const second = await send(retry, renewed);
  if (second.status === 401) session.expired();
  return second;
}

function send(request: Request, token: string | undefined): Promise<Response> {
  const headers = new Headers(request.headers);
  headers.set('X-Relentless-Client', CLIENT_ID);
  if (token) headers.set('Authorization', `Bearer ${token}`);
  return fetch(new Request(request, { headers, credentials: 'same-origin' }));
}

export const api = createClient<paths>({ baseUrl: '', fetch: authFetch });

/** Throws when a call failed, so TanStack Query treats it as an error. */
export function data<T>(result: { data?: T; error?: unknown; response: Response }): T {
  if (result.error !== undefined || result.data === undefined) {
    throw new ApiError(result.response.status, result.error);
  }
  return result.data;
}

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly body: unknown,
  ) {
    super(`The server answered ${status}`);
  }
}
