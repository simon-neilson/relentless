import { useEffect, useRef, useState } from 'react';
import { googleClientId, renderGoogleButton } from './google';
import { signInProviders, startBrowserSignIn, type BrowserProvider, type SignInProviders } from './browser';
import { NoAccountError, SignInUnavailableError, session, type SignedOutReason } from './session';
import { AppleLogo, MicrosoftLogo } from './ProviderLogos';
import { Button } from '../ui/Button';
import { Wordmark } from '../ui/Wordmark';
import { DemoChooser } from './DemoChooser';
import styles from './SignInPage.module.css';

const HEADINGS: Record<NonNullable<SignedOutReason> | 'none', { title: string; line: string }> = {
  none: { title: 'Your coach, at your desk', line: 'Sign in with the account you use in the app.' },
  signedOut: { title: 'Signed out', line: 'Sign in again with the account you use in the app.' },
  locked: {
    title: 'Locked after 30 minutes away',
    line: 'Continue with the same account to carry on where you were.',
  },
  expired: { title: 'Your session ended', line: 'Sign in again to carry on.' },
};

/**
 * Sign-in and the idle lock's screen (FR-WEB-02, FR-WEB-03, WEB.md §7): Google's own button, and
 * Microsoft and Apple through the browser once the server has them set up (D59).
 */
export function SignInPage({
  reason,
  arrivalError,
}: {
  reason: SignedOutReason;
  /** Why coming back from Microsoft or Apple didn't sign the person in. */
  arrivalError?: string;
}) {
  const button = useRef<HTMLDivElement>(null);
  const [shared, setShared] = useState(false);
  const sharedRef = useRef(shared);
  const [error, setError] = useState<string | undefined>(arrivalError);
  const [busy, setBusy] = useState(false);
  const [providers, setProviders] = useState<SignInProviders>();
  const clientId = googleClientId();
  const heading = HEADINGS[reason ?? 'none'];

  useEffect(() => {
    sharedRef.current = shared;
  }, [shared]);

  useEffect(() => {
    let live = true;
    void signInProviders().then((found) => live && setProviders(found));
    return () => {
      live = false;
    };
  }, []);

  useEffect(() => {
    if (!clientId || !button.current) return;
    renderGoogleButton(button.current, clientId, async (idToken) => {
      setBusy(true);
      setError(undefined);
      try {
        await session.signIn(idToken, sharedRef.current);
      } catch (e) {
        setError(
          e instanceof NoAccountError
            ? "There's no Relentless account for that Google account yet. Set Relentless up in the app first, then sign in here with the same account."
            : e instanceof SignInUnavailableError
              ? "Google sign-in isn't set up on the server yet."
              : "That didn't work. Check your connection and try again.",
        );
      } finally {
        setBusy(false);
      }
    }).catch(() => setError("Google's sign-in couldn't load. Check your connection, then reload the page."));
  }, [clientId]);

  async function viaBrowser(provider: BrowserProvider) {
    setBusy(true);
    setError(undefined);
    try {
      await startBrowserSignIn(provider, shared);
    } catch {
      setBusy(false);
      setError("That sign-in couldn't start. Check your browser allows this site's storage, then try again.");
    }
  }

  const microsoft = providers?.microsoft === true;
  const apple = providers?.appleInBrowser === true;
  const nothing = providers !== undefined && !clientId && !microsoft && !apple;

  return (
    <main className={styles.page}>
      {reason === undefined && <WhatItIs />}
      <div className={styles.panel}>
        <Wordmark size={22} />
        <h1 className={styles.title}>{heading.title}</h1>
        <p className="muted">{heading.line}</p>
        {clientId && <div className={styles.button} ref={button} aria-busy={busy} />}
        {microsoft && (
          <Button
            className={styles.provider}
            icon={<MicrosoftLogo />}
            disabled={busy}
            onClick={() => void viaBrowser('microsoft')}
          >
            Continue with Microsoft
          </Button>
        )}
        {apple && (
          <Button
            className={styles.provider}
            icon={<AppleLogo />}
            disabled={busy}
            onClick={() => void viaBrowser('apple')}
          >
            Continue with Apple
          </Button>
        )}
        {nothing && (
          <p className={styles.error} role="alert">
            Sign-in isn&apos;t set up for this build.
          </p>
        )}
        <label className={styles.shared}>
          <input type="checkbox" checked={shared} onChange={(e) => setShared(e.target.checked)} />
          <span>
            This is a shared computer
            <span className={`${styles.sharedLine} muted`}>
              You&apos;ll be signed out when the browser closes.
            </span>
          </span>
        </label>
        {error && (
          <p className={styles.error} role="alert">
            {error}
          </p>
        )}
        <DemoChooser sharedComputer={shared} initiallyOpen={isDemoLink()} />
        <p className={`${styles.footer} muted`}>
          New to Relentless? Set it up in the app first: logging, your watch and the gym happen on your phone.
        </p>
      </div>
    </main>
  );
}

/** What Relentless is, beside sign-in on wide windows, and never on the lock's screen (FR-WEB-02, D81). */
function WhatItIs() {
  return (
    <section className={styles.promise} aria-labelledby="promise-title">
      <h2 id="promise-title" className={styles.promiseTitle}>
        Make your data mean something.
      </h2>
      <p className="muted">
        Tell it what you want. Every day it shows whether you&apos;re getting there, from the data you already
        collect.
      </p>
      <ul className={styles.points}>
        {POINTS.map(([title, line]) => (
          <li key={title}>
            <strong>{title}</strong>
            <span className="muted">{line}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

const POINTS: readonly (readonly [string, string])[] = [
  ['Goals at the centre', "Each one starts from your own numbers and shows how it's going."],
  ['Your devices do the rest', 'Steps, workouts, sleep and weigh-ins, from your watch, phone or scale.'],
  [
    'Every set and every meal, if you want',
    'Plan, review and change your training and food on a big screen.',
  ],
  ['A coach that knows your numbers', 'Plans, a morning briefing and a recap of your week.'],
];

/** The demo link, `/demo`, opens the chooser straight away. */
function isDemoLink(): boolean {
  return typeof window !== 'undefined' && window.location.pathname.replace(/\/+$/, '') === '/demo';
}
