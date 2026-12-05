import { useState, type FormEvent } from 'react';
import { Link, NavLink, useParams } from 'react-router';
import { Bar } from '../../ui/Bar';
import { Button } from '../../ui/Button';
import { GlassCard } from '../../ui/GlassCard';
import { Page } from '../../ui/Page';
import { Segmented } from '../../ui/Segmented';
import { addDays, formatDay, isoDate, parseIsoDate } from '../../lib/dates';
import { change, oneDp } from '../../lib/format';
import {
  load,
  loadText,
  longDay,
  minutesBetween,
  percent,
  setFigures,
  shortDay,
  typedSet,
  volume,
  volumeText,
} from '../train/format';
import { goalToGo } from '../today/Cards';
import { unitOf, volumeIn, type WeightUnit } from '../train/units';
import {
  defaultRange,
  sharingProblem,
  useLabelPerson,
  usePeople,
  usePersonBody,
  usePersonExercise,
  usePersonExercises,
  usePersonOverview,
  usePersonPlan,
  usePersonSession,
  usePersonSessions,
  weekWords,
  type PersonGoal,
  type PersonSessionItem,
  type PersonSet,
  type PersonTrend,
} from './data';
import settings from '../settings/Settings.module.css';
import styles from './Sharing.module.css';

const TABS = [
  { path: '', label: 'Overview' },
  { path: 'sessions', label: 'Sessions' },
  { path: 'exercises', label: 'Exercises' },
  { path: 'plan', label: 'Plan' },
  { path: 'body', label: 'Body' },
] as const;

const LEFT_OUT = 'excl. bodyweight exercises';

/**
 * One person's page, for their manager (SPEC FR-SHR-06): Overview, Sessions, Exercises, Plan and,
 * when shared, Body. Read-only everywhere: sets aren't buttons, and there's no editing, Ask the coach
 * or Add. Each tab has its own address. Nothing is kept once it's off screen (FR-SHR-07).
 */
export default function PersonPage() {
  const { shareId = '', tab = '', itemId } = useParams();
  const people = usePeople();
  const person = people.data?.people?.find((p) => p.shareId === shareId);
  const shares = person?.shares ?? [];
  const body = shares.includes('Body measurements');
  const name = person?.name ?? 'Someone';
  const since = person?.since ? formatDay(new Date(person.since)) : '';

  return (
    <Page
      title={name}
      context={
        <span className="muted">
          <Link className={styles.link} to="/people">
            People
          </Link>
          {person?.label && ` · ${person.label}`}
          {shares.length > 0 && ` · Shares ${shares.join(', ')}`}
          {since && ` · since ${since}`}
        </span>
      }
    >
      <nav className={styles.tabs} aria-label={`${name}’s pages`}>
        {TABS.filter((t) => t.path !== 'body' || body).map((t) => (
          <NavLink
            key={t.path}
            end={t.path === ''}
            to={`/people/${shareId}${t.path ? `/${t.path}` : ''}`}
            className={styles.tab}
          >
            {t.label}
          </NavLink>
        ))}
      </nav>
      {person && !person.endedAt && <PersonLabel shareId={shareId} label={person.label ?? ''} />}
      {tab === '' && <Overview shareId={shareId} />}
      {tab === 'sessions' &&
        (itemId ? <SessionDetail shareId={shareId} sessionId={itemId} /> : <Sessions shareId={shareId} />)}
      {tab === 'exercises' &&
        (itemId ? <ExerciseDetail shareId={shareId} exerciseId={itemId} /> : <Exercises shareId={shareId} />)}
      {tab === 'plan' && <Plan shareId={shareId} />}
      {tab === 'body' && <Body shareId={shareId} />}
    </Page>
  );
}

