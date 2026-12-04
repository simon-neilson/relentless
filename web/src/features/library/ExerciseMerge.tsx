import { useEffect, useId, useMemo, useRef, useState, type ReactNode } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { RotateCcw } from 'lucide-react';
import { api } from '../../api/client';
import type { components } from '../../api/schema';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { problemText } from '../photos/data';
import { loadText, shortDay } from '../train/format';
import { unitOf } from '../train/units';
import { useExerciseSummaries } from '../train/data';
import editorStyles from '../train/SetEditor.module.css';
import { libraryKeys, mergeExercise, useExerciseDuplicates, type Exercise } from './data';
import styles from './Library.module.css';

type Summary = components['schemas']['ExerciseSummary'];

const RULES: Record<string, string> = {
  AS_SHOWN: 'as shown',
  DUMBBELL_PAIR: 'a pair of dumbbells',
  EACH_SIDE: 'each side',
  BODYWEIGHT_MINUS: 'bodyweight minus assistance',
  BODYWEIGHT_PLUS: 'bodyweight plus',
  BASE_PLUS: 'plus the bar or sled',
};

/** "14 sessions · 6 Oct to 24 Nov", or "Not done yet". */
export function historyLine(summary: Summary | undefined): string {
  if (!summary || (summary.sessions ?? 0) === 0) return 'Not done yet';
  const n = summary.sessions ?? 0;
  return `${n} session${n === 1 ? '' : 's'} · ${shortDay(summary.firstDone)} to ${shortDay(summary.lastDone)}`;
}

/** Whether two exercises' names or aliases share a word of three letters or more: a likely match. */
export function sameWords(a: Exercise, b: Exercise): boolean {
  const words = (e: Exercise) =>
    new Set(
      [e.name ?? '', ...(e.aliases ?? [])]
        .flatMap((n) => n.toLowerCase().split(/[^\p{L}\p{N}]+/u))
        .filter((w) => w.length >= 3),
    );
  const theirs = words(b);
  return [...words(a)].some((w) => theirs.has(w));
}

/**
 * Merging exercises (FR-TRN-02, D61), one flow wherever it starts: "Keep which one?" side by side
 * with each one's history, the one with more history picked, a warning when they count weight
 * differently, then Merge with Undo. `merge(group)` starts it; `onMerged` gets the id kept.
 */
export function useMerge(onMerged?: (keptId: string) => void): {
  merge: (group: Exercise[]) => void;
  ui: ReactNode;
} {
  const client = useQueryClient();
  const summaries = useExerciseSummaries();
  const [group, setGroup] = useState<Exercise[] | null>(null);
  const [done, setDone] = useState<{ keep: Exercise; mergeIds: string[] } | null>(null);
  const [undoFailed, setUndoFailed] = useState(false);
  const refresh = () => {
    void client.invalidateQueries({ queryKey: libraryKeys.exercises });
    void client.invalidateQueries({ queryKey: ['train'] });
  };
  const run = useMutation({
    mutationFn: async ({ keep, others }: { keep: Exercise; others: Exercise[] }) => {
      const mergeIds: string[] = [];
      for (const other of others) {
        const result = await mergeExercise(other.id!, keep.id!);
        if (result.mergeId) mergeIds.push(result.mergeId);
      }
      return { keep, mergeIds };
    },
    onSuccess: (result) => {
      setGroup(null);
      setUndoFailed(false);
      setDone(result);
      onMerged?.(result.keep.id!);
    },
    onSettled: refresh,
  });
  return {
    merge: (next) => {
      run.reset();
      setGroup(next);
    },
    ui: (
      <>
        {group && (
          <KeepWhich
            group={group}
            summaries={summaries.data}
            pending={run.isPending}
            error={run.isError ? problemText(run.error, 'They couldn’t be merged.') : null}
            onMerge={(keep) => run.mutate({ keep, others: group.filter((e) => e.id !== keep.id) })}
            onCancel={() => setGroup(null)}
          />
        )}
        {done && done.mergeIds.length > 0 && (
          <div className={editorStyles.undoBar} role="status">
            <span>
              {undoFailed ? 'That couldn’t be undone. Try again.' : `Merged into ${done.keep.name}`}
            </span>
            <Button
              variant="ghost"
              icon={<RotateCcw aria-hidden size={16} />}
              onClick={async () => {
                try {
                  for (const mergeId of [...done.mergeIds].reverse()) {
                    const { response } = await api.POST('/api/v1/exercises/merges/{mergeId}/undo', {
                      params: { path: { mergeId } },
                    });
                    if (!response.ok) throw new Error(String(response.status));
                  }
                  setDone(null);
                } catch {
                  setUndoFailed(true);
                }
                refresh();
              }}
            >
              Undo
            </Button>
            <Button variant="ghost" onClick={() => setDone(null)}>
              Dismiss
            </Button>
          </div>
        )}
      </>
    ),
  };
}

