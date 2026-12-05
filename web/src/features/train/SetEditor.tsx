import { useEffect, useId, useRef, useState, type FormEvent, type ReactNode } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { RotateCcw } from 'lucide-react';
import { api } from '../../api/client';
import { Button } from '../../ui/Button';
import { problemText } from '../photos/data';
import { useSaveSetting } from '../settings/data';
import { useEffortScale } from './data';
import { EFFORT_CHOICES, fromRpe, setFigures, toRpe, withEffort, type EffortScale } from './format';
import styles from './SetEditor.module.css';
import { symbol, typedOf, type WeightUnit } from './units';

type Kind = 'WARMUP' | 'WORKING' | 'DROP';

/** A done set, wherever it's shown, with what's needed to change it, delete it and put it back. */
export interface EditableSet {
  id: string;
  workoutId: string;
  /** The session's entry for the exercise, to log the set again on Undo of a delete. */
  workoutExerciseId?: string | null;
  setNo?: number | null;
  kind?: Kind | null;
  loadEntered?: number | null;
  /** The weight as typed and its unit (FR-TRN-49); kg for sets from before units. */
  enteredAmount?: number | null;
  enteredUnit?: string | null;
  reps?: number | null;
  durationSeconds?: number | null;
  distanceMeters?: number | null;
  count?: number | null;
  value?: number | null;
  /** Its effort as RPE (FR-TRN-12): null when none was given, left out where it isn't known. */
  rpe?: number | null;
  /**
   * The set's version as shown (FR-SYNC-02). A change or delete names it, so one made from an older
   * copy is refused rather than written over a newer change from another device (FR-SYNC-05).
   */
  version?: number | null;
}

export interface SetContext {
  exerciseName: string;
  /** What the exercise records (FR-TRN-40); weight and reps when it says nothing. */
  records?: readonly string[] | null;
  unit?: string | null;
  /** The unit the exercise's weights are in (FR-TRN-49); kg when not given. */
  weightUnit?: WeightUnit;
  /** "Tue 24 Nov · Push": where the set was done. */
  where?: string;
  /** Opens the whole session, when the set isn't already shown in it. */
  openSession?: () => void;
}

interface Change {
  message: string;
  /** Left out when there's nothing to undo: a change refused because of one made elsewhere. */
  undo?: () => Promise<void>;
}

/** What a set change refused because the set changed on another device says (FR-SYNC-05). */
export const CHANGED_ELSEWHERE =
  'Changed on another device, so that change wasn’t saved. This shows what’s saved now.';

/** A set change the server didn't take, with its status and reason. */
class SetProblem extends Error {
  constructor(
    readonly status: number,
    readonly reason: string | undefined,
    readonly body: unknown,
  ) {
    super(String(status));
  }

  get changedElsewhere(): boolean {
    return this.status === 409 && this.reason === 'CHANGED_ELSEWHERE';
  }
}

const KINDS: { value: Kind; label: string }[] = [
  { value: 'WARMUP', label: 'Warm-up' },
  { value: 'WORKING', label: 'Working' },
  { value: 'DROP', label: 'Drop set' },
];

/** Puts `set` back as it was before the dialog changed it: its Undo. */
const restoreOf = (set: EditableSet, typed: ReturnType<typeof typedOf>) => () =>
  ok(
    api.PATCH('/api/v1/sets/{id}', {
      params: { path: { id: set.id } },
      body: {
        loadEntered: typed.amount ?? undefined,
        ...(typed.amount != null ? { unit: typed.unit } : {}),
        reps: set.reps ?? undefined,
        durationSeconds: set.durationSeconds ?? undefined,
        distanceMeters: set.distanceMeters ?? undefined,
        count: set.count ?? undefined,
        value: set.value ?? undefined,
        kind: set.kind ?? undefined,
        ...(set.rpe != null ? { rpe: set.rpe } : set.rpe === null ? { clearRpe: true } : {}),
      },
    }),
  );

/** The version a change is made from, when the set shows one (FR-SYNC-05). */
const madeFrom = (set: EditableSet) => (set.version != null ? { expectedVersion: set.version } : {});