/** The manager's own label for the person (FR-SHR-06), which only they see. */
function PersonLabel({ shareId, label }: { shareId: string; label: string }) {
  const save = useLabelPerson();
  const [editing, setEditing] = useState(false);
  const [text, setText] = useState(label);
  if (!editing) {
    return (
      <div className={styles.row}>
        <Button
          variant="ghost"
          onClick={() => {
            setText(label);
            setEditing(true);
          }}
        >
          {label ? 'Change your label' : 'Add a label'}
        </Button>
      </div>
    );
  }
  return (
    <form
      className={styles.row}
      onSubmit={(e: FormEvent) => {
        e.preventDefault();
        save.mutate({ shareId, label: text.trim() }, { onSuccess: () => setEditing(false) });
      }}
    >
      <label className={settings.field}>
        <span className="label">Your label</span>
        <input
          className={settings.input}
          value={text}
          maxLength={60}
          autoFocus
          placeholder="Only you see it"
          onChange={(e) => setText(e.target.value)}
        />
      </label>
      <Button type="button" variant="ghost" onClick={() => setEditing(false)}>
        Cancel
      </Button>
      <Button type="submit" disabled={save.isPending}>
        Save
      </Button>
      {save.isError && <p className={settings.problem}>{sharingProblem(save.error)}</p>}
    </form>
  );
}

function Problem({ error }: { error: unknown }) {
  return <p className={settings.problem}>{sharingProblem(error)}</p>;
}

// ---- Overview ------------------------------------------------------------------------------------

function Overview({ shareId }: { shareId: string }) {
  const overview = usePersonOverview(shareId);
  if (overview.isError) return <Problem error={overview.error} />;
  const o = overview.data;
  if (!o) return null;
  const weeks = o.weeks ?? [];
  const most = Math.max(1, o.weeklyTarget ?? 0, ...weeks.map((w) => w.sessions ?? 0));
  const thisWeek = o.thisWeek ?? [];
  const start = parseIsoDate(o.weekStart);
  return (
    <div className={styles.grid}>
      <GlassCard className={styles.card} aria-labelledby="week-title">
        <h2 id="week-title">This week</h2>
        <p className="muted">{weekWords(thisWeek.length, o.weeklyTarget)}</p>
        {start && (
          <div className={styles.strip}>
            {Array.from({ length: 7 }, (_, i) => {
              const day = isoDate(addDays(start, i));
              const done = thisWeek.filter((s) => s.day === day);
              return (
                <div key={day} className={`${styles.stripDay} ${done.length ? styles.stripDone : ''}`}>
                  <span className="muted">{formatDay(addDays(start, i)).split(' ')[0]}</span>
                  <span>{done.map((s) => s.name).join(', ') || '·'}</span>
                </div>
              );
            })}
          </div>
        )}
        <div className={styles.weeks} aria-label="Sessions in each of the last 8 weeks">
          {weeks.map((w) => (
            <div key={w.weekStart} className={styles.week} title={`Week of ${shortDay(w.weekStart)}`}>
              <span>{w.sessions}</span>
              <span className={styles.weekBar} style={{ height: `${((w.sessions ?? 0) / most) * 70}%` }} />
            </div>
          ))}
        </div>
      </GlassCard>
      {o.block && (
        <GlassCard className={styles.card} aria-labelledby="block-title">
          <h2 id="block-title">{o.block.name}</h2>
          <p>
            Week {o.block.week} of {o.block.weeks}
          </p>
          <Bar
            value={(o.block.sessionsDone ?? 0) / Math.max(1, o.block.sessionsPlanned ?? 0)}
            label={`${o.block.sessionsDone} of ${o.block.sessionsPlanned} sessions done`}
          />
          <p className="caption muted">
            {o.block.sessionsDone} of {o.block.sessionsPlanned} sessions done
          </p>
        </GlassCard>
      )}
      {(o.goals ?? []).map((g) => (
        <GoalCard key={g.id} goal={g} />
      ))}
      <GlassCard className={styles.card} aria-labelledby="records-title">
        <h2 id="records-title">Latest records</h2>
        {(o.records ?? []).length === 0 ? (
          <p className="muted">None yet.</p>
        ) : (
          <ul className={styles.list}>
            {(o.records ?? []).map((r) => (
              <li key={`${r.sessionId}-${r.kind}-${r.exerciseId}`}>
                <span>
                  {r.exerciseName ?? 'Session volume'}
                  <span className="muted"> · {recordKind(r.kind)}</span>
                </span>
                <span>{recordFigure(r.kind, r.value, r.atLoad, unitOf(r.weightUnit))}</span>
              </li>
            ))}
          </ul>
        )}
      </GlassCard>
    </div>
  );
}

