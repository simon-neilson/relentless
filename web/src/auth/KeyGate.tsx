import { useEffect, useRef, useState, useSyncExternalStore, type ReactNode } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, data } from '../api/client';
import { Button } from '../ui/Button';
import { Wordmark } from '../ui/Wordmark';
import { approvalKeys, canBeApproved, type ApprovalKeys } from './approval';
import { pageKey } from './key';
import { askPasskey, NoPrfError, PasskeyCancelledError, passkeysWork } from './passkey';
import { session } from './session';
import styles from './KeyGate.module.css';

/** How often the page asks whether it was approved. */
export const POLL_MS = 3000;

/**
 * Covers the page while a Private account's data is locked here (FR-KEY-04, FR-KEY-06), keeping
 * whatever was open underneath, and loads it all again once unlocked.
 */
export function KeyGate({ children, pollMs = POLL_MS }: { children: ReactNode; pollMs?: number }) {
  const locked = useSyncExternalStore(pageKey.subscribe, pageKey.isLocked);
  const queries = useQueryClient();
  const wasLocked = useRef(locked);

  useEffect(() => {
    // Every screen asks again, now with the key.
    if (wasLocked.current && !locked) void queries.invalidateQueries();
    wasLocked.current = locked;
  }, [locked, queries]);

  return (
    <>
      <div className={styles.app} inert={locked} aria-hidden={locked || undefined}>
        {children}
      </div>
      {locked && <UnlockPage pollMs={pollMs} />}
    </>
  );
}

interface Pending {
  id: string;
  code: string;
  keys: ApprovalKeys;
}

type Step = 'choose' | 'waiting' | 'expired';

/** The account's passkey copies, by credential id, so the page can ask for one of them. */
function usePasskeyCopies() {
  const status = useQuery({
    queryKey: ['me', 'key'],
    queryFn: async () => data(await api.GET('/api/v1/me/key')),
  });
  return (status.data?.copies ?? []).filter(
    (copy) => copy.kind === 'PASSKEY' && copy.id && copy.credentialId,
  );
}

/**
 * The ways to unlock the web (FR-KEY-06): a passkey first, when the account has one, then approving
 * from a device that's unlocked. The recovery code isn't offered here, so it's never typed on a
 * computer that might be shared.
 */
export function UnlockPage({ pollMs = POLL_MS }: { pollMs?: number }) {
  const [step, setStep] = useState<Step>('choose');
  const [pending, setPending] = useState<Pending>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const passkeys = usePasskeyCopies();
  const offerPasskey = passkeys.length > 0 && passkeysWork();

  const unlockWithPasskey = async () => {
    setBusy(true);
    setError(undefined);
    try {
      const used = await askPasskey(passkeys.map((copy) => copy.credentialId!));
      const copy = passkeys.find((c) => c.credentialId === used.credentialId);
      if (!copy) {
        setError(
          'That passkey doesn’t hold a copy of your key. Try another, or approve from another device.',
        );
        return;
      }
      pageKey.unlock(`${copy.id}.${used.secret}`);
    } catch (e) {
      if (e instanceof PasskeyCancelledError) return;
      setError(
        e instanceof NoPrfError
          ? 'That passkey can’t unlock your data here. Approve from another device instead.'
          : 'That didn’t work. Try again, or approve from another device.',
      );
    } finally {
      setBusy(false);
    }
  };

  const start = async () => {
    setBusy(true);
    setError(undefined);
    try {
      if (!(await canBeApproved())) {
        setError('This browser can’t be approved. Try an up-to-date Chrome, Edge, Firefox or Safari.');
        return;
      }
      const keys = await approvalKeys();
      const started = data(
        await api.POST('/api/v1/me/key/approvals', {
          body: { label: 'Web browser', publicKey: keys.publicKey },
        }),
      );
      setPending({ id: started.id!, code: started.code!, keys });
      setStep('waiting');
    } catch {
      setError('That didn’t work. Check your connection and try again.');
    } finally {
      setBusy(false);
    }
  };

  useEffect(() => {
    if (step !== 'waiting' || !pending) return;
    const timer = window.setInterval(() => {
      void (async () => {
        try {
          const view = data(
            await api.GET('/api/v1/me/key/approvals/{id}', { params: { path: { id: pending.id } } }),
          );
          if (view.status === 'APPROVED' && view.sealedCopy) {
            window.clearInterval(timer);
            pageKey.unlock(await pending.keys.open(view.sealedCopy));
          } else if (view.status === 'EXPIRED') {
            window.clearInterval(timer);
            setStep('expired');
          }
        } catch {
          // Asked again at the next tick: the connection may drop for a moment.
        }
      })();
    }, pollMs);
    return () => window.clearInterval(timer);
  }, [step, pending, pollMs]);

  return (
    <main className={styles.page} aria-labelledby="unlock-title">
      <div className={styles.panel}>
        <Wordmark size={22} />
        <h1 id="unlock-title" className={styles.title}>
          Unlock your data
        </h1>
        <p className="muted">Your data is Private. This page needs to be approved before it can open it.</p>
        {step === 'choose' && (
          <div className={styles.actions}>
            {offerPasskey && (
              <Button variant="primary" disabled={busy} onClick={() => void unlockWithPasskey()}>
                Use your passkey
              </Button>
            )}
            <Button
              variant={offerPasskey ? 'secondary' : 'primary'}
              disabled={busy}
              onClick={() => void start()}
            >
              {busy && !offerPasskey ? 'Starting…' : 'Approve from another device'}
            </Button>
          </div>
        )}
        {step === 'waiting' && pending && (
          <>
            <p className={styles.code} aria-label={pending.code.split('').join(' ')}>
              {pending.code}
            </p>
            <p className="muted">
              On your phone, open Settings, then Your key, then Approve a device, and type this code.
            </p>
            <p className="caption muted" role="status">
              Waiting for approval
            </p>
            <div className={styles.actions}>
              <Button variant="ghost" onClick={() => setStep('choose')}>
                Cancel
              </Button>
            </div>
          </>
        )}
        {step === 'expired' && (
          <>
            <p className={styles.error} role="alert">
              That code expired. Codes last 10 minutes.
            </p>
            <div className={styles.actions}>
              <Button variant="primary" disabled={busy} onClick={() => void start()}>
                Get a new code
              </Button>
            </div>
          </>
        )}
        {error && (
          <p className={styles.error} role="alert">
            {error}
          </p>
        )}
        <div className={styles.actions}>
          <Button variant="ghost" onClick={() => void session.signOut()}>
            Sign out
          </Button>
        </div>
      </div>
    </main>
  );
}