/** Whether a change was refused because the set changed on another device first. */
const changedElsewhere = (problem: unknown) => problem instanceof SetProblem && problem.changedElsewhere;

/** Why a change wasn't taken: the server's words, else `fallback`. */
function whyRefused(problem: unknown, fallback: string): string {
  const body = (problem instanceof SetProblem ? problem.body : undefined) as { detail?: unknown } | undefined;
  return typeof body?.detail === 'string' && body.detail ? body.detail : problemText(problem, fallback);
}

async function ok(result: Promise<{ response: Response; error?: unknown }>) {
  const { response, error } = await result;
  if (!response.ok) {
    const reason = (error as { reason?: unknown } | undefined)?.reason;
    throw new SetProblem(response.status, typeof reason === 'string' ? reason : undefined, error);
  }
}

/**
 * Every done set opens its editor (FR-TRN-48, D61): `edit(set, context)` shows a small dialog with
 * the set's figures typed in (Enter saves, Esc closes), its kind, and Delete. Each change can be
 * undone from the bar it leaves. Anything showing training is loaded again after a change.
 */
export function useSetEditor(): { edit: (set: EditableSet, context: SetContext) => void; ui: ReactNode } {
  const client = useQueryClient();
  const [open, setOpen] = useState<{ set: EditableSet; context: SetContext } | null>(null);
  const [change, setChange] = useState<Change | null>(null);
  const [undoFailed, setUndoFailed] = useState(false);
  const refresh = () => client.invalidateQueries({ queryKey: ['train'] });
  return {
    edit: (set, context) => setOpen({ set, context }),
    ui: (
      <>
        {open && (
          <SetDialog
            set={open.set}
            context={open.context}
            onClose={() => setOpen(null)}
            onChanged={(done) => {
              setOpen(null);
              setUndoFailed(false);
              setChange(done);
              void refresh();
            }}
          />
        )}
        {change && (
          <div className={styles.undoBar} role="status">
            <span>{undoFailed ? 'That couldn’t be undone. Try again.' : change.message}</span>
            {change.undo && (
              <Button
                variant="ghost"
                icon={<RotateCcw aria-hidden size={16} />}
                onClick={async () => {
                  try {
                    await change.undo?.();
                    setChange(null);
                    void refresh();
                  } catch {
                    setUndoFailed(true);
                  }
                }}
              >
                Undo
              </Button>
            )}
            <Button variant="ghost" onClick={() => setChange(null)}>
              Dismiss
            </Button>
          </div>
        )}
      </>
    ),
  };
}

