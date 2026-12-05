import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Pencil, RotateCcw, Trash2 } from 'lucide-react';
import { api } from '../../api/client';
import type { WorkoutView } from '../../api/types';
import { Button } from '../../ui/Button';
import { ConfirmDialog } from '../../ui/ConfirmDialog';
import { useSessionCatalog } from './sessionMenu';
import styles from './SessionManage.module.css';

/** "2026-12-03" and "07:30" in the browser's time, from an instant. */
function localParts(iso: string | null | undefined): { day: string; time: string } {
  if (!iso) return { day: '', time: '' };
  const d = new Date(iso);
  const pad = (n: number) => String(n).padStart(2, '0');
  return {
    day: `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`,
    time: `${pad(d.getHours())}:${pad(d.getMinutes())}`,
  };
}

/** The instant of a local day and time; an end before the start is the next day. */
export function instantOf(day: string, time: string, after?: Date): Date {
  const at = new Date(`${day}T${time}:00`);
  if (after && at < after) at.setDate(at.getDate() + 1);
  return at;
}

type Confirming = 'delete' | 'discard' | null;

/**
 * Changing, deleting or discarding a session from its panel (FR-TRN-25). A session under way can be
 * discarded: nothing of it is kept (FR-TRN-45). A finished one can be edited (name, type, when it
 * ran, notes) or deleted. Both ask first. A delete goes through the session's log entry when it has
 * one, so Undo brings it back; one with no entry goes for good, and the question says so.
 */
