import type { components } from '../../api/schema';
import { parseIsoDate } from '../../lib/dates';
import { aud } from './data';
import styles from './Admin.module.css';

type Day = components['schemas']['AdminDay'];

const WIDTH = 720;
const HEIGHT = 200;
const PAD = { top: 12, right: 48, bottom: 24, left: 28 };
const dayLabel = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });

/** Active people as bars and AI cost as a line, each day of the period (FR-ADM-06). */
export function DayChart({ days }: { days: Day[] }) {
  if (days.length === 0) return <p className={styles.empty}>No days in this period.</p>;
  const people = Math.max(1, ...days.map((d) => d.activePeople ?? 0));
  // A round top for the cost axis, so its labels read as A$1.00 and A$2.00, not A$1.03.
  const highest = Math.max(0.01, ...days.map((d) => d.aiCostAud ?? 0));
  const cost = highest >= 1 ? Math.ceil(highest) : Math.ceil(highest * 10) / 10;
  const innerW = WIDTH - PAD.left - PAD.right;
  const innerH = HEIGHT - PAD.top - PAD.bottom;
  const step = innerW / days.length;
  const x = (i: number) => PAD.left + step * i + step / 2;
  const yPeople = (n: number) => PAD.top + innerH - (n / people) * innerH;
  const yCost = (n: number) => PAD.top + innerH - (n / cost) * innerH;
  const ticks = Array.from(new Set([0, Math.round(people / 2), people]));
  const labelEvery = Math.max(1, Math.ceil(days.length / 6));

  return (
    <>
      <div className={styles.legend}>
        <span>
          <span className={styles.swatch} style={{ background: 'var(--color-accent-blue)' }} />
          Active people
        </span>
        <span>
          <span className={styles.swatch} style={{ background: 'var(--color-entry-in)' }} />
          AI cost, A$
        </span>
      </div>
      <svg
        className={styles.chart}
        viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
        role="img"
        aria-label={`Active people and AI cost over ${days.length} days`}
      >
        {ticks.map((t) => (
          <g key={t}>
            <line
              x1={PAD.left}
              x2={WIDTH - PAD.right}
              y1={yPeople(t)}
              y2={yPeople(t)}
              stroke="var(--color-chart-grid)"
            />
            <text x={PAD.left - 6} y={yPeople(t) + 4} textAnchor="end">
              {t}
            </text>
            <text x={WIDTH - PAD.right + 6} y={yPeople(t) + 4}>
              {aud((cost * t) / people)}
            </text>
          </g>
        ))}
        {days.map((d, i) => (
          <rect
            key={d.day}
            x={x(i) - Math.min(14, step * 0.6) / 2}
            width={Math.min(14, step * 0.6)}
            y={yPeople(d.activePeople ?? 0)}
            height={PAD.top + innerH - yPeople(d.activePeople ?? 0)}
            rx={2}
            fill="var(--color-accent-blue)"
          >
            <title>{`${d.day}: ${d.activePeople ?? 0} active, ${aud(d.aiCostAud)}`}</title>
          </rect>
        ))}
        <polyline
          fill="none"
          stroke="var(--color-entry-in)"
          strokeWidth={2}
          points={days.map((d, i) => `${x(i)},${yCost(d.aiCostAud ?? 0)}`).join(' ')}
        />
        {days.map((d, i) =>
          i % labelEvery === 0 ? (
            <text key={d.day} x={x(i)} y={HEIGHT - 6} textAnchor="middle">
              {dayLabel.format(parseIsoDate(d.day) ?? new Date())}
            </text>
          ) : null,
        )}
      </svg>
    </>
  );
}
