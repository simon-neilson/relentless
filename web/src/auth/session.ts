// The web session (FR-WEB-02, FR-WEB-03, SPEC §8.8).
//
// The refresh token lives only in an HttpOnly cookie this code can never read. The access token is
// held here, in memory, and never written anywhere. Tabs share one session: whichever tab renews
// does it inside a Web Lock, so two tabs never spend the same cookie at once, and it tells the
// others the new token over a BroadcastChannel. Signing out, or the idle lock, reaches every tab
// the same way.

import { CLIENT_ID } from '../lib/client-id';

export type SessionStatus = 'checking' | 'signedOut' | 'signedIn';
export type SignedOutReason = 'signedOut' | 'locked' | 'expired' | undefined;

interface State {
  status: SessionStatus;
  reason: SignedOutReason;
  /**
   * The account signed in, by id, from its access token. Signed out, the account that was, so a
   * different one signing in can start afresh (FR-WEB-03).
   */
  account?: string;
}

interface AccessToken {
  accessToken: string;
  expiresIn: number;
}

type Message =
  { type: 'token'; token: string; expiresAt: number } | { type: 'signedOut'; reason: SignedOutReason };

/** An account with no Relentless account: it has to be set up in the app first. */
export class NoAccountError extends Error {}
/** That sign-in isn't configured on the server yet (ADR 0003, D59). */
export class SignInUnavailableError extends Error {}

/** Too many demo sign-ins from this address for now. */
export class TooManyDemoSignInsError extends Error {}

/** A made-up person whose shared account anyone may open (FR-ACC-12). */
export interface DemoProfile {
  id: string;
  name: string;
  summary: string;
}

const REFRESH_MARGIN_MS = 30_000;
const AUTH = '/api/v1/auth/web';

let token: string | undefined;
let expiresAt = 0;
let state: State = { status: 'checking', reason: undefined };
let inFlight: Promise<string | undefined> | undefined;
const listeners = new Set<() => void>();
const endHooks = new Set<() => void>();

const channel: BroadcastChannel | undefined =
  typeof BroadcastChannel === 'undefined' ? undefined : new BroadcastChannel('relentless-session');

channel?.addEventListener('message', (event: MessageEvent<Message>) => {
  const message = event.data;
  if (message.type === 'token') {
    take(message.token, message.expiresAt);
  } else {
    clear(message.reason);
  }
});

function setState(next: State) {
  if (next.status === state.status && next.reason === state.reason && next.account === state.account) return;
  state = next;
  listeners.forEach((listener) => listener());
}

/**
 * The account an access token was issued to: its `sub`. The token isn't checked here (the server
 * checks it on every call); this only tells one account from another. Undefined if it can't be read.
 */
export function accountOf(accessToken: string | undefined): string | undefined {
  const payload = accessToken?.split('.')[1];
  if (!payload) return undefined;
  try {
    const json = atob(payload.replace(/-/g, '+').replace(/_/g, '/'));
    const sub = (JSON.parse(json) as { sub?: unknown }).sub;
    return typeof sub === 'string' && sub ? sub : undefined;
  } catch {
    return undefined;
  }
}

function clear(reason: SignedOutReason) {
  token = undefined;
  expiresAt = 0;
  endHooks.forEach((hook) => hook());
  setState({ status: 'signedOut', reason, account: state.account });
}

/** Takes a new token. One for a different account first ends everything the last one loaded. */
function take(next: string, nextExpiresAt: number) {
  const account = accountOf(next);
  if (state.status === 'signedIn' && state.account !== account) endHooks.forEach((hook) => hook());
  token = next;
  expiresAt = nextExpiresAt;
  setState({ status: 'signedIn', reason: undefined, account });
}

function accept(body: AccessToken, broadcast: boolean) {
  take(body.accessToken, Date.now() + body.expiresIn * 1000);
  if (broadcast)
    channel?.postMessage({ type: 'token', token: body.accessToken, expiresAt } satisfies Message);
}

