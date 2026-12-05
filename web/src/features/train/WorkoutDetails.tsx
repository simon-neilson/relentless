import { useQueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';
import { Link } from 'react-router';
import { ApiError } from '../../api/client';
import type { ExerciseView, WorkoutView } from '../../api/types';
import { exercisePath } from './exercisePath';
import { StatusChip } from '../../ui/StatusChip';
import {
  isWeightAndReps,
  load,
  loadText,
  longDay,
  minutesBetween,
  percent,
  setFigures,
  volumeText,
  withEffort,
} from './format';
import styles from './Train.module.css';
import { useEffortScale, useWorkout } from './data';
import { SessionManage } from './SessionManage';
import { recordsWeight, useSessionCatalog } from './sessionMenu';
import { useSetEditor, type SetContext } from './SetEditor';
import editorStyles from './SetEditor.module.css';
import { symbol, unitOf, useGymUnit, volumeIn, type WeightUnit } from './units';

const KIND: Record<string, string> = { WARMUP: 'Warm-up', WORKING: 'Working', DROP: 'Drop set' };

/**
 * A session in the side panel: its totals against last time, then every exercise's sets. A session
 * whose type records no weight, such as study, shows its minutes and its type's own totals instead
 * of volume (FR-TRN-40). Session totals show in the gym default, an exercise's in its own unit, and
 * each set as typed (FR-TRN-49).
 */
export function WorkoutDetails({ id }: { id: string }) {
  const workout = useWorkout(id);
  const catalog = useSessionCatalog();
  const editor = useSetEditor();
  const gym = useGymUnit();
  const client = useQueryClient();
  const gone = workout.error instanceof ApiError && workout.error.status === 404;
  useEffect(() => {
    // Removed or merged since the list was read (on the phone, say): read the lists again.
    if (gone) {
      void client.invalidateQueries({
        queryKey: ['train'],
        predicate: (query) => query.queryKey[1] !== 'workout',
      });
    }
  }, [gone, client]);
  if (workout.isPending) return <p className="muted">Loading the session…</p>;
  if (gone)
    return <p className="muted">This session isn’t there any more. It may have been removed or merged.</p>;
  if (workout.isError) return <p className="muted">This session couldn’t load.</p>;
  const view = workout.data;
  const minutes = view.summary?.durationMinutes ?? minutesBetween(view.startedAt, view.endedAt);
  const weights =
    (view.exercises ?? []).some((e) => isWeightAndReps(e.records)) ||
    recordsWeight(catalog.data, view.sessionTypeId);
  const change =
    weights && view.previousVolume && view.previousVolume > 0
      ? ((view.volume ?? 0) / view.previousVolume - 1) * 100
      : null;
  const headline = view.summary?.headline;

  return (
    <div className={styles.details}>
      <header>
        <h2 className={styles.detailsTitle}>{view.name}</h2>
        <p className="muted">
          {longDay(view.occurredOn)}
          {view.weekNo != null && ` · week ${view.weekNo}`}
          {minutes != null && ` · ${minutes} min`}
        </p>
      </header>
      {view.status === 'ACTIVE' && <StatusChip tone="muted">Under way on your phone</StatusChip>}
      <dl className={styles.figures}>
        {weights ? (
          <>
            <div>
              <dt className="label">Volume</dt>
              <dd>{volumeText(view.volume, gym)}</dd>
            </div>
            <div>
              <dt className="label">Last time</dt>
              <dd>{view.previousVolume == null ? 'None yet' : volumeText(view.previousVolume, gym)}</dd>
            </div>
          </>
        ) : (
          <>
            <div>
              <dt className="label">Time</dt>
              <dd>{minutes == null ? '–' : `${minutes} min`}</dd>
            </div>
            {headline?.value != null && (
              <div>
                <dt className="label">{headline.name}</dt>
                <dd>
                  {load(headline.value)} {headline.unit}
                </dd>
              </div>
            )}
          </>
        )}
        {(weights || (view.setsPlanned ?? 0) > 0) && (
          <div>
            <dt className="label">Sets</dt>
            <dd>
              {view.setsDone ?? 0} of {view.setsPlanned ?? 0}
            </dd>
          </div>
        )}
        {view.summary?.activeKcal != null && (
          <div>
            <dt className="label">Active</dt>
            <dd>{view.summary.activeKcal} kcal</dd>
          </div>
        )}
      </dl>
      {change != null && (
        <StatusChip tone={change >= 0 ? 'good' : 'warn'}>
          {change >= 0 ? 'Beat last time' : 'Short of last time'} · {percent(change)}
        </StatusChip>
      )}
      {(view.summary?.records?.length ?? 0) > 0 && (
        <section aria-labelledby={`records-${id}`}>
          <h3 id={`records-${id}`} className="label">
            Personal records · {view.summary!.records!.length}
          </h3>
          <ul className={styles.plainList}>
            {view.summary!.records!.map((record, index) => (
              <li key={index}>{recordText(record, view, gym)}</li>
            ))}
          </ul>
        </section>
      )}
      {(view.exercises ?? []).map((exercise) => (
        <ExerciseSets
          key={exercise.id}
          workout={view}
          exercise={exercise}
          onSet={(set) =>
            editor.edit(
              {
                id: set.id!,
                workoutId: view.id!,
                workoutExerciseId: exercise.id,
                setNo: set.setNo,
                kind: set.kind,
                loadEntered: set.loadEntered,
                enteredAmount: set.enteredAmount,
                enteredUnit: set.enteredUnit,
                reps: set.reps,
                durationSeconds: set.durationSeconds,
                distanceMeters: set.distanceMeters,
                count: set.count,
                value: set.value,
                rpe: set.rpe,
                version: set.version,
              },
              {
                exerciseName: exercise.name ?? 'Exercise',
                records: exercise.records,
                unit: exercise.unit,
                weightUnit: unitOf(exercise.weightUnit),
                where: [longDay(view.occurredOn), view.name].filter(Boolean).join(' · '),
              } satisfies SetContext,
            )
          }
        />
      ))}
      {editor.ui}
      {view.notes && <p className={styles.selectable}>{view.notes}</p>}
      <SessionManage key={`${view.id}:${view.name}:${view.startedAt}:${view.endedAt}`} view={view} />
    </div>
  );
}

type DoneSet = NonNullable<ExerciseView['sets']>[number];

/** An exercise's done sets; each set's figures open its editor (FR-TRN-48), and its name its page. */
function ExerciseSets({
  workout,
  exercise,
  onSet,
}: {
  workout: WorkoutView;
  exercise: ExerciseView;
  onSet: (set: DoneSet) => void;
}) {
  const sets = (exercise.sets ?? []).filter((s) => s.done);
  const scale = useEffortScale();
  const unit = unitOf(exercise.weightUnit);
  const kg = symbol(unit);
  const figures = (s: DoneSet) =>
    withEffort(setFigures(exercise.records, s, exercise.unit, unit), s.rpe, scale);
  // Kind, volume and ± kg are for weight and reps; any other set shows its own figures (FR-TRN-40).
  const weights = isWeightAndReps(exercise.records);
  return (
    <section className={styles.exerciseBlock} aria-label={exercise.name}>
      <header className={styles.exerciseBlockHead}>
        <h3>
          {exercise.exerciseId ? (
            <Link to={exercisePath(exercise.exerciseId)} className={styles.linkButton}>
              {exercise.name}
            </Link>
          ) : (
            exercise.name
          )}
        </h3>
        {weights && (
          <span className="muted">
            {volumeText(exercise.volume, unit)}
            {exercise.previousVolume != null && ` · last ${volumeText(exercise.previousVolume, unit)}`}
          </span>
        )}
      </header>
      {sets.length === 0 ? (
        <p className="caption muted">No sets done</p>
      ) : (
        <table className={styles.setTable}>
          <thead>
            <tr>
              <th scope="col">Set</th>
              {weights && <th scope="col">Kind</th>}
              <th scope="col" className={styles.num}>
                {weights ? `${kg} × reps` : 'Done'}
              </th>
              {weights && (
                <th scope="col" className={styles.num}>
                  ± {kg}
                </th>
              )}
            </tr>
          </thead>
          <tbody>
            {sets.map((s) => (
              <tr key={s.setNo}>
                <td>{s.setNo}</td>
                {weights && <td>{KIND[s.kind ?? 'WORKING'] ?? ''}</td>}
                <td className={styles.num}>
                  {s.id && workout.status !== 'ACTIVE' ? (
                    <button
                      type="button"
                      className={editorStyles.setButton}
                      aria-label={`Set ${s.setNo} of ${exercise.name}, ${figures(s)}. Edit`}
                      onClick={() => onSet(s)}
                    >
                      {figures(s)}
                    </button>
                  ) : (
                    figures(s)
                  )}
                </td>
                {weights && <td className={styles.num}>{signed(volumeIn(s.volumeChange, unit))}</td>}
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}

function signed(kg: number | null | undefined): string {
  if (kg == null) return '–';
  const rounded = Math.round(kg);
  return rounded >= 0 ? `+${rounded}` : `−${Math.abs(rounded)}`;
}

type PersonalRecord = NonNullable<NonNullable<WorkoutView['summary']>['records']>[number];

/** A record, worked out in kg, in its exercise's unit; a session's in the gym default. */
function recordText(record: PersonalRecord, workout: WorkoutView, gym: WeightUnit): string {
  const name = record.exerciseName ?? 'Session';
  const exercise = workout.exercises?.find((e) => e.exerciseId === record.exerciseId);
  const unit = exercise ? unitOf(exercise.weightUnit) : gym;
  switch (record.kind) {
    case 'HEAVIEST_LOAD':
      return `${name} · heaviest yet, ${loadText(record.value, unit)}`;
    case 'BEST_E1RM':
      return `${name} · best estimated one-rep max, ${Math.round(volumeIn(record.value ?? 0, unit) ?? 0)} ${symbol(unit)}`;
    case 'MOST_REPS_AT_LOAD':
      return `${name} · most reps at ${loadText(record.atLoad, unit)}, ${record.value}`;
    case 'EXERCISE_VOLUME':
      return `${name} · most volume in a session, ${volumeText(record.value, unit)}`;
    case 'SESSION_VOLUME':
      return `Most volume in a session, ${volumeText(record.value, gym)}`;
    default:
      return name;
  }
}
