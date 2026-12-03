// Sign-in through the browser, for Microsoft and for Apple (D58). The page makes a random verifier
// and goes to the API's start address with its SHA-256; the API sends the browser to the provider,
// then back here with a ticket in the address's fragment (which never reaches a server). The page
// hands in the ticket with the verifier, so a ticket is no use to anyone but the tab that started.
//
// Only the verifier, the shared-computer choice and the address to come back to are kept, in
// sessionStorage, for the minute the person is away at the provider. None of it is about their
// health (FR-WEB-11), and it's removed as soon as they're back.

export type BrowserProvider = 'microsoft' | 'apple';

export interface SignInProviders {
  google: boolean;
  appleInBrowser: boolean;
  microsoft: boolean;
}

/** What came back from the provider: a ticket to hand in, or why not. */
export type BrowserReturn =
  { ticket: string; verifier: string; sharedComputer: boolean } | { error: BrowserError };

export type BrowserError = 'cancelled' | 'failed' | 'too-many' | 'unavailable' | 'lost';

interface Pending {
  verifier: string;
  sharedComputer: boolean;
  returnTo: string;
}

const KEY = 'relentless-browser-sign-in';
const ERRORS: readonly BrowserError[] = ['cancelled', 'failed', 'too-many', 'unavailable'];

let arrived: BrowserReturn | undefined;

/** Which providers the server has set up; none if it can't be reached. */
export async function signInProviders(): Promise<SignInProviders> {
  try {
    const response = await fetch('/api/v1/auth/providers', { credentials: 'same-origin' });
    if (!response.ok) return { google: false, appleInBrowser: false, microsoft: false };
    const body = (await response.json()) as Partial<SignInProviders>;
    return {
      google: body.google === true,
      appleInBrowser: body.appleInBrowser === true,
      microsoft: body.microsoft === true,
    };
  } catch {
    return { google: false, appleInBrowser: false, microsoft: false };
  }
}

/** Leaves for the provider. The page comes back to where it is now. */
export async function startBrowserSignIn(provider: BrowserProvider, sharedComputer: boolean): Promise<void> {
  const verifier = base64url(crypto.getRandomValues(new Uint8Array(32)));
  const challenge = base64url(
    new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier))),
  );
  const pending: Pending = {
    verifier,
    sharedComputer,
    returnTo: window.location.pathname + window.location.search,
  };
  sessionStorage.setItem(KEY, JSON.stringify(pending));
  window.location.assign(
    `/api/v1/auth/browser/${provider}/start?client=web&challenge=${encodeURIComponent(challenge)}`,
  );
}

/**
 * Picks up what the provider sent back, if this page load is the return from one. It runs before
 * the router reads the address, so the fragment is cleared and the person lands where they left.
 */
export function readBrowserReturn(): void {
  const hash = window.location.hash;
  const ticket = /^#signin-ticket=([A-Za-z0-9_-]+)$/.exec(hash)?.[1];
  const error = /^#signin-error=([a-z-]+)$/.exec(hash)?.[1];
  if (!ticket && !error) return;

  let pending: Pending | undefined;
  try {
    const stored = sessionStorage.getItem(KEY);
    sessionStorage.removeItem(KEY);
    pending = stored ? (JSON.parse(stored) as Pending) : undefined;
  } catch {
    pending = undefined;
  }
  const returnTo = pending?.returnTo?.startsWith('/') ? pending.returnTo : '/';
  window.history.replaceState(null, '', returnTo);

  if (ticket && pending?.verifier) {
    arrived = { ticket, verifier: pending.verifier, sharedComputer: pending.sharedComputer };
  } else if (ticket) {
    arrived = { error: 'lost' };
  } else {
    arrived = { error: ERRORS.includes(error as BrowserError) ? (error as BrowserError) : 'failed' };
  }
}

/** What came back, once: the sign-in gate takes it. */
export function takeBrowserReturn(): BrowserReturn | undefined {
  const value = arrived;
  arrived = undefined;
  return value;
}

/** What to tell the person when coming back didn't sign them in. */
export function browserErrorMessage(error: BrowserError): string | undefined {
  switch (error) {
    case 'cancelled':
      return undefined;
    case 'too-many':
      return 'Too many tries. Wait a few minutes, then try again.';
    case 'unavailable':
      return "That sign-in isn't set up on the server yet.";
    case 'lost':
      return 'That sign-in started in another tab or browser. Try again here.';
    case 'failed':
      return "That didn't work. Try again.";
  }
}

function base64url(bytes: Uint8Array): string {
  let text = '';
  bytes.forEach((byte) => (text += String.fromCharCode(byte)));
  return btoa(text).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
