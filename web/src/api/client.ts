// The API client (SPEC §8.8). Types come from backend/openapi.json (`npm run gen:api`), so a change
// to the API that the web doesn't follow fails the type check.

import createClient from 'openapi-fetch';
import type { paths } from './schema';
import { KEY_HEADER, pageKey } from '../auth/key';
import { session } from '../auth/session';
import { CLIENT_ID } from '../lib/client-id';
import { REPORTS_PATH, reportProblem } from '../problems/reporter';

/**
 * Reads answered 404 when the person has none or the part is off, which the pages read as "none":
 * the manager profile (only managers have one), the person's Sharing (404 while sharing is off) and
 * Money's settings (404 while Money isn't offered).
 */
export const NOT_OFFERED = ['/api/v1/me/manager', '/api/v1/me/shares', '/api/v1/money/settings'];

function notOffered(request: Request, status: number): boolean {
  if (status !== 404 || request.method !== 'GET') return false;
  const path = new URL(request.url, window.location.href).pathname;
  return NOT_OFFERED.includes(path);
}

/**
 * Adds the client header, the access token and, for a Private account, this page's copy of the key
 * (FR-KEY-04). Renews the token once if the server refuses it: a second refusal means the session
 * is over, and the page shows sign-in. A 423 means the account is Private and this page can't
 * unlock it, and the page asks to be unlocked (FR-KEY-06).
 */
export async function authFetch(request: Request): Promise<Response> {
  const own = new URL(request.url, window.location.href).pathname === REPORTS_PATH;
  let response: Response;
  try {
    response = await authorised(request);
  } catch (error) {
    // No answer at all: offline, or the server couldn't be reached (FR-ADM-15).
    if (!own) reportProblem('request', { method: request.method, route: request.url, message: 'No answer' });
    throw error;
  }
  if (response.status === 423) pageKey.locked();
  // Every failed request is a problem the owner should see, except a session that ended, or a
  // 404 that means "you have none" (FR-ADM-15).
  if (
    !response.ok &&
    response.status !== 401 &&
    response.status !== 423 &&
    !notOffered(request, response.status) &&
    !own
  ) {
    reportProblem('request', { method: request.method, route: request.url, status: response.status });
  }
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

/** What a change refused because it was made from an older copy says (FR-SYNC-05). */
export const CHANGED_ELSEWHERE =
  'Changed on another device, so that change wasn’t saved. This shows what’s saved now.';

/** Whether a change was refused because what it changed moved on, on another device, first (FR-SYNC-05). */
export function changedElsewhere(error: unknown): boolean {
  return (
    error instanceof ApiError &&
    error.status === 409 &&
    (error.body as { reason?: string } | null | undefined)?.reason === 'CHANGED_ELSEWHERE'
  );
}

/** What a failed change says: that another device changed it first (FR-SYNC-05), or {@code otherwise}. */
export function failure(error: unknown, otherwise: string): string {
  return changedElsewhere(error) ? CHANGED_ELSEWHERE : otherwise;
}
