import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { scaleLinear, scaleTime } from 'd3-scale';
import { line } from 'd3-shape';
import type { components } from '../../api/schema';
import { usePanel } from '../../shell/panel';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { equipmentLabel, useExercises, type Exercise } from '../library/data';
import { MergePicker, useMerge } from '../library/ExerciseMerge';
import { useEffortScale, useExercisePage } from './data';
import { exercisePath } from './exercisePath';
import {
  arrowPercent,
  isWeightAndReps,
  load,
  longDay,
  set,
  setFigures,
  shortDay,
  volume,
  withEffort,
} from './format';
import { useSetEditor, type SetContext } from './SetEditor';
import editorStyles from './SetEditor.module.css';
import styles from './Train.module.css';
import { loadIn, symbol, unitOf, volumeIn, type WeightUnit } from './units';
import { WeightUnitChoice } from './WeightUnitChoice';
import { WorkoutDetails } from './WorkoutDetails';

type Period = '3m' | '1y' | 'all';
type HistorySet = components['schemas']['HistorySet'];
type ExerciseSession = components['schemas']['ExerciseSession'];

const PERIODS: { value: Period; label: string }[] = [
  { value: '3m', label: '3 months' },
  { value: '1y', label: '1 year' },
  { value: 'all', label: 'All' },
];

function fromDay(period: Period): string | null {
  if (period === 'all') return null;
  const day = new Date();
  if (period === '3m') day.setMonth(day.getMonth() - 3);
  else day.setFullYear(day.getFullYear() - 1);
  return `${day.getFullYear()}-${String(day.getMonth() + 1).padStart(2, '0')}-${String(day.getDate()).padStart(2, '0')}`;
}

/**
 * An exercise's page (FR-TRN-47, D61): its records, each opening the set that made it; its top load
 * over time; most reps at each weight; and every session it was done in, newest first, with every
 * set a button that opens the set's editor (FR-TRN-48). Merge sits at the top; its settings are
 * edited in Libraries → Exercises.
 */