function post(path: string, body?: unknown): Promise<Response> {
  return fetch(AUTH + path, {
    method: 'POST',
    credentials: 'same-origin',
    headers: {
      'X-Relentless-Client': CLIENT_ID,
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}

async function withLock<T>(work: () => Promise<T>): Promise<T> {
  if (typeof navigator !== 'undefined' && navigator.locks) {
    return navigator.locks.request('relentless-refresh', work);
  }
  return work();
}

async function renew(rejected?: string): Promise<string | undefined> {
  return withLock(async () => {
    // Another tab may have renewed while this one waited for the lock.
    if (token && token !== rejected && expiresAt - Date.now() > REFRESH_MARGIN_MS) return token;
    let response: Response;
    try {
      response = await post('/refresh');
    } catch {
      // Offline or the server is unreachable: keep what we have (FR-WEB-12).
      return token;
    }
    if (response.ok) {
      accept((await response.json()) as AccessToken, true);
      return token;
    }
    if (response.status === 401 || response.status === 403) {
      const wasSignedIn = state.status === 'signedIn';
      clear(wasSignedIn ? 'expired' : undefined);
    }
    return undefined;
  });
}

export const session = {
  subscribe(listener: () => void): () => void {
    listeners.add(listener);
    return () => listeners.delete(listener);
  },

  getState(): State {
    return state;
  },

  /** Picks up an existing session from the cookie, if there is one. */
  async restore(): Promise<void> {
    await this.refresh();
    if (state.status === 'checking') setState({ status: 'signedOut', reason: undefined });
  },

  /**
   * Renews the access token. Concurrent callers share one request. `rejected` is a token the server
   * just refused, which is renewed even if it hasn't run out.
   */
  refresh(rejected?: string): Promise<string | undefined> {
    inFlight ??= renew(rejected).finally(() => {
      inFlight = undefined;
    });
    return inFlight;
  },

  /** A current access token, renewed first if it's about to run out. */
  async accessToken(): Promise<string | undefined> {
    if (token && expiresAt - Date.now() > REFRESH_MARGIN_MS) return token;
    if (state.status !== 'signedIn') return undefined;
    return this.refresh();
  },

  async signIn(idToken: string, sharedComputer: boolean): Promise<void> {
    const timezone = Intl.DateTimeFormat().resolvedOptions().timeZone;
    const response = await post('/google', { idToken, timezone, sharedComputer });
    if (response.status === 403) throw new NoAccountError();
    if (response.status === 503) throw new SignInUnavailableError();
    if (!response.ok) throw new Error(`Sign-in failed (${response.status})`);
    accept((await response.json()) as AccessToken, true);
  },

  /** Hands in the ticket that came back from a Microsoft or Apple sign-in (D59). */
  async signInWithTicket(ticket: string, verifier: string, sharedComputer: boolean): Promise<void> {
    const timezone = Intl.DateTimeFormat().resolvedOptions().timeZone;
    const response = await post('/browser', { ticket, verifier, timezone, sharedComputer });
    if (response.status === 403) throw new NoAccountError();
    if (response.status === 503) throw new SignInUnavailableError();
    if (!response.ok) throw new Error(`Sign-in failed (${response.status})`);
    accept((await response.json()) as AccessToken, true);
  },

  /** The demo profiles anyone may open (FR-ACC-12); none when the server offers no demos. */
  async demoProfiles(): Promise<DemoProfile[]> {
    const response = await fetch('/api/v1/auth/demo', { headers: { 'X-Relentless-Client': CLIENT_ID } });
    if (!response.ok) throw new Error(`Demo profiles failed (${response.status})`);
    const body = (await response.json()) as { enabled: boolean; profiles: DemoProfile[] };
    return body.enabled ? body.profiles : [];
  },

  /** Opens a demo profile's shared account, with no password (FR-ACC-12). */
  async signInToDemo(profileId: string, sharedComputer: boolean): Promise<void> {
    const timezone = Intl.DateTimeFormat().resolvedOptions().timeZone;
    const response = await post('/demo', { profileId, timezone, sharedComputer });
    if (response.status === 429) throw new TooManyDemoSignInsError();
    if (!response.ok) throw new Error(`Demo sign-in failed (${response.status})`);
    accept((await response.json()) as AccessToken, true);
  },

  /** Ends the session everywhere: this tab, other tabs and on the server. */
  async signOut(reason: SignedOutReason = 'signedOut'): Promise<void> {
    clear(reason);
    channel?.postMessage({ type: 'signedOut', reason } satisfies Message);
    try {
      await post('/logout');
    } catch {
      // The cookie expires on its own; the server ends unused sessions.
    }
  },

  /** The server refused the access token even after renewing: the session is over. */
  expired(): void {
    clear('expired');
  },
};

/** Runs `hook` whenever the session ends in this tab, for what mustn't outlive it. */
export function onSessionEnd(hook: () => void): void {
  endHooks.add(hook);
}

/** For tests only: back to a fresh page load. */
export function resetSessionForTests(): void {
  token = undefined;
  expiresAt = 0;
  inFlight = undefined;
  state = { status: 'checking', reason: undefined };
  listeners.clear();
}