function KeepWhich({
  group,
  summaries,
  pending,
  error,
  onMerge,
  onCancel,
}: {
  group: Exercise[];
  summaries: Map<string, Summary> | undefined;
  pending: boolean;
  error: string | null;
  onMerge: (keep: Exercise) => void;
  onCancel: () => void;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  const [keep, setKeep] = useState<Exercise>(
    () =>
      [...group].sort((a, b) => (summaries?.get(b.id!)?.sets ?? 0) - (summaries?.get(a.id!)?.sets ?? 0))[0]!,
  );
  useEffect(() => {
    const dialog = ref.current;
    if (dialog && !dialog.open) dialog.showModal?.();
    return () => dialog?.close?.();
  }, []);
  const others = group.filter((e) => e.id !== keep.id);
  const sessions = group.reduce((n, e) => n + (summaries?.get(e.id!)?.sessions ?? 0), 0);
  const sets = group.reduce((n, e) => n + (summaries?.get(e.id!)?.sets ?? 0), 0);
  const rules = [...new Set(group.map((e) => RULES[e.weightRule ?? 'AS_SHOWN'] ?? 'as shown'))];
  return (
    <dialog
      ref={ref}
      className={styles.mergeDialog}
      aria-labelledby={`${id}-title`}
      onCancel={(event) => {
        event.preventDefault();
        onCancel();
      }}
    >
      <h2 id={`${id}-title`} className={styles.mergeTitle}>
        Keep which one?
      </h2>
      <p className="muted">
        The other’s sessions, sets and records move into it, and its name becomes another name for it.
      </p>
      <div className={styles.keepCards} role="radiogroup" aria-label="Keep">
        {group.map((e) => {
          const s = summaries?.get(e.id!);
          const checked = e.id === keep.id;
          return (
            <button
              key={e.id}
              type="button"
              role="radio"
              aria-checked={checked}
              className={`${styles.keepCard} ${checked ? styles.keepCardOn : ''}`}
              onClick={() => setKeep(e)}
            >
              <strong>{e.name}</strong>
              {s && (s.sessions ?? 0) > 0 ? (
                <>
                  <span>
                    {s.sessions} session{s.sessions === 1 ? '' : 's'} · {s.sets} set{s.sets === 1 ? '' : 's'}
                  </span>
                  <span className="caption muted">
                    {shortDay(s.firstDone)} to {shortDay(s.lastDone)}
                    {s.heaviestLoad != null &&
                      ` · heaviest ${loadText(s.heaviestLoad, unitOf(e.weightUnit))}`}
                  </span>
                </>
              ) : (
                <span className="muted">Not done yet</span>
              )}
              <span className="caption muted">Weight counted {RULES[e.weightRule ?? 'AS_SHOWN']}</span>
            </button>
          );
        })}
      </div>
      <p className={styles.mergeAfter}>
        After: <strong>{keep.name}</strong> with {sessions} session{sessions === 1 ? '' : 's'} and {sets} set
        {sets === 1 ? '' : 's'}. {others.map((e) => e.name).join(', ')} becomes another name for it.
      </p>
      {rules.length > 1 && (
        <p role="note" className={styles.mergeWarning}>
          These count weight differently ({rules.join(', ')}). Sets moved over keep the weight they counted.
        </p>
      )}
      {error && <p role="alert">{error}</p>}
      <div className={styles.mergeActions}>
        <Button variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
        <Button variant="primary" disabled={pending} onClick={() => onMerge(keep)}>
          {pending ? 'Merging…' : `Merge into ${keep.name}`}
        </Button>
      </div>
      <p className="caption muted">You can undo this.</p>
    </dialog>
  );
}

/**
 * Picks the exercise to merge [from] with: a search over your exercises, likely matches first, each
 * with its history.
 */
export function MergePicker({
  from,
  exercises,
  onPick,
  onCancel,
}: {
  from: Exercise;
  exercises: Exercise[];
  onPick: (other: Exercise) => void;
  onCancel: () => void;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  const summaries = useExerciseSummaries();
  const duplicates = useExerciseDuplicates();
  const [search, setSearch] = useState('');
  useEffect(() => {
    const dialog = ref.current;
    if (dialog && !dialog.open) dialog.showModal?.();
    return () => dialog?.close?.();
  }, []);
  const { likely, rest } = useMemo(() => {
    const grouped = new Set(
      (duplicates.data ?? [])
        .filter((g) => g.some((e) => e.id === from.id))
        .flatMap((g) => g.map((e) => e.id)),
    );
    const q = search.trim().toLowerCase();
    const shown = exercises.filter(
      (e) =>
        e.id !== from.id &&
        (!q ||
          (e.name ?? '').toLowerCase().includes(q) ||
          (e.aliases ?? []).some((a) => a.toLowerCase().includes(q))),
    );
    const isLikely = (e: Exercise) => grouped.has(e.id) || sameWords(e, from);
    return { likely: shown.filter(isLikely), rest: shown.filter((e) => !isLikely(e)) };
  }, [exercises, from, search, duplicates.data]);
  const row = (e: Exercise) => (
    <li key={e.id}>
      <button type="button" className={styles.pickRow} onClick={() => onPick(e)}>
        <span>{e.name}</span>
        <span className="caption muted">{historyLine(summaries.data?.get(e.id!))}</span>
      </button>
    </li>
  );
  return (
    <dialog
      ref={ref}
      className={styles.mergeDialog}
      aria-labelledby={`${id}-title`}
      onCancel={(event) => {
        event.preventDefault();
        onCancel();
      }}
    >
      <h2 id={`${id}-title`} className={styles.mergeTitle}>
        Same exercise as {from.name}?
      </h2>
      <p className="muted">Pick the one that’s the same. You choose which name to keep next.</p>
      <input
        className={styles.cellInput}
        type="search"
        autoFocus
        aria-label="Search exercises"
        placeholder="Search exercises"
        value={search}
        onChange={(e) => setSearch(e.target.value)}
      />
      <div className={styles.pickList}>
        {likely.length > 0 && (
          <>
            <h3 className="label">Likely matches</h3>
            <ul>{likely.map(row)}</ul>
          </>
        )}
        {rest.length > 0 && (
          <>
            {likely.length > 0 && <h3 className="label">All exercises</h3>}
            <ul>{rest.map(row)}</ul>
          </>
        )}
        {likely.length + rest.length === 0 && <p className="muted">No exercise matches.</p>}
      </div>
      <div className={styles.mergeActions}>
        <Button variant="ghost" onClick={onCancel}>
          Cancel
        </Button>
      </div>
    </dialog>
  );
}

/**
 * Exercises that look like the same one (FR-TRN-02): compare and merge them, or say they're not the
 * same so they stop being offered.
 */
export function ExerciseMerge() {
  const client = useQueryClient();
  const duplicates = useExerciseDuplicates();
  const { merge, ui } = useMerge();
  const dismiss = useMutation({
    mutationFn: async (group: Exercise[]) => {
      const { response } = await api.POST('/api/v1/exercises/duplicates/dismiss', {
        body: { exerciseIds: group.map((e) => e.id!) },
      });
      if (!response.ok) throw new Error(String(response.status));
    },
    onSettled: () => client.invalidateQueries({ queryKey: libraryKeys.exerciseDuplicates }),
  });
  const groups = (duplicates.data ?? []).filter((g) => g.length > 1);
  return (
    <>
      {groups.map((group) => (
        <GlassCard key={group.map((e) => e.id).join()} className={styles.mergeCard}>
          <p className={styles.grow}>
            These look like the same exercise: <strong>{group.map((e) => e.name).join(' · ')}</strong>
          </p>
          <Button variant="ghost" disabled={dismiss.isPending} onClick={() => dismiss.mutate(group)}>
            Not the same
          </Button>
          <Button onClick={() => merge(group)}>Compare and merge</Button>
        </GlassCard>
      ))}
      {ui}
    </>
  );
}
