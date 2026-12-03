import { useEffect, useRef, useState } from 'react';
import { googleClientId, renderGoogleButton } from './google';
import { NoAccountError, SignInUnavailableError, session, type SignedOutReason } from './session';
import { Wordmark } from '../ui/Wordmark';
import { DemoChooser } from './DemoChooser';
import styles from './SignInPage.module.css';

const HEADINGS: Record<NonNullable<SignedOutReason> | 'none', { title: string; line: string }> = {
  none: { title: 'Your coach, at your desk', line: 'Sign in with the Google account you use in the app.' },
  signedOut: { title: 'Signed out', line: 'Sign in again with the Google account you use in the app.' },
  locked: {
    title: 'Locked after 30 minutes away',
    line: 'Continue with the same Google account to carry on where you were.',
  },
  expired: { title: 'Your session ended', line: 'Sign in again to carry on.' },
};

/** Sign-in and the idle lock's screen (FR-WEB-02, FR-WEB-03, WEB.md §7). */
export function SignInPage({ reason }: { reason: SignedOutReason }) {
  const button = useRef<HTMLDivElement>(null);
  const [shared, setShared] = useState(false);
  const sharedRef = useRef(shared);
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);
  const clientId = googleClientId();
  const heading = HEADINGS[reason ?? 'none'];

  useEffect(() => {
    sharedRef.current = shared;
  }, [shared]);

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

  return (
    <main className={styles.page}>
      <div className={styles.panel}>
        <Wordmark size={22} />
        <h1 className={styles.title}>{heading.title}</h1>
        <p className="muted">{heading.line}</p>
        {clientId ? (
          <div className={styles.button} ref={button} aria-busy={busy} />
        ) : (
          <p className={styles.error} role="alert">
            Google sign-in isn&apos;t set up for this build.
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

/** The demo link, `/demo`, opens the chooser straight away. */
function isDemoLink(): boolean {
  return typeof window !== 'undefined' && window.location.pathname.replace(/\/+$/, '') === '/demo';
}
