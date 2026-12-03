import { useCallback, useEffect, type ReactNode } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, data } from '../api/client';
import { session } from './session';
import { useSession } from './useSession';
import { useIdleLock } from './useIdleLock';
import { KeyGate } from './KeyGate';
import { SignInPage } from './SignInPage';
import styles from './AuthGate.module.css';

/** The web locks after this long without input until the setting has loaded (FR-WEB-03). */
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
  return (
    <Locking>
      <KeyGate>{children}</KeyGate>
    </Locking>
  );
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