/** A record in the unit the person lifts in (FR-TRN-49): "143.5 lb", "8 reps at 135 lb". */
function recordFigure(
  kind: string | undefined,
  value: number | null | undefined,
  atLoad: number | null | undefined,
  unit: WeightUnit,
): string {
  switch (kind) {
    case 'MOST_REPS_AT_LOAD':
      return `${value} reps at ${loadText(atLoad, unit)}`;
    case 'HEAVIEST_LOAD':
    case 'BEST_E1RM':
      return loadText(value, unit);
    default:
      return volumeText(value, unit);
  }
}

function recordKind(kind: string | undefined): string {
  switch (kind) {
    case 'HEAVIEST_LOAD':
      return 'heaviest';
    case 'BEST_E1RM':
      return 'best estimated one-rep max';
    case 'MOST_REPS_AT_LOAD':
      return 'most reps';
    case 'EXERCISE_VOLUME':
      return 'best volume';
    default:
      return 'best volume';
  }
}

const STATUS: Record<string, string> = {
  DONE: 'Reached',
  ON_TRACK: 'On track',
  BEHIND: 'Behind',
  OFF_TRACK: 'Off track',
  TO_GO: 'To go',
  TOO_EARLY: 'Too early to tell',
  NO_DATA: 'No figures yet',
  PAUSED: 'Paused',
};

function GoalCard({ goal }: { goal: PersonGoal }) {
  const tone =
    goal.status === 'DONE' || goal.status === 'ON_TRACK'
      ? 'good'
      : goal.status === 'BEHIND' || goal.status === 'OFF_TRACK'
        ? 'warn'
        : 'muted';
  return (
    <GlassCard className={styles.card} aria-label={goal.name}>
      <h2>{goal.name}</h2>
      <p>
        {goal.value == null ? '–' : oneDp(goal.value)}{' '}
        <span className="muted">
          of {oneDp(goal.target)} {goal.unit}
        </span>
      </p>
      <Bar
        value={goal.progress ?? 0}
        tone={tone}
        severity={goal.severity}
        goal
        label={`${Math.round((goal.progress ?? 0) * 100)}%`}
      />
      <p className="caption muted">
        {goalToGo(goal) ? `${goalToGo(goal)} to go` : (STATUS[goal.status ?? ''] ?? '')}
        {goal.due && ` · by ${longDay(goal.due)}`}
        {goal.milestones && ` · ${goal.milestones.reached} of ${goal.milestones.count} milestones`}
      </p>
    </GlassCard>
  );
}

// ---- Sessions ------------------------------------------------------------------------------------