export default function ExercisePage() {
  const { id = '' } = useParams();
  const navigate = useNavigate();
  const panel = usePanel();
  const exercises = useExercises();
  const [period, setPeriod] = useState<Period>('all');
  const report = useExercisePage(id, fromDay(period));
  const editor = useSetEditor();
  const [picking, setPicking] = useState(false);
  const merging = useMerge((kept) => {
    if (kept !== id) void navigate(exercisePath(kept), { replace: true });
  });
  const item = exercises.data?.find((e) => e.id === id);
  const name = item?.name ?? report.data?.name ?? 'Exercise';
  const records = report.data?.quantities ?? item?.records;
  const weights = isWeightAndReps(records);
  // Its records, chart and volumes show in its own unit (FR-TRN-49); sets as typed.
  const unit = unitOf(report.data?.weightUnit ?? item?.weightUnit);
  const kg = symbol(unit);

  const openSession = (workoutId: string, label: string) =>
    panel.showDetails({ key: `workout:${workoutId}`, label, content: <WorkoutDetails id={workoutId} /> });
  const context = (session?: ExerciseSession): SetContext => ({
    exerciseName: name,
    records,
    unit: item?.unit,
    weightUnit: unit,
    where: session
      ? [longDay(session.occurredOn), session.sessionName].filter(Boolean).join(' · ')
      : undefined,
    openSession: session?.workoutId
      ? () => openSession(session.workoutId!, session.sessionName ?? 'Session')
      : undefined,
  });
  const history = report.data?.history ?? [];
  const sessionOf = (workoutId?: string | null) => history.find((h) => h.workoutId === workoutId);
  // A set by its id, from the sessions shown, to open from a record.
  const openSet = (setId?: string | null, workoutId?: string | null) => {
    const session = sessionOf(workoutId);
    const found = session?.sets?.find((s) => s.id === setId);
    if (found && session) editSet(found, session);
  };
  const editSet = (s: HistorySet, session: ExerciseSession) =>
    editor.edit(
      {
        id: s.id!,
        workoutId: session.workoutId!,
        workoutExerciseId: s.workoutExerciseId,
        setNo: s.setNo,
        kind: s.kind,
        loadEntered: s.loadEntered,
        enteredAmount: s.enteredAmount,
        enteredUnit: s.enteredUnit,
        reps: s.reps,
        durationSeconds: s.durationSeconds,
        distanceMeters: s.distanceMeters,
        count: s.count,
        value: s.value,
        rpe: s.rpe,
        version: s.version,
      },
      context(session),
    );

  return (
    <Page
      title={name}
      context={
        <span className="muted">
          <Link to="/you/libraries?tab=exercises" className={styles.linkButton}>
            Exercises
          </Link>
          {item && ` · ${[equipmentLabel(item.equipment), ...(item.aliases ?? [])].join(' · ')}`}
        </span>
      }
      actions={
        item && (
          <>
            {weights && report.data && (
              <WeightUnitChoice
                exerciseId={id}
                exerciseName={name}
                unit={unit}
                own={report.data.ownWeightUnit ?? null}
                setsIn={{ KG: report.data.setsInKg ?? 0, LB: report.data.setsInLb ?? 0 }}
              />
            )}
            <Button variant="ghost" onClick={() => setPicking(true)}>
              Merge with another…
            </Button>
          </>
        )
      }
    >
      {report.isPending ? (
        <GlassCard aria-busy="true">Loading the exercise…</GlassCard>
      ) : report.isError ? (
        <GlassCard>This exercise couldn’t load.</GlassCard>
      ) : (
        <div className={styles.exercisePage}>
          {weights && report.data.records?.heaviestLoad != null && (
            <GlassCard>
              <dl className={styles.figures}>
                <Record
                  label="Heaviest"
                  value={`${load(loadIn(report.data.records.heaviestLoad, unit))} ${kg}`}
                  on={report.data.records.heaviestSet?.occurredOn}
                  onOpen={() =>
                    openSet(
                      report.data.records?.heaviestSet?.setId,
                      report.data.records?.heaviestSet?.workoutId,
                    )
                  }
                />
                <Record
                  label="Best e1RM"
                  value={`${load(Math.round(volumeIn(report.data.records.bestE1rm ?? 0, unit) ?? 0))} ${kg}`}
                  on={report.data.records.bestE1rmSet?.occurredOn}
                  onOpen={() =>
                    openSet(
                      report.data.records?.bestE1rmSet?.setId,
                      report.data.records?.bestE1rmSet?.workoutId,
                    )
                  }
                />
                <Record
                  label="Best session"
                  value={`${volume(volumeIn(report.data.records.bestVolume, unit))} ${kg}`}
                  on={report.data.records.bestVolumeOn}
                  onOpen={() => {
                    const workoutId = report.data.records?.bestVolumeWorkoutId;
                    if (workoutId) openSession(workoutId, sessionOf(workoutId)?.sessionName ?? 'Session');
                  }}
                />
              </dl>
              {(report.data.stallWeeks ?? 0) > 0 && (
                <p className={styles.stallNote}>
                  No new best for {report.data.stallWeeks} week{report.data.stallWeeks === 1 ? '' : 's'}
                </p>
              )}
            </GlassCard>
          )}
          {weights && (
            <GlassCard>
              <div className={styles.cardHead}>
                <h2 className="label">Over time · {kg}</h2>
                <Segmented
                  label="Period"
                  size="small"
                  segments={PERIODS}
                  value={period}
                  onChange={setPeriod}
                />
              </div>
              <TopLoadChart
                points={history.map((h) => ({
                  day: h.occurredOn ?? '',
                  value: loadIn(h.topLoad, unit) ?? 0,
                }))}
              />
              {history.filter((h) => (h.topLoad ?? 0) > 0).length < 2 && (
                <p className="caption muted">Two sessions make a line.</p>
              )}
            </GlassCard>
          )}
          {weights && (report.data.records?.mostRepsAtLoad ?? []).length > 0 && (
            <GlassCard>
              <h2 className="label">Most reps at a weight</h2>
              <div className={styles.setButtons}>
                {report.data.records!.mostRepsAtLoad!.slice(0, 8).map((m) => (
                  <button
                    key={`${m.load}-${m.reps}`}
                    type="button"
                    className={editorStyles.setButton}
                    disabled={!m.setId}
                    onClick={() => openSet(m.setId, m.workoutId)}
                  >
                    {set(loadIn(m.load, unit), m.reps)} · {shortDay(m.occurredOn)}
                  </button>
                ))}
              </div>
            </GlassCard>
          )}
          <GlassCard>
            <div className={styles.cardHead}>
              <h2 className="label">Sessions · {history.length}</h2>
              {history.length > 0 && <span className="caption muted">Click a set to change it</span>}
            </div>
            {history.length === 0 ? (
              <p className="muted">Not done yet</p>
            ) : (
              <SessionsTable
                exercise={item}
                weightUnit={unit}
                name={name}
                records={records}
                history={history}
                recordSets={
                  new Set(
                    [report.data.records?.heaviestSet?.setId, report.data.records?.bestE1rmSet?.setId].filter(
                      (s): s is string => !!s,
                    ),
                  )
                }
                onSession={(h) => openSession(h.workoutId!, h.sessionName ?? 'Session')}
                onSet={editSet}
              />
            )}
          </GlassCard>
        </div>
      )}
      {picking && item && (
        <MergePicker
          from={item}
          exercises={exercises.data ?? []}
          onCancel={() => setPicking(false)}
          onPick={(other) => {
            setPicking(false);
            merging.merge([item, other]);
          }}
        />
      )}
      {merging.ui}
      {editor.ui}
    </Page>
  );
}

function Record({
  label,
  value,
  on,
  onOpen,
}: {
  label: string;
  value: string;
  on?: string | null;
  onOpen: () => void;
}) {
  return (
    <div>
      <dt className="label">{label}</dt>
      <dd>{value}</dd>
      {on && (
        <dd>
          <button
            type="button"
            className={styles.linkButton}
            onClick={onOpen}
            aria-label={`${label}, ${longDay(on)}. Open`}
          >
            {shortDay(on)} ›
          </button>
        </dd>
      )}
    </div>
  );
}