function SetDialog({
  set,
  context,
  onClose,
  onChanged,
}: {
  set: EditableSet;
  context: SetContext;
  onClose: () => void;
  onChanged: (change: Change) => void;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  const q = new Set(context.records && context.records.length > 0 ? context.records : ['WEIGHT', 'REPS']);
  const weights = q.has('WEIGHT') && q.has('REPS');
  const text = (n: number | null | undefined) => (n == null ? '' : String(n));
  // The weight as typed, in the unit it was typed in (FR-TRN-49).
  const typed = typedOf(set);
  const [load, setLoad] = useState(text(typed.amount));
  const [unit, setUnit] = useState<WeightUnit>(typed.unit);
  const [reps, setReps] = useState(text(set.reps));
  const [seconds, setSeconds] = useState(text(set.durationSeconds));
  const [meters, setMeters] = useState(text(set.distanceMeters));
  const [count, setCount] = useState(text(set.count));
  const [value, setValue] = useState(text(set.value));
  const [kind, setKind] = useState<Kind>(set.kind ?? 'WORKING');
  const scale = useEffortScale();
  const saveSetting = useSaveSetting();
  const [rpe, setRpe] = useState<number | null>(set.rpe ?? null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    const dialog = ref.current;
    // Where a browser has no modal dialogs, it's shown open in place.
    if (dialog && !dialog.open) {
      if (dialog.showModal) dialog.showModal();
      else dialog.setAttribute('open', '');
    }
    return () => dialog?.close?.();
  }, []);

  const number = (raw: string): number | undefined | 'bad' => {
    if (raw.trim() === '') return undefined;
    const n = Number(raw.replace(',', '.'));
    return Number.isFinite(n) && n >= 0 ? n : 'bad';
  };

  // Changed on another device first: the dialog closes on what's saved now, and says so once
  // (FR-SYNC-05). Anything else stays open with why.
  const refused = (problem: unknown, fallback: string) => {
    if (changedElsewhere(problem)) return onChanged({ message: CHANGED_ELSEWHERE });
    setError(whyRefused(problem, fallback));
    setBusy(false);
  };

  async function save(event: FormEvent) {
    event.preventDefault();
    const figures = {
      loadEntered: q.has('WEIGHT') ? number(load) : undefined,
      reps: q.has('REPS') ? number(reps) : undefined,
      durationSeconds: q.has('TIME') ? number(seconds) : undefined,
      distanceMeters: q.has('DISTANCE') ? number(meters) : undefined,
      count: q.has('COUNT') ? number(count) : undefined,
      value: q.has('NUMBER') ? number(value) : undefined,
    };
    if (Object.values(figures).includes('bad')) {
      setError('Use numbers of 0 or more.');
      return;
    }
    const body = Object.fromEntries(Object.entries(figures).filter(([, v]) => v !== undefined)) as Record<
      string,
      number
    >;
    // The weight is sent as typed, in the set's unit; a new unit alone relabels it, the number stays.
    const shown: Record<string, unknown> = { ...set, loadEntered: typed.amount };
    const relabelled = q.has('WEIGHT') && unit !== typed.unit;
    const effortChanged = rpe !== (set.rpe ?? null);
    const same =
      Object.entries(body).every(([key, v]) => shown[key] === v) &&
      !relabelled &&
      kind === (set.kind ?? 'WORKING') &&
      !effortChanged;
    if (same) {
      onClose();
      return;
    }
    setBusy(true);
    try {
      await ok(
        api.PATCH('/api/v1/sets/{id}', {
          params: { path: { id: set.id } },
          body: {
            ...body,
            ...(relabelled ? { unit } : {}),
            ...(kind === (set.kind ?? 'WORKING') ? {} : { kind }),
            ...(!effortChanged ? {} : rpe == null ? { clearRpe: true } : { rpe }),
            ...madeFrom(set),
          },
        }),
      );
      onChanged({ message: `Set saved · ${context.exerciseName}`, undo: restoreOf(set, typed) });
    } catch (problem) {
      refused(problem, 'The set couldn’t be saved.');
    }
  }

  async function remove() {
    setBusy(true);
    try {
      await ok(api.DELETE('/api/v1/sets/{id}', { params: { path: { id: set.id }, query: madeFrom(set) } }));
      onChanged({
        message: `Set deleted · ${context.exerciseName}`,
        undo: () =>
          ok(
            api.POST('/api/v1/workouts/{id}/sets', {
              params: { path: { id: set.workoutId } },
              body: {
                id: set.id,
                workoutExerciseId: set.workoutExerciseId!,
                setNo: set.setNo ?? 1,
                kind: set.kind ?? undefined,
                loadEntered: typed.amount ?? undefined,
                ...(typed.amount != null ? { unit: typed.unit } : {}),
                reps: set.reps ?? undefined,
                durationSeconds: set.durationSeconds ?? undefined,
                distanceMeters: set.distanceMeters ?? undefined,
                count: set.count ?? undefined,
                value: set.value ?? undefined,
                rpe: set.rpe ?? undefined,
              },
            }),
          ),
      });
    } catch (problem) {
      refused(problem, 'The set couldn’t be deleted.');
    }
  }

  const field = (label: string, raw: string, onChange: (v: string) => void, suffix?: ReactNode) => (
    <label className={styles.field}>
      <span className="caption muted">{label}</span>
      <span className={styles.inputRow}>
        <input
          className={styles.input}
          inputMode="decimal"
          value={raw}
          onChange={(e) => onChange(e.target.value)}
          aria-label={label}
        />
        {suffix && <span className="muted">{suffix}</span>}
      </span>
    </label>
  );

  return (
    <dialog
      ref={ref}
      className={styles.dialog}
      aria-labelledby={`${id}-title`}
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
    >
      <form onSubmit={save}>
        <h2 id={`${id}-title`} className={styles.title}>
          Set {set.setNo ?? ''} · {context.exerciseName}
        </h2>
        <p className="caption muted">
          {[
            context.where,
            withEffort(setFigures(context.records, set, context.unit, context.weightUnit), set.rpe, scale),
          ]
            .filter(Boolean)
            .join(' · ')}
        </p>
        <div className={styles.fields}>
          {q.has('WEIGHT') &&
            field(
              'Weight',
              load,
              setLoad,
              // Relabels a set typed in the wrong unit: 65 kg becomes 65 lb (FR-TRN-49).
              <select
                className={styles.unitSelect}
                aria-label="Logged in"
                title="Changes the unit, not the number"
                value={unit}
                onChange={(e) => setUnit(e.target.value as WeightUnit)}
              >
                {(['KG', 'LB'] as const).map((u) => (
                  <option key={u} value={u}>
                    {symbol(u)}
                  </option>
                ))}
              </select>,
            )}
          {q.has('REPS') && field('Reps', reps, setReps)}
          {q.has('TIME') && field('Time', seconds, setSeconds, 'seconds')}
          {q.has('DISTANCE') && field('Distance', meters, setMeters, 'm')}
          {q.has('COUNT') && field('Count', count, setCount)}
          {q.has('NUMBER') && field(context.unit || 'Value', value, setValue)}
          {weights && (
            <label className={styles.field}>
              <span className="caption muted">Kind</span>
              <select className={styles.input} value={kind} onChange={(e) => setKind(e.target.value as Kind)}>
                {KINDS.map((k) => (
                  <option key={k.value} value={k.value}>
                    {k.label}
                  </option>
                ))}
              </select>
            </label>
          )}
          <EffortField
            rpe={rpe}
            scale={scale}
            onChange={setRpe}
            onScale={(next) => saveSetting.mutate({ key: 'training.effortScale', value: next })}
          />
        </div>
        {error && (
          <p role="alert" className={styles.error}>
            {error}
          </p>
        )}
        <div className={styles.actions}>
          <Button type="button" variant="ghost" disabled={busy || !set.workoutExerciseId} onClick={remove}>
            Delete set
          </Button>
          {context.openSession && (
            <Button
              type="button"
              variant="ghost"
              onClick={() => {
                onClose();
                context.openSession!();
              }}
            >
              Open the session
            </Button>
          )}
          <span className={styles.grow} />
          <Button type="button" variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" variant="primary" disabled={busy}>
            {busy ? 'Saving…' : 'Save'}
          </Button>
        </div>
      </form>
    </dialog>
  );
}