function Sessions({ shareId }: { shareId: string }) {
  const range = defaultRange();
  const [from, setFrom] = useState(isoDate(range.from));
  const [to, setTo] = useState(isoDate(range.to));
  const sessions = usePersonSessions(shareId, from, to);
  const list = sessions.data?.sessions ?? [];
  const total = list.reduce((sum, s) => sum + (s.volume ?? 0), 0);
  const unit = unitOf(sessions.data?.weightUnit);
  const leftOut = list.some((s) => s.bodyweightLeftOut);
  return (
    <GlassCard className={styles.card} aria-labelledby="sessions-title">
      <div className={styles.row}>
        <h2 id="sessions-title" className={styles.grow}>
          Sessions
        </h2>
        <label className={styles.row}>
          <span className="caption muted">From</span>
          <input
            className={settings.input}
            type="date"
            value={from}
            max={to}
            onChange={(e) => setFrom(e.target.value)}
          />
        </label>
        <label className={styles.row}>
          <span className="caption muted">To</span>
          <input
            className={settings.input}
            type="date"
            value={to}
            min={from}
            onChange={(e) => setTo(e.target.value)}
          />
        </label>
      </div>
      {sessions.isError && <Problem error={sessions.error} />}
      <p className="caption muted">
        {list.length} {list.length === 1 ? 'session' : 'sessions'} · {volumeText(total, unit)}
        {leftOut && ` ${LEFT_OUT}`}
      </p>
      {list.length > 0 && (
        <div className={styles.scroll}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th scope="col">Day</th>
                <th scope="col">Session</th>
                <th scope="col">Type</th>
                <th scope="col">Week</th>
                <th scope="col" className={styles.number}>
                  Minutes
                </th>
                <th scope="col" className={styles.number}>
                  Volume ({unit === 'LB' ? 'lb' : 'kg'})
                </th>
                <th scope="col" className={styles.number}>
                  Change
                </th>
              </tr>
            </thead>
            <tbody>
              {list.map((s) => (
                <SessionRow key={s.id} shareId={shareId} session={s} unit={unit} />
              ))}
            </tbody>
          </table>
        </div>
      )}
    </GlassCard>
  );
}

function SessionRow({
  shareId,
  session,
  unit,
}: {
  shareId: string;
  session: PersonSessionItem;
  unit: WeightUnit;
}) {
  const minutes = minutesBetween(session.startedAt, session.endedAt);
  const changeBy =
    session.volume != null && session.previousVolume
      ? (session.volume / session.previousVolume - 1) * 100
      : null;
  return (
    <tr>
      <td>{shortDay(session.day)}</td>
      <td>
        <Link className={styles.link} to={`/people/${shareId}/sessions/${session.id}`}>
          {session.name}
        </Link>
      </td>
      <td className="muted">{session.type ?? ''}</td>
      <td className="muted">{session.weekNo ?? ''}</td>
      <td className={styles.number}>{minutes ?? '–'}</td>
      <td className={styles.number}>
        {volume(volumeIn(session.volume, unit))}
        {session.bodyweightLeftOut && <span className={styles.note}> *</span>}
      </td>
      <td className={styles.number}>{percent(changeBy)}</td>
    </tr>
  );
}

function SessionDetail({ shareId, sessionId }: { shareId: string; sessionId: string }) {
  const detail = usePersonSession(shareId, sessionId);
  if (detail.isError) return <Problem error={detail.error} />;
  const d = detail.data;
  if (!d?.session) return null;
  const s = d.session;
  const minutes = minutesBetween(s.startedAt, s.endedAt);
  return (
    <div className={styles.grid}>
      <GlassCard className={styles.card} aria-labelledby="session-title">
        <h2 id="session-title">{s.name}</h2>
        <p className="muted">
          {longDay(s.day)}
          {s.type && ` · ${s.type}`}
          {s.weekNo != null && ` · week ${s.weekNo}`}
          {minutes != null && ` · ${minutes} min`}
        </p>
        <p>
          {volumeText(s.volume, unitOf(d.weightUnit))}{' '}
          <span className="muted">{percent(d.percentChange)}</span>
        </p>
        {s.bodyweightLeftOut && <p className={styles.note}>Volume {LEFT_OUT}.</p>}
        {d.headline && (
          <p>
            {d.headline.name}: {load(d.headline.value)} {d.headline.unit}
          </p>
        )}
        <Link className={styles.link} to={`/people/${shareId}/sessions`}>
          All sessions
        </Link>
      </GlassCard>
      {(d.exercises ?? []).map((e) => (
        <GlassCard key={e.exerciseId} className={styles.card} aria-label={e.name}>
          <h2>
            <Link className={styles.link} to={`/people/${shareId}/exercises/${e.exerciseId}`}>
              {e.name}
            </Link>
          </h2>
          <ol className={styles.list}>
            {(e.sets ?? []).map((set) => (
              <li key={set.setNo}>
                <span className="muted">
                  {set.setNo}
                  {set.kind && set.kind !== 'WORKING' ? ` · ${set.kind.toLowerCase()}` : ''}
                </span>
                <span>{setFigures(e.measures, set, e.unit, unitOf(e.weightUnit))}</span>
              </li>
            ))}
          </ol>
          <p className="caption muted">
            {e.bodyweightLeftOut
              ? `Volume left out: it counts bodyweight`
              : volumeText(e.volume, unitOf(e.weightUnit))}
          </p>
        </GlassCard>
      ))}
    </div>
  );
}