function SessionsTable({
  exercise,
  weightUnit,
  name,
  records,
  history,
  recordSets,
  onSession,
  onSet,
}: {
  exercise?: Exercise;
  weightUnit: WeightUnit;
  name: string;
  records: readonly string[] | null | undefined;
  history: ExerciseSession[];
  recordSets: Set<string>;
  onSession: (session: ExerciseSession) => void;
  onSet: (set: HistorySet, session: ExerciseSession) => void;
}) {
  const weights = isWeightAndReps(records);
  const scale = useEffortScale();
  const oldestFirst = [...history].sort((a, b) => (a.occurredOn ?? '').localeCompare(b.occurredOn ?? ''));
  const rows = oldestFirst
    .map((h, i) => {
      const before = oldestFirst[i - 1]?.volume;
      const change = weights && before && h.volume != null ? (h.volume / before - 1) * 100 : null;
      return { h, change };
    })
    .reverse();
  return (
    <table className={styles.setTable}>
      <thead>
        <tr>
          <th scope="col">Date</th>
          <th scope="col">Session</th>
          <th scope="col">Sets</th>
          {weights && (
            <th scope="col" className={styles.num}>
              Volume, {symbol(weightUnit)}
            </th>
          )}
        </tr>
      </thead>
      <tbody>
        {rows.map(({ h, change }) => (
          <tr key={h.workoutId}>
            <td>{shortDay(h.occurredOn)}</td>
            <td>
              <button type="button" className={styles.linkButton} onClick={() => onSession(h)}>
                {[h.sessionName, h.weekNo != null ? `Wk ${h.weekNo}` : null].filter(Boolean).join(' · ')}
              </button>
            </td>
            <td>
              <div className={styles.setButtons}>
                {(h.sets ?? []).map((s) => {
                  const figures = withEffort(
                    setFigures(records, s, exercise?.unit, weightUnit),
                    s.rpe,
                    scale,
                  );
                  return (
                    <button
                      key={s.id}
                      type="button"
                      className={[
                        editorStyles.setButton,
                        s.kind === 'WARMUP' ? editorStyles.warmUp : '',
                        recordSets.has(s.id ?? '') ? editorStyles.record : '',
                      ]
                        .filter(Boolean)
                        .join(' ')}
                      aria-label={`Set ${s.setNo} of ${name}, ${figures}. Edit`}
                      onClick={() => onSet(s, h)}
                    >
                      {figures}
                    </button>
                  );
                })}
              </div>
            </td>
            {weights && (
              <td className={styles.num}>
                {volume(volumeIn(h.volume, weightUnit))}
                {change != null && <span className="caption muted"> {arrowPercent(change)}</span>}
              </td>
            )}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

const WIDTH = 320;
const HEIGHT = 110;
const PAD = { top: 10, right: 8, bottom: 18, left: 34 };

/** The heaviest working load of each session, as a small line. */
function TopLoadChart({ points }: { points: { day: string; value: number }[] }) {
  const data = points
    .map((p) => ({ date: new Date(`${p.day}T00:00:00`), value: p.value }))
    .filter((p) => !Number.isNaN(p.date.getTime()) && p.value > 0)
    .sort((a, b) => a.date.getTime() - b.date.getTime());
  if (data.length < 2) return null;
  const x = scaleTime()
    .domain([data[0]!.date, data[data.length - 1]!.date])
    .range([PAD.left, WIDTH - PAD.right]);
  const values = data.map((d) => d.value);
  const y = scaleLinear()
    .domain([Math.min(...values), Math.max(...values)])
    .nice(4)
    .range([HEIGHT - PAD.bottom, PAD.top]);
  const path = line<(typeof data)[number]>()
    .x((d) => x(d.date))
    .y((d) => y(d.value))(data);
  const first = data[0]!;
  const last = data[data.length - 1]!;
  return (
    <figure className={styles.miniChart}>
      <svg
        viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
        role="img"
        aria-label={`Top load from ${load(first.value)} kg to ${load(last.value)} kg over ${data.length} sessions`}
      >
        {y.ticks(3).map((tick) => (
          <g key={tick}>
            <line
              x1={PAD.left}
              x2={WIDTH - PAD.right}
              y1={y(tick)}
              y2={y(tick)}
              className={styles.gridLine}
            />
            <text
              x={PAD.left - 6}
              y={y(tick)}
              className={styles.axisText}
              textAnchor="end"
              dominantBaseline="middle"
            >
              {load(tick)}
            </text>
          </g>
        ))}
        <path d={path ?? undefined} className={styles.loadLine} />
        {data.map((d) => (
          <circle key={d.date.getTime()} cx={x(d.date)} cy={y(d.value)} r="2.5" className={styles.loadDot} />
        ))}
        <text x={PAD.left} y={HEIGHT - 4} className={styles.axisText}>
          {shortDay(first.date.toISOString())}
        </text>
        <text x={WIDTH - PAD.right} y={HEIGHT - 4} className={styles.axisText} textAnchor="end">
          {shortDay(last.date.toISOString())}
        </text>
      </svg>
      <figcaption className="caption muted">Top load per session, kg</figcaption>
    </figure>
  );
}
