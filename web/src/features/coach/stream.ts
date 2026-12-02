// The coach's streamed runs (SPEC §6.6, NFR-UX-02): Server-Sent Events over a POST, so not
// EventSource. The backend sends phase, text, reset, then done or error.

import { authFetch } from '../../api/client';
import type { CoachOutput } from '../../api/types';

export type CoachEvent =
  | { type: 'phase'; phase: string }
  | { type: 'text'; delta: string }
  | { type: 'reset' }
  | { type: 'done'; output: CoachOutput }
  | { type: 'error'; code: string; message: string };

/** Why a run couldn't start: the backend's code, such as AI_CONSENT_NEEDED or BUDGET_PAUSED. */
export class CoachProblem extends Error {
  constructor(
    readonly code: string,
    readonly status: number,
    readonly detail?: string,
  ) {
    super(`The coach couldn't start: ${code}`);
  }
}

interface Options {
  query?: Record<string, string>;
  body?: unknown;
  signal?: AbortSignal;
}

/** POSTs to a coaching endpoint and yields its events as they arrive. */
export async function* coachStream(path: string, options: Options = {}) {
  yield* parseEvents(await openStream(path, options));
}

/**
 * POSTs to an endpoint that answers with Server-Sent Events, and gives the stream's text as it
 * arrives. A refusal throws a CoachProblem with the backend's code.
 */
export async function openStream(
  path: string,
  { query, body, signal }: Options = {},
): Promise<AsyncGenerator<string>> {
  const url = query ? `${path}?${new URLSearchParams(query).toString()}` : path;
  const headers: Record<string, string> = { Accept: 'text/event-stream' };
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  let response: Response;
  try {
    response = await authFetch(
      new Request(url, {
        method: 'POST',
        headers,
        body: body === undefined ? undefined : JSON.stringify(body),
        signal,
      }),
    );
  } catch (error) {
    if (signal?.aborted) return (async function* () {})();
    throw new CoachProblem('OFFLINE', 0, String(error));
  }
  if (!response.ok || !response.body) {
    let code = 'FAILED';
    let detail: string | undefined;
    try {
      const problem = (await response.json()) as { code?: string; detail?: string };
      code = problem.code ?? code;
      detail = problem.detail;
    } catch {
      // Not a problem document.
    }
    throw new CoachProblem(code, response.status, detail);
  }
  return textChunks(response.body);
}

async function* textChunks(body: ReadableStream<Uint8Array>): AsyncGenerator<string> {
  const reader = body
    .pipeThrough<string>(new TextDecoderStream() as ReadableWritablePair<string, Uint8Array>)
    .getReader();
  try {
    for (;;) {
      const { value, done } = await reader.read();
      if (done) return;
      yield value;
    }
  } finally {
    reader.releaseLock();
  }
}

/** One Server-Sent Event: its name and its data. */
export interface Frame {
  name: string | null;
  data: string;
}

/** Turns chunks of an event stream into its events, whatever they're named. */
export async function* parseFrames(chunks: AsyncIterable<string>): AsyncGenerator<Frame> {
  let buffer = '';
  let name: string | null = null;
  let data = '';
  let started = false;
  const flush = (): Frame | null => {
    const frame = started ? { name, data } : null;
    name = null;
    data = '';
    started = false;
    return frame;
  };
  for await (const chunk of chunks) {
    buffer += chunk;
    let newline: number;
    while ((newline = buffer.search(/\r?\n/)) >= 0) {
      const line = buffer.slice(0, newline);
      buffer = buffer.slice(newline + (buffer[newline] === '\r' ? 2 : 1));
      if (line === '') {
        const frame = flush();
        if (frame) yield frame;
      } else if (line.startsWith('event:')) {
        name = line.slice(6).trim();
        started = true;
      } else if (line.startsWith('data:')) {
        const value = line.slice(5);
        data += (data ? '\n' : '') + (value.startsWith(' ') ? value.slice(1) : value);
        started = true;
      }
    }
  }
  if (buffer.startsWith('data:')) {
    data += buffer.slice(5);
    started = true;
  }
  const last = flush();
  if (last) yield last;
}

/** Turns chunks of an event stream into the coach's events. Unknown events are skipped. */
export async function* parseEvents(chunks: AsyncIterable<string>): AsyncGenerator<CoachEvent> {
  for await (const frame of parseFrames(chunks)) {
    const event = frame.name === null ? null : toEvent(frame.name, frame.data);
    if (event) yield event;
  }
}

function toEvent(name: string, data: string): CoachEvent | null {
  let json: Record<string, unknown> = {};
  try {
    const parsed: unknown = data.trim() ? JSON.parse(data) : {};
    if (parsed && typeof parsed === 'object') json = parsed as Record<string, unknown>;
  } catch {
    return null;
  }
  switch (name) {
    case 'phase':
      return { type: 'phase', phase: typeof json.phase === 'string' ? json.phase : 'THINKING' };
    case 'text':
      return { type: 'text', delta: typeof json.delta === 'string' ? json.delta : '' };
    case 'reset':
      return { type: 'reset' };
    case 'done':
      return { type: 'done', output: json as unknown as CoachOutput };
    case 'error':
      return {
        type: 'error',
        code: typeof json.code === 'string' ? json.code : 'FAILED',
        message: typeof json.message === 'string' ? json.message : '',
      };
    default:
      return null;
  }
}

export function phaseInWords(phase: string | undefined): string {
  switch (phase) {
    case 'CHECKING_DATA':
      return 'Checking your data…';
    case 'REVISING':
      return 'Double-checking the figures…';
    default:
      return 'Thinking…';
  }
}
