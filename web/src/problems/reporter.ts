// Reports every problem the web meets to the server, so the owner sees a failure without being
// told (SPEC FR-ADM-15, D64). Reports are stripped of health data, the same problem is counted
// rather than repeated, and they go in batches. Reporting never throws, and at most 50 wait.

import type { components } from '../api/schema';
import { onSessionEnd } from '../auth/session';
import { detailText, routeText, stackText } from './problemText';

type Item = components['schemas']['ProblemReportItem'];
export type ProblemKind = Item['kind'];

export const REPORTS_PATH = '/api/v1/me/problems';
const MAX_WAITING = 50;
const EVERY_MS = 30_000;

export interface ProblemInput {
  error?: unknown;
  message?: string;
  method?: string;
  route?: string;
  status?: number;
}

type Sender = (items: Item[]) => Promise<void>;

let sender: Sender | null = null;
const waiting = new Map<string, Item>();
let sending = false;
let timer: ReturnType<typeof setInterval> | null = null;

function errorParts(error: unknown): { message: string; stack: string } {
  if (error instanceof Error) {
    return { message: `${error.name}: ${error.message}`, stack: error.stack ?? '' };
  }
  if (error === undefined || error === null) return { message: '', stack: '' };
  if (typeof error === 'string') return { message: error, stack: '' };
  return { message: typeof error, stack: '' };
}

/** Notes a problem. Safe to call anywhere: it never throws. */
export function reportProblem(kind: ProblemKind, input: ProblemInput = {}): void {
  try {
    const parts = errorParts(input.error);
    const item: Item = {
      kind,
      screen: routeText(window.location.pathname),
      method: input.method ?? null,
      route: input.route ? routeText(input.route) : null,
      status: input.status ?? null,
      message: detailText(input.message ?? parts.message),
      stack: stackText(parts.stack),
      count: 1,
    };
    const key = [
      kind,
      item.screen,
      item.method,
      item.route,
      item.status,
      item.message,
      item.stack?.split('\n')[0],
    ].join('|');
    const had = waiting.get(key);
    if (had) had.count = Math.min((had.count ?? 1) + 1, 1000);
    else if (waiting.size < MAX_WAITING) waiting.set(key, item);
  } catch {
    // Reporting never makes things worse.
  }
}

/** Sends what's waiting, if a sender is set (someone is signed in). What fails waits for next time. */
export async function flushProblems(): Promise<void> {
  if (sending || waiting.size === 0 || !sender) return;
  sending = true;
  const batch = new Map(waiting);
  waiting.clear();
  try {
    await sender([...batch.values()]);
  } catch {
    for (const [key, item] of batch) {
      if (waiting.size >= MAX_WAITING) break;
      if (!waiting.has(key)) waiting.set(key, item);
    }
  } finally {
    sending = false;
  }
}

/**
 * Starts sending through [send] every 30 seconds and when the page is hidden; null stops. Set while
 * someone is signed in.
 */
export function setProblemSender(send: Sender | null): void {
  sender = send;
  if (send && !timer) {
    timer = setInterval(() => void flushProblems(), EVERY_MS);
  } else if (!send && timer) {
    clearInterval(timer);
    timer = null;
  }
}

// Reports wait for the account they happened in: none is sent as whoever signs in next.
onSessionEnd(() => waiting.clear());

/** The problems waiting, for tests. */
export function waitingProblems(): Item[] {
  return [...waiting.values()];
}

export function resetProblemsForTests(): void {
  waiting.clear();
  setProblemSender(null);
  sending = false;
}

/** Uncaught errors and rejected promises are crashes (FR-ADM-15). */
export function watchForCrashes(): void {
  window.addEventListener('error', (event) => {
    reportProblem('crash', { error: event.error ?? event.message });
  });
  window.addEventListener('unhandledrejection', (event) => {
    reportProblem('crash', { error: event.reason });
  });
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'hidden') void flushProblems();
  });
}
