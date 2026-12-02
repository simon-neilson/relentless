import type { ExerciseView, WorkoutView } from '../../api/types';
import { StatusChip } from '../../ui/StatusChip';
import { longDay, minutesBetween, percent, set, volume } from './format';
import styles from './Train.module.css';
import { useWorkout } from './data';

const KIND: Record<string, string> = { WARMUP: 'Warm-up', WORKING: 'Working', DROP: 'Drop set' };

/** A session in the side panel: its totals against last time, then every exercise's sets. */
export function WorkoutDetails({ id }: { id: string }) {
  const workout = useWorkout(id);
  if (workout.isPending) return <p className="muted">Loading the session…</p>;
  if (workout.isError) return <p className="muted">This session couldn’t load.</p>;
  const view = workout.data;
  const minutes = view.summary?.durationMinutes ?? minutesBetween(view.startedAt, view.endedAt);
  const change =
    view.previousVolume && view.previousVolume > 0
      ? ((view.volume ?? 0) / view.previousVolume - 1) * 100
      : null;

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
        <div>
          <dt className="label">Volume</dt>
          <dd>{volume(view.volume)} kg</dd>
        </div>
        <div>
          <dt className="label">Last time</dt>
          <dd>{view.previousVolume == null ? 'None yet' : `${volume(view.previousVolume)} kg`}</dd>
        </div>
        <div>
          <dt className="label">Sets</dt>
          <dd>
            {view.setsDone ?? 0} of {view.setsPlanned ?? 0}
          </dd>
        </div>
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
              <li key={index}>{recordText(record)}</li>
            ))}
          </ul>
        </section>
      )}
      {(view.exercises ?? []).map((exercise) => (
        <ExerciseSets key={exercise.id} exercise={exercise} />
      ))}
      {view.notes && <p className={styles.selectable}>{view.notes}</p>}
    </div>
  );
}

function ExerciseSets({ exercise }: { exercise: ExerciseView }) {
  const sets = (exercise.sets ?? []).filter((s) => s.done);
  return (
    <section className={styles.exerciseBlock} aria-label={exercise.name}>
      <header className={styles.exerciseBlockHead}>
        <h3>{exercise.name}</h3>
        <span className="muted">
          {volume(exercise.volume)} kg
          {exercise.previousVolume != null && ` · last ${volume(exercise.previousVolume)} kg`}
        </span>
      </header>
      {sets.length === 0 ? (
        <p className="caption muted">No sets done</p>
      ) : (
        <table className={styles.setTable}>
          <thead>
            <tr>
              <th scope="col">Set</th>
              <th scope="col">Kind</th>
              <th scope="col" className={styles.num}>
                kg × reps
              </th>
              <th scope="col" className={styles.num}>
                ± kg
              </th>
            </tr>
          </thead>
          <tbody>
            {sets.map((s) => (
              <tr key={s.setNo}>
                <td>{s.setNo}</td>
                <td>{KIND[s.kind ?? 'WORKING'] ?? ''}</td>
                <td className={styles.num}>{set(s.loadEntered, s.reps)}</td>
                <td className={styles.num}>{signed(s.volumeChange)}</td>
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

function recordText(record: PersonalRecord): string {
  const name = record.exerciseName ?? 'Session';
  switch (record.kind) {
    case 'HEAVIEST_LOAD':
      return `${name} · heaviest yet, ${record.value} kg`;
    case 'BEST_E1RM':
      return `${name} · best estimated one-rep max, ${Math.round(record.value ?? 0)} kg`;
    case 'MOST_REPS_AT_LOAD':
      return `${name} · most reps at ${record.atLoad} kg, ${record.value}`;
    case 'EXERCISE_VOLUME':
      return `${name} · most volume in a session, ${volume(record.value)} kg`;
    case 'SESSION_VOLUME':
      return `Most volume in a session, ${volume(record.value)} kg`;
    default:
      return name;
  }
}
