import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import { useNavigate } from 'react-router';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, data } from '../api/client';
import { browserErrorMessage, takeBrowserReturn } from './browser';
import { NoAccountError, SignInUnavailableError, session } from './session';
import { useSession } from './useSession';
import { useIdleLock } from './useIdleLock';
import { KeyGate } from './KeyGate';
import { SignInPage } from './SignInPage';
import styles from './AuthGate.module.css';

/** The web locks after this long without input until the setting has loaded (FR-WEB-03). */
export const LOCK_AFTER_MINUTES = 30;

/** Shows sign-in until there's a session, and forgets everything loaded when it ends. */
export function AuthGate({ children }: { children: ReactNode }) {
  const { status, reason, account } = useSession();
  const queries = useQueryClient();
  const navigate = useNavigate();
  const [arrivalError, setArrivalError] = useState<string>();
  // The account whose page this was, while it could still come back to it.
  const resumable = useRef<string | undefined>(undefined);

  useEffect(() => {
    void begin().then(setArrivalError);
  }, []);

  useEffect(() => {
    // Nothing from a session outlives it (FR-WEB-11).
    if (status === 'signedOut') queries.clear();
    // Signing out on purpose leaves the page: whoever signs in next starts at home.
    if (status === 'signedOut' && reason === 'signedOut') {
      resumable.current = undefined;
      void navigate('/', { replace: true });
    }
    if (status === 'signedIn') {
      // After the lock, or a session that ran out, the same account carries on where it was; a
      // different one starts at home, with nothing of the first one's (FR-WEB-03).
      if (resumable.current !== undefined && resumable.current !== account) {
        queries.clear();
        void navigate('/', { replace: true });
      }
      resumable.current = account;
    }
  }, [status, reason, account, queries, navigate]);

  if (status === 'checking') {
    return (
      <div className={styles.checking} role="status">
        <span className="visually-hidden">Loading</span>
      </div>
    );
  }
  if (status === 'signedOut')
    return (
      // A new error from coming back starts the page afresh, showing it.
      <SignInPage key={arrivalError ?? ''} reason={reason} arrivalError={arrivalError} />
    );
  return (
    <Locking>
      <KeyGate>{children}</KeyGate>
    </Locking>
  );
}

let beginning: Promise<string | undefined> | undefined;

/**
 * Signs in with the ticket a Microsoft or Apple sign-in brought back, if this load is that return
 * (D59), or else picks up the session from the cookie. Once per page load, as React may mount twice.
 * Resolves to what to tell the person if coming back didn't sign them in.
 */
function begin(): Promise<string | undefined> {
  beginning ??= (async () => {
    const arrived = takeBrowserReturn();
    if (arrived && 'ticket' in arrived) {
      try {
        await session.signInWithTicket(arrived.ticket, arrived.verifier, arrived.sharedComputer);
        return undefined;
      } catch (e) {
        await session.restore();
        return e instanceof NoAccountError
          ? "There's no Relentless account for that account yet. Set Relentless up in the app first, then sign in here with the same account."
          : e instanceof SignInUnavailableError
            ? "That sign-in isn't set up on the server yet."
            : "That didn't work. Check your connection and try again.";
      }
    }
    await session.restore();
    return arrived ? browserErrorMessage(arrived.error) : undefined;
  })().finally(() => {
    beginning = undefined;
  });
  return beginning;
}

function Locking({ children }: { children: ReactNode }) {
  const queries = useQueryClient();
  // The same query as Settings, so a change there applies at once.
  const settings = useQuery({
    queryKey: ['settings'],
    queryFn: async () => data(await api.GET('/api/v1/settings')),
    staleTime: 5 * 60_000,
  });
  const minutes = settings.data?.settings?.find((s) => s.key === 'web.lockAfterMinutes')?.value;
  const onLock = useCallback(() => queries.clear(), [queries]);
  useIdleLock(typeof minutes === 'number' && minutes > 0 ? minutes : LOCK_AFTER_MINUTES, onLock);
  return <>{children}</>;
}
