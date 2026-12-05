import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSearchParams } from 'react-router';
import { RotateCcw } from 'lucide-react';
import { api, ApiError } from '../../api/client';
import { addDays, isoDate, today } from '../../lib/dates';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { StatusChip } from '../../ui/StatusChip';
import {
  ACTION,
  byDay,
  ORIGIN,
  useChangeset,
  useHistory,
  type ChangesetView,
  type EntityChange,
} from './data';
import styles from './History.module.css';

const SPANS = [
  { value: '7', label: 'A week' },
  { value: '30', label: '30 days' },
  { value: '90', label: '90 days' },
] as const;

const dayHeading = new Intl.DateTimeFormat('en-AU', { weekday: 'long', day: 'numeric', month: 'long' });
const clock = new Intl.DateTimeFormat('en-AU', { hour: 'numeric', minute: '2-digit' });
const dayFormat = new Intl.DateTimeFormat('en-AU', { weekday: 'short', day: 'numeric', month: 'short' });

/**
 * History (WEB.md §4, FR-WEB-09, FR-HIST-01, FR-HIST-02): every change as a list on the left, newest
 * first, and what the chosen one changed on the right, with Undo. An undo that would overwrite later
 * changes asks what to do with them, as the phone does.
 */
export default function HistoryPage() {
  const [params, setParams] = useSearchParams();
  const span = SPANS.find((s) => s.value === params.get('span'))?.value ?? '7';
  const to = isoDate(today());
  const from = isoDate(addDays(today(), -Number(span) + 1));
  const history = useHistory(from, to);
  const groups = byDay(history.data?.changesets ?? []);
  const all = groups.flatMap((g) => g.changesets);
  const picked = all.find((c) => c.id === params.get('change')) ?? all[0];

  const set = (key: string, value: string | null) => {
    const p = new URLSearchParams(params);
    if (value == null) p.delete(key);
    else p.set(key, value);
    setParams(p, { replace: true });
  };

  return (
    <Page
      title="History"
      context={
        <Segmented
          label="Span"
          size="small"
          segments={[...SPANS]}
          value={span}
          onChange={(value) => set('span', value === '7' ? null : value)}
        />
      }
    >
      <div className={styles.layout}>
        <nav className={styles.list} aria-label="Changes">
          {history.isPending && <p className="muted">Loading your changes…</p>}
          {history.isError && <p className="muted">Your history couldn’t load.</p>}
          {history.isSuccess && all.length === 0 && <p className="muted">No changes in this span.</p>}
          {groups.map((group) => (
            <section
              key={group.day}
              aria-label={group.day ? dayHeading.format(new Date(`${group.day}T00:00:00`)) : ''}
            >
              <h2 className={`label ${styles.day}`}>
                {group.day ? dayHeading.format(new Date(`${group.day}T00:00:00`)) : 'Undated'}
              </h2>
              <ul className={styles.changes}>
                {group.changesets.map((changeset) => (
                  <li key={changeset.id}>
                    <button
                      type="button"
                      className={styles.change}
                      aria-current={changeset === picked ? 'true' : undefined}
                      onClick={() => set('change', changeset.id ?? null)}
                    >
                      <span className={`${styles.changeText} ${changeset.revertedAt ? styles.undone : ''}`}>
                        {changeset.description}
                      </span>
                      <span className="caption muted">
                        {changeset.createdAt ? clock.format(new Date(changeset.createdAt)) : ''} ·{' '}
                        {ORIGIN[changeset.origin ?? ''] ?? ''}
                        {changeset.revertedAt && ' · undone'}
                      </span>
                    </button>
                  </li>
                ))}
              </ul>
            </section>
          ))}
        </nav>
        <div className={styles.main}>{picked && <ChangeDetails key={picked.id} changeset={picked} />}</div>
      </div>
    </Page>
  );
}

function ChangeDetails({ changeset }: { changeset: ChangesetView }) {
  const client = useQueryClient();
  const [conflicts, setConflicts] = useState<EntityChange[] | null>(null);
  const undo = useMutation({
    mutationFn: async (conflictMode?: 'KEEP_LATER' | 'DISCARD_LATER') => {
      const result = await api.POST('/api/v1/changesets/{id}/undo', {
        params: { path: { id: changeset.id! } },
        body: conflictMode ? { conflictMode } : {},
      });
      if (result.response.status === 409) {
        const body = result.error as { conflicts?: EntityChange[] } | undefined;
        return { conflicts: body?.conflicts ?? [] };
      }
      if (!result.response.ok) throw new ApiError(result.response.status, result.error);
      return { conflicts: null };
    },
    onSuccess: async (result) => {
      if (result.conflicts) {
        setConflicts(result.conflicts);
        return;
      }
      setConflicts(null);
      await client.invalidateQueries({ queryKey: ['history'] });
      await client.invalidateQueries({ queryKey: ['day'] });
    },
  });
  const undone = changeset.revertedAt != null;
  const detail = useChangeset(changeset.id);
  const changes = detail.data?.changes ?? (changeset.changes?.length ? changeset.changes : []);
  const count = changeset.changeCount ?? changes.length;

  return (
    <GlassCard className={styles.card} aria-labelledby="change-title">
      <header className={styles.head}>
        <div className={styles.grow}>
          <h2 id="change-title" className={styles.title}>
            {changeset.description}
          </h2>
          <p className="muted">
            {changeset.createdAt
              ? `${dayFormat.format(new Date(changeset.createdAt))}, ${clock.format(new Date(changeset.createdAt))}`
              : ''}{' '}
            · {ORIGIN[changeset.origin ?? ''] ?? ''}
          </p>
        </div>
        {undone ? (
          <StatusChip tone="muted">Undone</StatusChip>
        ) : (
          <Button
            icon={<RotateCcw aria-hidden />}
            disabled={undo.isPending || conflicts != null}
            onClick={() => undo.mutate(undefined)}
          >
            {undo.isPending ? 'Undoing…' : 'Undo'}
          </Button>
        )}
      </header>
      {undo.isError && <p className={styles.error}>That couldn’t be undone. Try again.</p>}
      {conflicts && (
        <div className={styles.conflict} role="alert">
          <h3>Keep later changes?</h3>
          <p>Some of these entries were changed again afterwards:</p>
          <ul className={styles.plain}>
            {conflicts.map((c, index) => (
              <li key={index}>
                {ACTION[c.action ?? ''] ?? ''} {c.description}
              </li>
            ))}
          </ul>
          <div className={styles.actions}>
            <Button variant="ghost" onClick={() => setConflicts(null)}>
              Cancel
            </Button>
            <Button onClick={() => undo.mutate('DISCARD_LATER')}>Undo them too</Button>
            <Button onClick={() => undo.mutate('KEEP_LATER')}>Keep them</Button>
          </div>
        </div>
      )}
      <h3 className="label">What it changed · {count}</h3>
      {detail.isPending && changes.length === 0 && count > 0 && (
        <p className="muted">Loading what it changed…</p>
      )}
      <table className={styles.table}>
        <thead>
          <tr>
            <th scope="col">Change</th>
            <th scope="col">What</th>
            <th scope="col">Day</th>
          </tr>
        </thead>
        <tbody>
          {changes.map((change, index) => (
            <tr key={index}>
              <td>
                <span className={`${styles.action} ${styles[change.action ?? '']}`}>
                  {ACTION[change.action ?? ''] ?? change.action}
                </span>
              </td>
              <td className={styles.what}>{change.description}</td>
              <td>{change.occurredOn ? dayFormat.format(new Date(`${change.occurredOn}T00:00:00`)) : '–'}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </GlassCard>
  );
}
