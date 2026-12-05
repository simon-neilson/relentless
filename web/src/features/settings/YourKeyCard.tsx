import { useState, type FormEvent } from 'react';
import { FileKey, KeyRound, Monitor, Server } from 'lucide-react';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { StatusChip } from '../../ui/StatusChip';
import { PasskeyCancelledError, passkeysWork } from '../../auth/passkey';
import { ago, useProfile } from './data';
import {
  copyName,
  keyProblem,
  useAddPasskey,
  useApproveDevice,
  useGoStandard,
  useNewRecoveryCode,
  useRemoveCopy,
  useYourKey,
  type KeyCopy,
} from './yourKey';
import styles from './Settings.module.css';

const ICONS = { KMS: Server, RECOVERY: FileKey, PASSKEY: KeyRound } as const;

/**
 * Your key (SPEC §4.23, FR-KEY-02, FR-KEY-03, FR-KEY-05): who can unlock your data, every copy of
 * the key, approving a new device and a new recovery code. Shown once Private is offered, or the
 * account is Private. Going Private is done on the phone, which keeps a copy of its own.
 */
export function YourKeyCard() {
  const status = useYourKey();
  const s = status.data;
  if (!s || (!s.privateOffered && s.custody !== 'PRIVATE')) return null;
  const isPrivate = s.custody === 'PRIVATE';

  return (
    <GlassCard className={styles.card} aria-labelledby="your-key-title">
      <header className={styles.cardHead}>
        <div className={styles.grow}>
          <h2 id="your-key-title" className={styles.cardTitle}>
            Your key
          </h2>
          <p className="muted">
            {isPrivate
              ? 'Only you hold the key. Relentless can read your data only while you’re using it, and a copy of our database or backups shows nothing.'
              : 'Your data is encrypted with a key of your own. If you lose access, we can restore it.'}
          </p>
        </div>
        <StatusChip tone={isPrivate ? 'good' : 'muted'}>{isPrivate ? 'Private' : 'Standard'}</StatusChip>
      </header>
      <h3 className="label">Copies of your key</h3>
      <ul className={styles.rows}>
        {(s.copies ?? []).map((copy) => (
          <CopyRow key={copy.id} copy={copy} />
        ))}
      </ul>
      {passkeysWork() && <AddPasskey />}
      {isPrivate && <ApproveDevice />}
      <NewRecoveryCode />
      {isPrivate ? (
        <GoStandard />
      ) : (
        <p className="caption muted">
          To go Private, use Settings, then Your key, in the Relentless app on your phone.
        </p>
      )}
    </GlassCard>
  );
}

function CopyRow({ copy }: { copy: KeyCopy }) {
  const remove = useRemoveCopy();
  const [confirming, setConfirming] = useState(false);
  const Icon = ICONS[copy.kind as keyof typeof ICONS] ?? Monitor;
  const name = copyName(copy);
  const line = [
    copy.createdAt ? `Added ${ago(new Date(copy.createdAt))}` : '',
    copy.lastUsedAt ? `used ${ago(new Date(copy.lastUsedAt))}` : '',
  ]
    .filter(Boolean)
    .join(' · ');

  return (
    <li className={styles.row}>
      <Icon className={styles.deviceIcon} aria-hidden />
      <div className={styles.rowText}>
        <span className={styles.rowLabel}>{name}</span>
        {line && <span className="caption muted">{line}</span>}
        {remove.isError && <span className={styles.problem}>{keyProblem(remove.error)}</span>}
      </div>
      {copy.kind !== 'KMS' &&
        (confirming ? (
          <div className={styles.formActions} role="group" aria-label={`Remove ${name}`}>
            <Button variant="ghost" onClick={() => setConfirming(false)}>
              Keep
            </Button>
            <Button
              disabled={remove.isPending}
              onClick={() => remove.mutate(copy.id!, { onSettled: () => setConfirming(false) })}
            >
              Remove
            </Button>
          </div>
        ) : (
          <Button variant="ghost" onClick={() => setConfirming(true)} aria-label={`Remove ${name}`}>
            Remove
          </Button>
        ))}
    </li>
  );
}

