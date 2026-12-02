import { scaleLinear, scaleTime } from 'd3-scale';
import { line } from 'd3-shape';
import { load, longDay, set, shortDay, volume } from './format';
import styles from './Train.module.css';
import { useExerciseReport } from './data';

/** An exercise in the side panel: its records, its top load over time, and every session of it. */
export function ExerciseDetails({ exerciseId }: { exerciseId: string }) {
  const report = useExerciseReport(exerciseId);
  if (report.isPending) return <p className="muted">Loading the exercise…</p>;
  if (report.isError) return <p className="muted">This exercise couldn’t load.</p>;
  const { name, records, history = [], bestSets = [] } = report.data;
  const sessions = [...history].sort((a, b) => (b.occurredOn ?? '').localeCompare(a.occurredOn ?? ''));

  return (
    <div className={styles.details}>
      <h2 className={styles.detailsTitle}>{name}</h2>
      <dl className={styles.figures}>
        <div>
          <dt className="label">Heaviest</dt>
          <dd>{records?.heaviestLoad == null ? '–' : `${load(records.heaviestLoad)} kg`}</dd>
        </div>
        <div>
          <dt className="label">Best e1RM</dt>
          <dd>{records?.bestE1rm == null ? '–' : `${load(Math.round(records.bestE1rm))} kg`}</dd>
        </div>
        <div>
          <dt className="label">Best volume</dt>
          <dd>{records?.bestVolume == null ? '–' : `${volume(records.bestVolume)} kg`}</dd>
        </div>
      </dl>
      <TopLoadChart points={history.map((h) => ({ day: h.occurredOn ?? '', value: h.topLoad ?? 0 }))} />
      {bestSets.length > 0 && (
        <section aria-labelledby={`best-${exerciseId}`}>
          <h3 id={`best-${exerciseId}`} className="label">
            Best sets
          </h3>
          <ul className={styles.plainList}>
            {bestSets.slice(0, 5).map((best, index) => (
              <li key={index}>
                {set(best.loadEntered, best.reps)} · {longDay(best.occurredOn)}
              </li>
            ))}
          </ul>
        </section>
      )}
      <section aria-labelledby={`history-${exerciseId}`}>
        <h3 id={`history-${exerciseId}`} className="label">
          Sessions · {sessions.length}
        </h3>
        {sessions.length === 0 ? (
          <p className="caption muted">Not done yet</p>
        ) : (
          <table className={styles.setTable}>
            <thead>
              <tr>
                <th scope="col">Date</th>
                <th scope="col">Sets</th>
                <th scope="col" className={styles.num}>
                  Volume
                </th>
              </tr>
            </thead>
            <tbody>
              {sessions.map((session) => (
                <tr key={session.workoutId}>
                  <td>{shortDay(session.occurredOn)}</td>
                  <td className={styles.setsText}>
                    {(session.sets ?? [])
                      .filter((s) => s.kind !== 'WARMUP')
                      .map((s) => set(s.loadEntered, s.reps))
                      .join(', ')}
                  </td>
                  <td className={styles.num}>{volume(session.volume)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
    </div>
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
