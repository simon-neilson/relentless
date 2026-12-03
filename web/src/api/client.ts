// The API client (SPEC §8.8). Types come from backend/openapi.json (`npm run gen:api`), so a change
// to the API that the web doesn't follow fails the type check.

import createClient from 'openapi-fetch';
import type { paths } from './schema';
import { KEY_HEADER, pageKey } from '../auth/key';
import { session } from '../auth/session';
import { CLIENT_ID } from '../lib/client-id';

/**
 * Adds the client header, the access token and, for a Private account, this page's copy of the key
 * (FR-KEY-04). Renews the token once if the server refuses it: a second refusal means the session
 * is over, and the page shows sign-in. A 423 means the account is Private and this page can't
 * unlock it, and the page asks to be unlocked (FR-KEY-06).
 */
export async function authFetch(request: Request): Promise<Response> {
  const response = await authorised(request);
  if (response.status === 423) pageKey.locked();
  return response;
}

async function authorised(request: Request): Promise<Response> {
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
  const key = pageKey.header();
  if (token && key) headers.set(KEY_HEADER, key);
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