function AddPasskey() {
  const add = useAddPasskey();
  const profile = useProfile();
  const account = profile.data;
  const [outcome, setOutcome] = useState<string>();

  const make = () => {
    if (!account?.id) return;
    setOutcome(undefined);
    add.mutate(
      { id: account.id, name: account.email ?? account.preferredName ?? 'Relentless' },
      {
        onSuccess: () => setOutcome('Added. Your passkey can now unlock your data.'),
        onError: (error) =>
          setOutcome(error instanceof PasskeyCancelledError ? undefined : keyProblem(error)),
      },
    );
  };

  return (
    <div>
      <h3 className="label">Passkey</h3>
      <p className="caption muted">
        A passkey on this computer, your phone or a security key can unlock your data, with no code to type.
      </p>
      <div className={styles.formActions}>
        <Button disabled={!account?.id || add.isPending} onClick={make}>
          Add a passkey
        </Button>
      </div>
      {outcome && (
        <p className="caption" role="status">
          {outcome}
        </p>
      )}
    </div>
  );
}

function ApproveDevice() {
  const approve = useApproveDevice();
  const [code, setCode] = useState('');
  const [outcome, setOutcome] = useState<string>();

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (code.length !== 6) return;
    setOutcome(undefined);
    approve.mutate(code, {
      onSuccess: (approved) => {
        setOutcome(
          approved
            ? 'Approved. The new device is unlocked.'
            : 'No device is waiting with that code. Check it and try again.',
        );
        if (approved) setCode('');
      },
      onError: (error) => setOutcome(keyProblem(error)),
    });
  };

  return (
    <form onSubmit={submit} aria-labelledby="approve-title">
      <h3 id="approve-title" className="label">
        Approve a device
      </h3>
      <p className="caption muted">Type the six digits the new phone or browser shows.</p>
      <div className={styles.formActions}>
        <input
          className={styles.input}
          aria-label="Code"
          inputMode="numeric"
          autoComplete="off"
          maxLength={6}
          value={code}
          onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))}
        />
        <Button type="submit" disabled={code.length !== 6 || approve.isPending}>
          Approve
        </Button>
      </div>
      {outcome && (
        <p className="caption" role="status">
          {outcome}
        </p>
      )}
    </form>
  );
}

function NewRecoveryCode() {
  const make = useNewRecoveryCode();
  const [confirming, setConfirming] = useState(false);
  const shown = make.data;

  if (shown) {
    return (
      <div className={styles.confirm} role="group" aria-label="Your recovery code">
        <p>Save or print your new recovery code now: it’s shown only this once.</p>
        <p className={styles.rowLabel}>
          <code>{shown}</code>
        </p>
        <div className={styles.formActions}>
          <Button onClick={() => make.reset()}>I’ve saved it</Button>
        </div>
      </div>
    );
  }
  return confirming ? (
    <div className={styles.confirm} role="group" aria-label="New recovery code">
      <p>Make a new recovery code? Your old one stops working as soon as the new one is made.</p>
      <div className={styles.formActions}>
        <Button variant="ghost" onClick={() => setConfirming(false)}>
          Cancel
        </Button>
        <Button
          disabled={make.isPending}
          onClick={() => make.mutate(undefined, { onSettled: () => setConfirming(false) })}
        >
          Make one
        </Button>
      </div>
      {make.isError && <p className={styles.problem}>{keyProblem(make.error)}</p>}
    </div>
  ) : (
    <div className={styles.formActions}>
      <Button onClick={() => setConfirming(true)}>New recovery code</Button>
    </div>
  );
}

function GoStandard() {
  const goStandard = useGoStandard();
  const [confirming, setConfirming] = useState(false);
  return confirming ? (
    <div className={styles.confirm} role="group" aria-label="Go back to Standard">
      <p>
        Go back to Standard? Your data stays encrypted with a key of your own, and Relentless keeps a copy, so
        we can restore it if you lose access.
      </p>
      <div className={styles.formActions}>
        <Button variant="ghost" onClick={() => setConfirming(false)}>
          Cancel
        </Button>
        <Button disabled={goStandard.isPending} onClick={() => goStandard.mutate()}>
          Go back to Standard
        </Button>
      </div>
      {goStandard.isError && <p className={styles.problem}>{keyProblem(goStandard.error)}</p>}
    </div>
  ) : (
    <div className={styles.formActions}>
      <Button variant="ghost" onClick={() => setConfirming(true)}>
        Go back to Standard
      </Button>
    </div>
  );
}
