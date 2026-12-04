import { useState, type FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { NotebookPen, Plus, Smartphone } from 'lucide-react';
import { api, ApiError, data } from '../../api/client';
import { isoDate } from '../../lib/dates';
import { usePanel } from '../../shell/panel';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import type { SessionCategoryView, SessionMenuItem } from './sessionMenu';
import styles from './Train.module.css';
import { WorkoutDetails } from './WorkoutDetails';

type SessionType = NonNullable<SessionCategoryView['types']>[number];

/** A category's live types, the main one first (FR-TRN-46). Names are the person's data. */
export function liveTypes(
  category: SessionCategoryView | undefined,
  mainTypeId?: string | null,
): SessionType[] {
  const live = (category?.types ?? []).filter((t) => !t.archived && t.id);
  const main = live.find((t) => t.id === mainTypeId);
  return main ? [main, ...live.filter((t) => t !== main)] : live;
}

/**
 * Opens a category's two actions in the side panel: log a session that was done, and add a type.
 * The live, timed session stays on the phone (FR-WEB-08), so the desk's way in is to log one.
 */
export function useSessionActions(
  category: SessionCategoryView | undefined,
  item: SessionMenuItem | undefined,
) {
  const panel = usePanel();
  const types = liveTypes(category, item?.mainTypeId);
  const name = category?.name ?? '';
  return {
    types,
    logSession: () =>
      category &&
      panel.showDetails({
        key: `log-session:${category.id}`,
        label: `Log a session of ${name}`,
        content: <LogSessionForm key={category.id} categoryName={name} types={types} />,
      }),
    addType: () =>
      category?.id &&
      panel.showDetails({
        key: `add-type:${category.id}`,
        label: `Add a type to ${name}`,
        content: <AddTypeForm key={category.id} categoryId={category.id} categoryName={name} />,
      }),
  };
}

/** The top bar's buttons where a category's first card is its next block session: Log a session, and Add a type. */
export function SessionActionButtons({ actions }: { actions: ReturnType<typeof useSessionActions> }) {
  return (
    <>
      {actions.types.length > 0 && (
        <Button icon={<NotebookPen aria-hidden />} onClick={actions.logSession}>
          Log a session
        </Button>
      )}
      <Button icon={<Plus aria-hidden />} onClick={actions.addType}>
        Add a type
      </Button>
    </>
  );
}

/**
 * The category's first card where it has no block (FR-TRN-46): log a session of its main type, or
 * add a type when it has none yet.
 */
export function SessionCard({
  category,
  actions,
}: {
  category: SessionCategoryView | undefined;
  actions: ReturnType<typeof useSessionActions>;
}) {
  const name = category?.name ?? '';
  const main = actions.types[0];
  return (
    <GlassCard hero className={styles.card} aria-labelledby="session-card-title">
      <h2 id="session-card-title" className="label">
        {main ? 'Log a session' : 'Add a type'}
      </h2>
      {main ? (
        <>
          <p className="muted">
            Did a session of {main.name}, or another type of {name}? Log it here with its day and how long it
            took.
          </p>
          <div className={styles.sessionActions}>
            <Button variant="primary" icon={<NotebookPen aria-hidden />} onClick={actions.logSession}>
              Log a session
            </Button>
            <Button variant="ghost" icon={<Plus aria-hidden />} onClick={actions.addType}>
              Add a type
            </Button>
          </div>
          <p className="caption muted">
            <Smartphone aria-hidden className={styles.inlineIcon} /> To start one and time it as you go, use
            your phone.
          </p>
        </>
      ) : (
        <>
          <p className="muted">{name} has no session types yet. Add one to log a session of it.</p>
          <div>
            <Button variant="primary" icon={<Plus aria-hidden />} onClick={actions.addType}>
              Add a type
            </Button>
          </div>
        </>
      )}
    </GlassCard>
  );
}

/** What the server said went wrong, when it said, else a plain sentence. */
function problemText(error: unknown, fallback: string): string {
  if (error instanceof ApiError) {
    const detail = (error.body as { detail?: unknown } | null)?.detail;
    if (error.status === 409) return 'A session is under way on your phone. Finish it there first.';
    if (typeof detail === 'string' && detail) return detail;
  }
  return fallback;
}

/** Now, as HH:mm. */
function clockNow(now: Date): string {
  return `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
}

export interface LoggedSession {
  typeId: string;
  name: string;
  startedAt: Date;
  endedAt: Date;
  notes: string | null;
}

/**
 * Works out a done session from the form, or why it can't be logged. Only what was done
 * (FR-TRN-45): it must have ended by now.
 */
export function sessionFromForm(
  input: { typeId: string; name: string; date: string; start: string; minutes: string; notes: string },
  now: Date,
): LoggedSession | string {
  const minutes = Number(input.minutes);
  if (!input.typeId) return 'Choose a type.';
  if (!Number.isInteger(minutes) || minutes < 1 || minutes > 1440)
    return 'Enter how many minutes, from 1 to 1440.';
  const startedAt = new Date(`${input.date}T${input.start || '00:00'}`);
  if (!input.date || Number.isNaN(startedAt.getTime())) return 'Enter the day it was.';
  const endedAt = new Date(startedAt.getTime() + minutes * 60_000);
  if (endedAt.getTime() > now.getTime()) return 'Log a session once it’s done: this one would end after now.';
  return { typeId: input.typeId, name: input.name, startedAt, endedAt, notes: input.notes.trim() || null };
}

function LogSessionForm({ categoryName, types }: { categoryName: string; types: SessionType[] }) {
  const client = useQueryClient();
  const panel = usePanel();
  const [now] = useState(() => new Date());
  const [typeId, setTypeId] = useState(types[0]?.id ?? '');
  // Half an hour ago, on the day that was: just after midnight that is yesterday, not a future time today.
  const [started] = useState(() => new Date(now.getTime() - 30 * 60_000));
  const [date, setDate] = useState(isoDate(started));
  const [start, setStart] = useState(() => clockNow(started));
  const [minutes, setMinutes] = useState('30');
  const [notes, setNotes] = useState('');
  const [problem, setProblem] = useState<string | null>(null);
  const typeName = types.find((t) => t.id === typeId)?.name ?? categoryName;

  const log = useMutation({
    mutationFn: async (session: LoggedSession) => {
      const id = crypto.randomUUID();
      data(
        await api.POST('/api/v1/workouts', {
          body: {
            id,
            name: session.name.slice(0, 40),
            sessionTypeId: session.typeId,
            startedAt: session.startedAt.toISOString(),
          },
        }),
      );
      try {
        data(
          await api.POST('/api/v1/workouts/{id}/finish', {
            params: { path: { id } },
            body: { endedAt: session.endedAt.toISOString() },
          }),
        );
      } catch (error) {
        // Never leave a half-logged session under way.
        await api.DELETE('/api/v1/workouts/{id}', { params: { path: { id } } });
        throw error;
      }
      if (session.notes) {
        await api.PATCH('/api/v1/workouts/{id}', {
          params: { path: { id } },
          body: { notes: session.notes },
        });
      }
      return id;
    },
    onSuccess: async (id, session) => {
      await client.invalidateQueries({ queryKey: ['train'] });
      void client.invalidateQueries({ queryKey: ['session-menu'] });
      panel.showDetails({ key: `workout:${id}`, label: session.name, content: <WorkoutDetails id={id} /> });
    },
    onError: (error) => setProblem(problemText(error, 'That didn’t save. Try again.')),
  });

  function submit(event: FormEvent) {
    event.preventDefault();
    const session = sessionFromForm({ typeId, name: typeName, date, start, minutes, notes }, new Date());
    if (typeof session === 'string') {
      setProblem(session);
      return;
    }
    setProblem(null);
    log.mutate(session);
  }

  return (
    <form className={styles.actionForm} onSubmit={submit} aria-label={`Log a session of ${categoryName}`}>
      <h2 className={styles.formTitle}>Log a session of {categoryName}</h2>
      <p className="muted caption">A session you’ve done: its type, its day and how long it took.</p>
      {types.length > 1 && (
        <label className={styles.field}>
          <span className="muted caption">Type</span>
          <select className={styles.input} value={typeId} onChange={(event) => setTypeId(event.target.value)}>
            {types.map((t) => (
              <option key={t.id} value={t.id ?? ''}>
                {t.name}
              </option>
            ))}
          </select>
        </label>
      )}
      <div className={styles.formRow}>
        <label className={styles.field}>
          <span className="muted caption">Day</span>
          <input
            className={styles.input}
            type="date"
            value={date}
            max={isoDate(now)}
            required
            onChange={(event) => setDate(event.target.value)}
          />
        </label>
        <label className={styles.field}>
          <span className="muted caption">Started</span>
          <input
            className={styles.input}
            type="time"
            value={start}
            required
            onChange={(event) => setStart(event.target.value)}
          />
        </label>
        <label className={styles.field}>
          <span className="muted caption">Minutes</span>
          <input
            className={styles.input}
            inputMode="numeric"
            value={minutes}
            required
            onChange={(event) => setMinutes(event.target.value)}
          />
        </label>
      </div>
      <label className={styles.field}>
        <span className="muted caption">Notes (optional)</span>
        <input
          className={styles.input}
          value={notes}
          maxLength={1000}
          onChange={(event) => setNotes(event.target.value)}
        />
      </label>
      {problem && (
        <p className={styles.formError} role="alert">
          {problem}
        </p>
      )}
      <div className={styles.formButtons}>
        <Button onClick={() => panel.clearDetails()}>Cancel</Button>
        <Button type="submit" variant="primary" disabled={log.isPending}>
          {log.isPending ? 'Saving…' : `Log ${typeName}`}
        </Button>
      </div>
    </form>
  );
}

function AddTypeForm({ categoryId, categoryName }: { categoryId: string; categoryName: string }) {
  const client = useQueryClient();
  const panel = usePanel();
  const [name, setName] = useState('');
  const [problem, setProblem] = useState<string | null>(null);
  const [added, setAdded] = useState<string | null>(null);

  const add = useMutation({
    mutationFn: async (typeName: string) =>
      data(
        await api.POST('/api/v1/session-categories/{categoryId}/types', {
          params: { path: { categoryId } },
          body: { name: typeName },
        }),
      ),
    onSuccess: async (_, typeName) => {
      await Promise.all([
        client.invalidateQueries({ queryKey: ['session-categories'] }),
        client.invalidateQueries({ queryKey: ['session-menu'] }),
      ]);
      setAdded(typeName);
      setName('');
    },
    onError: (error) => setProblem(problemText(error, 'That didn’t save. Try again.')),
  });

  function submit(event: FormEvent) {
    event.preventDefault();
    const typeName = name.trim();
    if (!typeName) {
      setProblem('Name the type.');
      return;
    }
    setProblem(null);
    setAdded(null);
    add.mutate(typeName);
  }

  return (
    <form className={styles.actionForm} onSubmit={submit} aria-label={`Add a type to ${categoryName}`}>
      <h2 className={styles.formTitle}>Add a type to {categoryName}</h2>
      <p className="muted caption">
        A kind of session you do in {categoryName}. It takes the category’s settings; change them, its icon
        and what it records on your phone, or ask the coach.
      </p>
      <label className={styles.field}>
        <span className="muted caption">Name</span>
        <input
          className={styles.input}
          value={name}
          maxLength={60}
          autoFocus
          aria-invalid={problem != null}
          onChange={(event) => setName(event.target.value)}
        />
      </label>
      {problem && (
        <p className={styles.formError} role="alert">
          {problem}
        </p>
      )}
      {added && (
        <p className="muted" role="status">
          Added {added}. You can log a session of it now.
        </p>
      )}
      <div className={styles.formButtons}>
        <Button onClick={() => panel.clearDetails()}>{added ? 'Done' : 'Cancel'}</Button>
        <Button type="submit" variant="primary" disabled={add.isPending}>
          {add.isPending ? 'Adding…' : 'Add'}
        </Button>
      </div>
    </form>
  );
}