// ---- Exercises -----------------------------------------------------------------------------------

function Exercises({ shareId }: { shareId: string }) {
  const exercises = usePersonExercises(shareId);
  const list = exercises.data?.exercises ?? [];
  return (
    <GlassCard className={styles.card} aria-labelledby="exercises-title">
      <h2 id="exercises-title">Exercises</h2>
      {exercises.isError && <Problem error={exercises.error} />}
      {exercises.data && list.length === 0 && <p className="muted">No exercises in shared sessions yet.</p>}
      {list.length > 0 && (
        <div className={styles.scroll}>
          <table className={styles.table}>
            <thead>
              <tr>
                <th scope="col">Exercise</th>
                <th scope="col" className={styles.number}>
                  Sessions
                </th>
                <th scope="col">Last done</th>
                <th scope="col">Best set last time</th>
                <th scope="col" className={styles.number}>
                  Heaviest
                </th>
              </tr>
            </thead>
            <tbody>
              {list.map((e) => (
                <tr key={e.exerciseId}>
                  <td>
                    <Link className={styles.link} to={`/people/${shareId}/exercises/${e.exerciseId}`}>
                      {e.name}
                    </Link>
                  </td>
                  <td className={styles.number}>{e.sessions}</td>
                  <td>{shortDay(e.lastDone)}</td>
                  <td>{e.lastBest ? typedSet(e.lastBest) : '–'}</td>
                  <td className={styles.number}>
                    {e.bodyweightLeftOut || e.heaviestLoad == null
                      ? '–'
                      : loadText(e.heaviestLoad, unitOf(e.weightUnit))}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </GlassCard>
  );
}

function ExerciseDetail({ shareId, exerciseId }: { shareId: string; exerciseId: string }) {
  const exercise = usePersonExercise(shareId, exerciseId);
  if (exercise.isError) return <Problem error={exercise.error} />;
  const e = exercise.data;
  if (!e) return null;
  const r = e.records;
  const unit = unitOf(e.weightUnit);
  const history = [...(e.history ?? [])].reverse();
  return (
    <div className={styles.grid}>
      <GlassCard className={styles.card} aria-labelledby="exercise-title">
        <h2 id="exercise-title">{e.name}</h2>
        {e.bodyweightLeftOut ? (
          <p className={styles.note}>It counts bodyweight, so its records and volume stay private.</p>
        ) : r ? (
          <ul className={styles.list}>
            <li>
              <span className="muted">Heaviest</span>
              <span>{loadText(r.heaviestLoad, unit)}</span>
            </li>
            <li>
              <span className="muted">Best estimated one-rep max</span>
              <span>{loadText(r.bestE1rm, unit)}</span>
            </li>
            <li>
              <span className="muted">Best volume</span>
              <span>{volumeText(r.bestVolume, unit)}</span>
            </li>
          </ul>
        ) : null}
        <Link className={styles.link} to={`/people/${shareId}/exercises`}>
          All exercises
        </Link>
      </GlassCard>
      <GlassCard className={styles.card} aria-labelledby="history-title">
        <h2 id="history-title">History</h2>
        <ul className={styles.list}>
          {history.map((h) => (
            <li key={h.sessionId}>
              <span>
                <Link className={styles.link} to={`/people/${shareId}/sessions/${h.sessionId}`}>
                  {shortDay(h.day)}
                </Link>
                <span className="muted"> · {h.sessionName}</span>
              </span>
              <span>
                {(h.sets ?? []).map((s: PersonSet) => setFigures(e.measures, s, null, unit)).join(', ')}
              </span>
            </li>
          ))}
        </ul>
      </GlassCard>
    </div>
  );
}

// ---- Plan ----------------------------------------------------------------------------------------

function Plan({ shareId }: { shareId: string }) {
  const plan = usePersonPlan(shareId);
  if (plan.isError) return <Problem error={plan.error} />;
  if (plan.isPending) return null;
  const p = plan.data;
  if (!p) return <p className="muted">No block of shared sessions is running.</p>;
  const weeks = Array.from({ length: p.weeks ?? 0 }, (_, i) => i + 1);
  const unit = unitOf(p.weightUnit);
  return (
    <GlassCard className={styles.card} aria-labelledby="plan-title">
      <h2 id="plan-title">{p.name}</h2>
      <p className="caption muted">
        {p.sessionsDone} of {p.sessionsPlanned} sessions done · {volumeText(p.blockVolume, unit)}
        {p.bodyweightLeftOut && ` ${LEFT_OUT}`}
      </p>
      <div className={styles.scroll}>
        <table className={styles.table}>
          <thead>
            <tr>
              <th scope="col">Session</th>
              {weeks.map((w) => (
                <th key={w} scope="col" className={styles.number}>
                  Week {w}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {(p.sessions ?? []).map((s) => (
              <tr key={s.sessionTemplateId}>
                <th scope="row">{s.name}</th>
                {weeks.map((w) => {
                  const cell = s.cells?.find((c) => c.week === w);
                  return (
                    <td key={w} className={styles.number}>
                      {cell?.status === 'DONE' && cell.sessionId ? (
                        <Link className={styles.link} to={`/people/${shareId}/sessions/${cell.sessionId}`}>
                          {volume(volumeIn(cell.volume, unit))}
                        </Link>
                      ) : cell?.status === 'LIVE' ? (
                        'Under way'
                      ) : (
                        <span className="muted">–</span>
                      )}
                    </td>
                  );
                })}
              </tr>
            ))}
            <tr>
              <th scope="row">Week total</th>
              {(p.weekTotals ?? []).map((w) => (
                <td key={w.week} className={styles.number}>
                  {volume(volumeIn(w.volume, unit))}{' '}
                  <span className="muted">{w.percentChange == null ? '' : percent(w.percentChange)}</span>
                </td>
              ))}
            </tr>
          </tbody>
        </table>
      </div>
    </GlassCard>
  );
}

// ---- Body ----------------------------------------------------------------------------------------

const WINDOWS = [
  { value: '30', label: '30 days' },
  { value: '90', label: '90 days' },
  { value: '180', label: '180 days' },
  { value: '365', label: 'A year' },
];

function Body({ shareId }: { shareId: string }) {
  const [days, setDays] = useState('90');
  const body = usePersonBody(shareId, Number(days), true);
  if (body.isError) return <Problem error={body.error} />;
  const b = body.data;
  const trends = [...(b?.weight ? [b.weight] : []), ...(b?.measurements ?? [])];
  return (
    <>
      <div className={styles.tabs}>
        <Segmented label="Over" segments={WINDOWS} value={days} onChange={setDays} size="small" />
      </div>
      {b && trends.length === 0 && <p className="muted">No measurements in this window.</p>}
      <div className={styles.grid}>
        {trends.map((t) => (
          <TrendCard key={t.key} trend={t} />
        ))}
      </div>
    </>
  );
}

function TrendCard({ trend }: { trend: PersonTrend }) {
  const readings = (trend.series ?? []).filter((p) => p.value != null);
  return (
    <GlassCard className={styles.card} aria-label={trend.label}>
      <h2>{trend.label}</h2>
      <p>
        {oneDp(trend.latest)} {trend.unit} <span className="muted">{change(trend.change)}</span>
      </p>
      <ul className={styles.list}>
        {readings
          .slice(-5)
          .reverse()
          .map((p) => (
            <li key={p.date}>
              <span className="muted">{shortDay(p.date)}</span>
              <span>
                {oneDp(p.value)} {trend.unit}
              </span>
            </li>
          ))}
      </ul>
    </GlassCard>
  );
}