export function SessionManage({ view }: { view: WorkoutView }) {
  const client = useQueryClient();
  const catalog = useSessionCatalog();
  const [editing, setEditing] = useState(false);
  const [confirming, setConfirming] = useState<Confirming>(null);
  const [gone, setGone] = useState<'deleted' | 'discarded' | 'forGood' | null>(null);
  const start = localParts(view.startedAt);
  const end = localParts(view.endedAt);
  const [form, setForm] = useState({
    name: view.name ?? '',
    typeId: view.sessionTypeId ?? '',
    day: start.day,
    start: start.time,
    end: end.time,
    notes: view.notes ?? '',
  });
  const entryId = view.summary?.activityEntryId ?? null;
  const active = view.status === 'ACTIVE';

  const refresh = () => {
    void client.invalidateQueries({ queryKey: ['train'] });
    void client.invalidateQueries({ queryKey: ['day'] });
  };

  const save = useMutation({
    mutationFn: async () => {
      const startedAt = instantOf(form.day, form.start);
      const endedAt = form.end ? instantOf(form.day, form.end, startedAt) : null;
      const body = {
        name: form.name.trim() && form.name.trim() !== view.name ? form.name.trim() : undefined,
        sessionTypeId: form.typeId && form.typeId !== view.sessionTypeId ? form.typeId : undefined,
        notes: form.notes.trim() !== (view.notes ?? '') ? form.notes.trim() : undefined,
        // Only what changed: the form keeps minutes, the session its seconds.
        startedAt: form.day !== start.day || form.start !== start.time ? startedAt.toISOString() : undefined,
        endedAt:
          endedAt && (form.day !== start.day || form.start !== start.time || form.end !== end.time)
            ? endedAt.toISOString()
            : undefined,
      };
      const result = await api.PATCH('/api/v1/workouts/{id}', { params: { path: { id: view.id! } }, body });
      if (!result.response.ok) throw new Error(String(result.response.status));
    },
    onSuccess: () => {
      setEditing(false);
      refresh();
    },
  });

  const remove = useMutation({
    mutationFn: async (what: 'delete' | 'discard') => {
      if (what === 'delete' && entryId) {
        const result = await api.DELETE('/api/v1/entries/{id}', { params: { path: { id: entryId } } });
        if (!result.response.ok) throw new Error(String(result.response.status));
        return 'deleted' as const;
      }
      const result = await api.DELETE('/api/v1/workouts/{id}', { params: { path: { id: view.id! } } });
      if (!result.response.ok) throw new Error(String(result.response.status));
      return what === 'discard' ? ('discarded' as const) : ('forGood' as const);
    },
    onSuccess: (result) => {
      setGone(result);
      refresh();
    },
  });

  const restore = useMutation({
    mutationFn: async () => {
      const result = await api.POST('/api/v1/entries/{id}/restore', { params: { path: { id: entryId! } } });
      if (!result.response.ok) throw new Error(String(result.response.status));
    },
    onSuccess: () => {
      setGone(null);
      refresh();
    },
  });

  const failed = save.isError || remove.isError || restore.isError;

  if (gone) {
    return (
      <div className={styles.actions} aria-live="polite">
        <span className="muted">
          {gone === 'discarded'
            ? 'Discarded. Nothing of it was kept.'
            : gone === 'forGood'
              ? 'Deleted.'
              : 'Deleted.'}
        </span>
        {gone === 'deleted' && (
          <Button
            icon={<RotateCcw aria-hidden />}
            onClick={() => restore.mutate()}
            disabled={restore.isPending}
          >
            Undo
          </Button>
        )}
        {failed && <span className="muted">That didn’t work. Try again.</span>}
      </div>
    );
  }

  const types = (catalog.data?.categories ?? [])
    .filter((c) => !c.archived)
    .flatMap((c) =>
      (c.types ?? []).filter((t) => !t.archived || t.id === view.sessionTypeId).map((t) => ({ c, t })),
    );

  return (
    <section className={styles.manage} aria-label="Change this session">
      {editing && !active && (
        <form
          className={styles.form}
          onSubmit={(event) => {
            event.preventDefault();
            save.mutate();
          }}
        >
          <label className={`${styles.field} ${styles.wide}`}>
            <span className="label">Name</span>
            <input
              className={styles.input}
              value={form.name}
              maxLength={40}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
            />
          </label>
          <label className={`${styles.field} ${styles.wide}`}>
            <span className="label">Session type</span>
            <select
              className={styles.input}
              value={form.typeId}
              onChange={(e) => setForm({ ...form, typeId: e.target.value })}
            >
              {types.map(({ c, t }) => (
                <option key={t.id ?? ''} value={t.id ?? ''}>
                  {t.name} · {c.name}
                </option>
              ))}
            </select>
          </label>
          <label className={`${styles.field} ${styles.wide}`}>
            <span className="label">Date</span>
            <input
              className={styles.input}
              type="date"
              value={form.day}
              onChange={(e) => setForm({ ...form, day: e.target.value })}
            />
          </label>
          <label className={styles.field}>
            <span className="label">Started</span>
            <input
              className={styles.input}
              type="time"
              value={form.start}
              onChange={(e) => setForm({ ...form, start: e.target.value })}
            />
          </label>
          <label className={styles.field}>
            <span className="label">Ended</span>
            <input
              className={styles.input}
              type="time"
              value={form.end}
              onChange={(e) => setForm({ ...form, end: e.target.value })}
            />
          </label>
          <label className={`${styles.field} ${styles.wide}`}>
            <span className="label">Notes</span>
            <textarea
              className={styles.notes}
              value={form.notes}
              maxLength={1000}
              onChange={(e) => setForm({ ...form, notes: e.target.value })}
            />
          </label>
          <div className={`${styles.actions} ${styles.wide}`}>
            <Button variant="primary" type="submit" disabled={save.isPending || !form.day || !form.start}>
              Save
            </Button>
            <Button variant="ghost" onClick={() => setEditing(false)}>
              Cancel
            </Button>
          </div>
        </form>
      )}
      <div className={styles.actions}>
        {active ? (
          <Button
            icon={<Trash2 aria-hidden />}
            onClick={() => setConfirming('discard')}
            disabled={remove.isPending}
          >
            Discard session
          </Button>
        ) : (
          <>
            {!editing && (
              <Button icon={<Pencil aria-hidden />} onClick={() => setEditing(true)}>
                Edit
              </Button>
            )}
            <Button
              icon={<Trash2 aria-hidden />}
              onClick={() => setConfirming('delete')}
              disabled={remove.isPending}
            >
              Delete
            </Button>
          </>
        )}
        {failed && <span className="muted">That didn’t work. Try again.</span>}
      </div>
      {confirming === 'discard' && (
        <ConfirmDialog
          title="Discard this session?"
          confirm="Discard"
          cancel="Keep it"
          onConfirm={() => {
            setConfirming(null);
            remove.mutate('discard');
          }}
          onCancel={() => setConfirming(null)}
        >
          It won’t be kept: nothing of it goes on your log or your figures. To keep it, finish it on your
          phone.
        </ConfirmDialog>
      )}
      {confirming === 'delete' && (
        <ConfirmDialog
          title="Delete this session?"
          confirm="Delete"
          cancel="Keep it"
          onConfirm={() => {
            setConfirming(null);
            remove.mutate('delete');
          }}
          onCancel={() => setConfirming(null)}
        >
          {entryId
            ? 'It comes off your log and your figures. You can undo it straight after.'
            : 'This deletes the session and its sets for good.'}
        </ConfirmDialog>
      )}
    </section>
  );
}
