// A fake API for tests: answers fetch calls from a table of routes and keeps every request, so a
// test can check what the web sent. Routes are "METHOD /path", with ":name" matching one segment.
// The session's own refresh is answered too, so authFetch has a token to send.

import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { vi } from 'vitest';
import { resetSessionForTests, session } from '../auth/session';

export interface Call {
  method: string;
  path: string;
  query: URLSearchParams;
  headers: Headers;
  body: unknown;
  params: Record<string, string>;
}

/** A route's answer: a body sent as JSON with 200, or a Response for anything else. */
export type Handler = (call: Call) => unknown;

export interface FakeApi {
  calls: Call[];
  /** The calls to one route, such as "POST /api/v1/entries". */
  to(route: string): Call[];
  restore(): void;
}

export function json(status: number, body?: unknown): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

/** A request's body: JSON as an object, anything else (a file upload) as its text. */
function parsed(text: string): unknown {
  try {
    return JSON.parse(text) as unknown;
  } catch {
    return text;
  }
}

export function fakeApi(routes: Record<string, Handler>): FakeApi {
  resetSessionForTests();
  const calls: Call[] = [];
  const table = Object.entries<Handler>({
    'POST /api/v1/auth/web/refresh': () => ({
      accessToken: 'test-token',
      tokenType: 'Bearer',
      expiresIn: 900,
    }),
    ...routes,
  }).map(([route, handler]) => {
    const [method, pattern] = route.split(' ') as [string, string];
    return { route, method, segments: pattern.split('/'), handler };
  });

  const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const request =
      input instanceof Request ? input : new Request(new URL(String(input), 'http://test'), init);
    const url = new URL(request.url, 'http://test');
    const text = request.method === 'GET' || request.method === 'HEAD' ? '' : await request.text();
    const segments = url.pathname.split('/');
    for (const { method, segments: pattern, handler } of table) {
      if (method !== request.method || pattern.length !== segments.length) continue;
      const params: Record<string, string> = {};
      const matches = pattern.every((part, i) => {
        if (part.startsWith(':')) {
          params[part.slice(1)] = decodeURIComponent(segments[i]!);
          return true;
        }
        return part === segments[i];
      });
      if (!matches) continue;
      const call: Call = {
        method: request.method,
        path: url.pathname,
        query: url.searchParams,
        headers: request.headers,
        body: text ? parsed(text) : undefined,
        params,
      };
      calls.push(call);
      const answer = await handler(call);
      return answer instanceof Response ? answer : json(200, answer ?? {});
    }
    calls.push({
      method: request.method,
      path: url.pathname,
      query: url.searchParams,
      headers: request.headers,
      body: undefined,
      params: {},
    });
    return json(404, { title: `No fake for ${request.method} ${url.pathname}` });
  });
  vi.stubGlobal('fetch', fetchMock);

  return {
    calls,
    to(route: string) {
      const [method, path] = route.split(' ');
      return calls.filter((c) => c.method === method && c.path === path);
    },
    restore() {
      vi.unstubAllGlobals();
    },
  };
}

/** As fakeApi, with the session signed in, so the client sends a token as it does in the app. */
export async function signedInApi(routes: Record<string, Handler>): Promise<FakeApi> {
  const server = fakeApi(routes);
  await session.restore();
  return server;
}

/** A query client that doesn't retry, so a failure shows at once. */
export function testClient(): QueryClient {
  return new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
}

export function withClient(client: QueryClient) {
  return ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  );
}
