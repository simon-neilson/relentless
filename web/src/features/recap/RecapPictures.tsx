import type { RecapDay, RecapGoal } from '../../api/types';
import { tone, weekdayLetter } from './data';
import styles from './Recap.module.css';

// The pictures on Your week's panels (DESIGN.md §8, "Your week"). No error colour anywhere: a
// day short of its target is muted, and a day with no data has no bar at all.

/** The week's goal ring: a segment per goal, in its status's tone. */
export function WeekRing({
  statuses,
  size = 168,
  stroke = 14,
}: {
  statuses: RecapGoal['status'][];
  size?: number;
  stroke?: number;
}) {
  const r = (size - stroke) / 2;
  const c = 2 * Math.PI * r;
  const n = statuses.length;
  const gap = n > 1 ? c * 0.012 : 0;
  const each = n > 0 ? c / n : 0;
  return (
    <svg viewBox={`0 0 ${size} ${size}`} width={size} height={size} aria-hidden className={styles.ring}>
      <circle className={styles.track} cx={size / 2} cy={size / 2} r={r} strokeWidth={stroke} fill="none" />
      {statuses.map((status, i) => (
        <circle
          key={i}
          className={styles[tone(status)]}
          cx={size / 2}
          cy={size / 2}
          r={r}
          fill="none"
          strokeWidth={stroke}
          strokeLinecap={n === 1 ? 'round' : 'butt'}
          strokeDasharray={`${Math.max(each - gap, 0)} ${c}`}
          strokeDashoffset={-(i * each + gap / 2)}
          transform={`rotate(-90 ${size / 2} ${size / 2})`}
        />
      ))}
    </svg>
  );
}

/** The week's 7 days as bars, with the target dashed across them. */
export function DayBars({ days, target }: { days: RecapDay[]; target?: number | null }) {
  const width = 280;
  const height = 110;
  const values = days.map((d) => d.value ?? null);
  const top = Math.max(0, ...values.filter((v): v is number => v != null), target ?? 0);
  const slot = width / Math.max(days.length, 1);
  const bar = slot * 0.56;
  return (
    <figure className={styles.picture} aria-hidden>
      <svg viewBox={`0 0 ${width} ${height}`} width="100%" height={height} preserveAspectRatio="none">
        {top > 0 &&
          days.map((d, i) => {
            const x = slot * i + (slot - bar) / 2;
            if (d.value == null) {
              return <circle key={i} className={styles.dot} cx={x + bar / 2} cy={height - 3} r={3} />;
            }
            const h = Math.max((height * d.value) / top, d.value > 0 ? 4 : 0);
            return (
              <rect
                key={i}
                className={d.met ? styles.good : styles.mutedBar}
                x={x}
                y={height - h}
                width={bar}
                height={h}
                rx={4}
              />
            );
          })}
        {top > 0 && target != null && (
          <line
            className={styles.target}
            x1={0}
            x2={width}
            y1={height - (height * target) / top}
            y2={height - (height * target) / top}
          />
        )}
      </svg>
      <Weekdays days={days} />
    </figure>
  );
}

/** A habit's week: a dot a day, filled where it was ticked. */
export function DayDots({ days }: { days: RecapDay[] }) {
  return (
    <figure className={styles.picture} aria-hidden>
      <div className={styles.dots}>
        {days.map((d, i) => (
          <span
            key={i}
            className={d.value === 1 ? styles.dotOn : d.value == null ? styles.dotNone : styles.dotOff}
          />
        ))}
      </div>
      <Weekdays days={days} />
    </figure>
  );
}

/** A level's week as a line through its readings; days without one are skipped. */
export function LevelLine({ days }: { days: RecapDay[] }) {
  const width = 280;
  const height = 100;
  const points = days.flatMap((d, i) => (d.value == null ? [] : [[i, d.value] as const]));
  if (points.length === 0) return null;
  const lo = Math.min(...points.map((p) => p[1]));
  const hi = Math.max(...points.map((p) => p[1]));
  const span = hi - lo || 1;
  const slot = width / days.length;
  const xy = points.map(([i, v]) => [
    slot * i + slot / 2,
    height * 0.1 + height * 0.8 * (1 - (v - lo) / span),
  ]);
  return (
    <figure className={styles.picture} aria-hidden>
      <svg viewBox={`0 0 ${width} ${height}`} width="100%" height={height}>
        <polyline className={styles.line} points={xy.map(([x, y]) => `${x},${y}`).join(' ')} fill="none" />
        {xy.map(([x, y], i) => (
          <circle key={i} className={styles.point} cx={x} cy={y} r={3.5} />
        ))}
      </svg>
      <Weekdays days={days} />
    </figure>
  );
}

function Weekdays({ days }: { days: RecapDay[] }) {
  return (
    <div className={styles.weekdays}>
      {days.map((d, i) => (
        <span key={i}>{weekdayLetter(d.date)}</span>
      ))}
    </div>
  );
}
