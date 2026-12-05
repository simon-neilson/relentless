import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Copy, Pencil, RotateCcw, Trash2 } from 'lucide-react';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';
import { Button } from '../../ui/Button';
import { ConfirmDialog } from '../../ui/ConfirmDialog';
import { GlassCard } from '../../ui/GlassCard';
import { IconButton } from '../../ui/IconButton';
import { adminKeys } from './data';
import styles from './Admin.module.css';

type DemoProfile = components['schemas']['AdminDemoProfile'];

const demoKey = [...adminKeys.all, 'demo-profiles'] as const;

/** What an admin is doing to a profile: naming a copy or a rename, or confirming a reset or delete. */
type Action =
  { kind: 'saveAs' | 'rename'; profile: DemoProfile } | { kind: 'reset' | 'delete'; profile: DemoProfile };

/**
 * The demo profiles (FR-ADM-14): the made-up people the sign-in screen offers, with Save as, Reset,
 * Delete and Rename. The console's one place that changes anything, and only demo accounts.
 */
export function DemoProfilesView() {
  const queries = useQueryClient();
  const profiles = useQuery({
    queryKey: demoKey,
    queryFn: async () => data(await api.GET('/api/v1/admin/demo-profiles')),
  });
  const [action, setAction] = useState<Action>();
  const [error, setError] = useState<string>();

  const change = useMutation({
    mutationFn: async (next: { action: Action; name?: string; summary?: string }) => {
      const id = next.action.profile.id ?? '';
      const params = { path: { id } };
      switch (next.action.kind) {
        case 'saveAs':
          return data(
            await api.POST('/api/v1/admin/demo-profiles/{id}/copy', {
              params,
              body: { name: next.name ?? '', summary: next.summary },
            }),
          );
        case 'rename':
          return data(
            await api.PATCH('/api/v1/admin/demo-profiles/{id}', {
              params,
              body: { name: next.name ?? '', summary: next.summary },
            }),
          );
        case 'reset':
          return data(await api.POST('/api/v1/admin/demo-profiles/{id}/reset', { params }));
        case 'delete': {
          const result = await api.DELETE('/api/v1/admin/demo-profiles/{id}', { params });
          if (!result.response.ok) throw new Error(`Delete failed (${result.response.status})`);
          return undefined;
        }
      }
    },
    onSuccess: () => {
      setAction(undefined);
      setError(undefined);
      void queries.invalidateQueries({ queryKey: demoKey });
    },
    onError: (e) => setError(e instanceof Error ? e.message : "That didn't work."),
  });

  const rows = profiles.data?.profiles ?? [];
  if (profiles.data && !profiles.data.enabled) {
    return (
      <GlassCard>
        <p className="muted">Demo accounts are turned off on this server.</p>
      </GlassCard>
    );
  }

  return (
    <GlassCard>
      <div className={styles.cardHead}>
        <h2>Demo accounts</h2>
        <span className={styles.sub}>
          Made-up people anyone can open from the sign-in screen. Each is one shared account.
        </span>
      </div>
      <table className={styles.table}>
        <thead>
          <tr>
            <th scope="col">Profile</th>
            <th scope="col">Kind</th>
            <th scope="col">Sources last sent</th>
            <th scope="col">Actions</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((p) => (
            <tr key={p.id}>
              <th scope="row" className={styles.demoName}>
                {p.name}
                <span className={styles.demoSummary}>{p.summary}</span>
              </th>
              <td>{p.builtIn ? 'Built in' : 'Saved'}</td>
              <td>{p.fedUntil ? new Date(p.fedUntil).toLocaleString() : 'Not opened yet'}</td>
              <td>
                <div className={styles.demoActions}>
                  <IconButton
                    label="Save as a new profile"
                    onClick={() => setAction({ kind: 'saveAs', profile: p })}
                  >
                    <Copy aria-hidden />
                  </IconButton>
                  <IconButton label="Rename" onClick={() => setAction({ kind: 'rename', profile: p })}>
                    <Pencil aria-hidden />
                  </IconButton>
                  <IconButton label="Reset" onClick={() => setAction({ kind: 'reset', profile: p })}>
                    <RotateCcw aria-hidden />
                  </IconButton>
                  <IconButton label="Delete" onClick={() => setAction({ kind: 'delete', profile: p })}>
                    <Trash2 aria-hidden />
                  </IconButton>
                </div>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {error && (
        <p className={styles.warn} role="alert">
          {error}
        </p>
      )}
      {action && (action.kind === 'saveAs' || action.kind === 'rename') && (
        <NameForm
          key={action.kind + action.profile.id}
          action={action}
          busy={change.isPending}
          onSave={(name, summary) => change.mutate({ action, name, summary })}
          onCancel={() => setAction(undefined)}
        />
      )}
      {action?.kind === 'reset' && (
        <ConfirmDialog
          title={`Reset ${action.profile.name}?`}
          confirm="Reset"
          cancel="Keep it"
          onConfirm={() => change.mutate({ action })}
          onCancel={() => setAction(undefined)}
        >
          {action.profile.builtIn
            ? 'It is built again from its made-up person. Everything changed in it goes.'
            : 'It goes back to how it was when it was saved.'}{' '}
          Anyone in it stays signed in.
        </ConfirmDialog>
      )}
      {action?.kind === 'delete' && (
        <ConfirmDialog
          title={`Delete ${action.profile.name}?`}
          confirm="Delete"
          cancel="Keep it"
          onConfirm={() => change.mutate({ action })}
          onCancel={() => setAction(undefined)}
        >
          Its account goes, and everyone in it is signed out.
          {action.profile.builtIn ? ' A built-in profile stays deleted.' : ''}
        </ConfirmDialog>
      )}
    </GlassCard>
  );
}

function NameForm({
  action,
  busy,
  onSave,
  onCancel,
}: {
  action: Action;
  busy: boolean;
  onSave: (name: string, summary: string) => void;
  onCancel: () => void;
}) {
  const copying = action.kind === 'saveAs';
  const [name, setName] = useState(
    copying ? `${action.profile.name ?? ''}, saved` : (action.profile.name ?? ''),
  );
  const [summary, setSummary] = useState(action.profile.summary ?? '');

  function submit(event: FormEvent) {
    event.preventDefault();
    if (name.trim()) onSave(name.trim(), summary.trim());
  }

  return (
    <form className={styles.demoForm} onSubmit={submit}>
      <h3>{copying ? `Save ${action.profile.name} as a new profile` : `Rename ${action.profile.name}`}</h3>
      {copying && <p className="muted">It copies the account as it is now, with everything changed in it.</p>}
      <label className={styles.demoField}>
        <span>Name</span>
        <input value={name} maxLength={60} onChange={(e) => setName(e.target.value)} required />
      </label>
      <label className={styles.demoField}>
        <span>Line in the chooser</span>
        <input value={summary} maxLength={200} onChange={(e) => setSummary(e.target.value)} />
      </label>
      <div className={styles.demoActions}>
        <Button variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
        <Button variant="primary" type="submit" disabled={busy || !name.trim()}>
          {copying ? 'Save as new' : 'Save'}
        </Button>
      </div>
    </form>
  );
}
