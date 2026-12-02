import { useEffect, type ReactNode } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { session } from './session';
import { useSession } from './useSession';
import { useIdleLock } from './useIdleLock';
import { SignInPage } from './SignInPage';
import styles from './AuthGate.module.css';

/** The web locks after this long without input (FR-WEB-03, `web.lockAfterMinutes`). */
export const LOCK_AFTER_MINUTES = 30;

/** Shows sign-in until there's a session, and forgets everything loaded when it ends. */
export function AuthGate({ children }: { children: ReactNode }) {
  const { status, reason } = useSession();
  const queries = useQueryClient();

  useEffect(() => {
    void session.restore();
  }, []);

  useEffect(() => {
    // Nothing from a session outlives it (FR-WEB-11).
    if (status === 'signedOut') queries.clear();
  }, [status, queries]);

  if (status === 'checking') {
    return (
      <div className={styles.checking} role="status">
        <span className="visually-hidden">Loading</span>
      </div>
    );
  }
  if (status === 'signedOut') return <SignInPage reason={reason} />;
  return <Locking>{children}</Locking>;
}

function Locking({ children }: { children: ReactNode }) {
  const queries = useQueryClient();
  useIdleLock(LOCK_AFTER_MINUTES, () => queries.clear());
  return <>{children}</>;
}