/**
 * A set's effort (FR-TRN-12), optional: RPE, or reps in reserve, as the account chooses. The
 * choice of scale is kept for the phone too. Stored as RPE either way.
 */
function EffortField({
  rpe,
  scale,
  onChange,
  onScale,
}: {
  rpe: number | null;
  scale: EffortScale;
  onChange: (rpe: number | null) => void;
  onScale: (scale: EffortScale) => void;
}) {
  const label = scale === 'rir' ? 'Reps left' : 'Effort (RPE)';
  const current = rpe == null ? '' : String(fromRpe(rpe, scale));
  const choices = EFFORT_CHOICES[scale];
  return (
    <div className={styles.field}>
      <span className="caption muted">
        {label}{' '}
        <button
          type="button"
          className={styles.scaleSwitch}
          onClick={() => onScale(scale === 'rir' ? 'rpe' : 'rir')}
        >
          {scale === 'rir' ? 'use RPE' : 'use reps left'}
        </button>
      </span>
      <select
        className={styles.input}
        value={current}
        aria-label={label}
        onChange={(e) => onChange(e.target.value === '' ? null : toRpe(Number(e.target.value), scale))}
      >
        <option value="">–</option>
        {current !== '' && !choices.includes(Number(current)) && <option value={current}>{current}</option>}
        {choices.map((v) => (
          <option key={v} value={String(v)}>
            {v}
          </option>
        ))}
      </select>
    </div>
  );
}
