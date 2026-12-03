import { useState, type MouseEvent } from 'react';
import { scaleLinear, scaleTime } from 'd3-scale';
import { line } from 'd3-shape';
import { parseIsoDate } from '../../lib/dates';
import { fixed, unitText, type EstimatePoint } from './estimates';
import { useWidth } from './useWidth';
import styles from './Estimates.module.css';

const HEIGHT = 320;
const PAD = { top: 16, right: 16, bottom: 28, left: 52 };
const tick = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });
const longDay = new Intl.DateTimeFormat('en-AU', {
  weekday: 'short',
  day: 'numeric',
  month: 'short',
  year: 'numeric',
});

interface Props {
  label: string;
  unit: string | undefined;
  decimals: number;
  points: readonly EstimatePoint[];
  scans: readonly { date?: string; value?: number }[];
  lines: readonly { value?: number; label?: string }[];
}

/**
 * An estimate over the window (FR-MEAS-07): each day's estimate as a point joined by a line, its
 * likely range as a band, the reference lines, and any scan of the same thing as a hollow diamond,
 * never joined to the estimate. Hovering a day shows its estimate, range and what it came from.
 */
export function EstimateChart({ label, unit, decimals, points, scans, lines }: Props) {
  const { ref, width } = useWidth<HTMLDivElement>();
  const [hover, setHover] = useState<number | null>(null);
  const days = points
    .map((p) => ({ ...p, day: parseIsoDate(p.date) }))
    .filter((p): p is typeof p & { day: Date } => p.day != null && p.value != null);
  const scanDays = scans
    .map((s) => ({ value: s.value, day: parseIsoDate(s.date) }))
    .filter((s): s is { value: number; day: Date } => s.day != null && s.value != null);
  const w = Math.max(width, 320);
  const values = [
    ...days.flatMap((p) => [p.value!, p.low ?? p.value!, p.high ?? p.value!]),
    ...scanDays.map((s) => s.value),
    ...lines.map((l) => l.value ?? 0),
  ];
  const all = [...days.map((p) => p.day), ...scanDays.map((s) => s.day)];
  const first = new Date(Math.min(...all.map((d) => d.getTime())));
  const last = new Date(Math.max(...all.map((d) => d.getTime())));
  if (first.getTime() === last.getTime()) {
    first.setDate(first.getDate() - 3);
    last.setDate(last.getDate() + 3);
  }
  const x = scaleTime()
    .domain([first, last])
    .range([PAD.left, w - PAD.right]);
  const y = scaleLinear()
    .domain([Math.min(0, ...values), Math.max(...values)])
    .nice()
    .range([HEIGHT - PAD.bottom, PAD.top]);
  const path = line<(typeof days)[number]>()
    .x((p) => x(p.day))
    .y((p) => y(p.value!))(days);
  const banded = days.filter((p) => p.low != null && p.high != null);
  const band =
    banded.length === 0
      ? null
      : `M${banded.map((p) => `${x(p.day).toFixed(1)},${y(p.high!).toFixed(1)}`).join('L')}` +
        `L${[...banded]
          .reverse()
          .map((p) => `${x(p.day).toFixed(1)},${y(p.low!).toFixed(1)}`)
          .join('L')}Z`;
  const unitLabel = unitText(unit);
  const shown = hover == null ? null : days[hover];

  const onMove = (event: MouseEvent<SVGSVGElement>) => {
    const box = event.currentTarget.getBoundingClientRect();
    const at = event.clientX - box.left;
    let best: number | null = null;
    let distance = Infinity;
    days.forEach((p, i) => {
      const d = Math.abs(x(p.day) - at);
      if (d < distance) {
        distance = d;
        best = i;
      }
    });
    setHover(distance < 40 ? best : null);
  };

  return (
    <div ref={ref} className={styles.chart}>
      <svg
        width={w}
        height={HEIGHT}
        role="img"
        aria-label={`${label}, ${days.length} estimates`}
        onMouseMove={onMove}
        onMouseLeave={() => setHover(null)}
      >
        {y.ticks(5).map((t) => (
          <g key={t}>
            <line x1={PAD.left} x2={w - PAD.right} y1={y(t)} y2={y(t)} className={styles.grid} />
            <text
              x={PAD.left - 8}
              y={y(t)}
              className={styles.axis}
              textAnchor="end"
              dominantBaseline="middle"
            >
              {fixed(t, decimals)}
            </text>
          </g>
        ))}
        {x.ticks(Math.max(2, Math.floor(w / 120))).map((t) => (
          <text key={t.getTime()} x={x(t)} y={HEIGHT - 8} className={styles.axis} textAnchor="middle">
            {tick.format(t)}
          </text>
        ))}
        {band && <path d={band} className={styles.band} />}
        {lines.map((l) =>
          l.value == null ? null : (
            <g key={l.value}>
              <line
                x1={PAD.left}
                x2={w - PAD.right}
                y1={y(l.value)}
                y2={y(l.value)}
                className={styles.reference}
              />
              <text x={w - PAD.right} y={y(l.value) - 6} className={styles.referenceLabel} textAnchor="end">
                {l.label} {fixed(l.value, decimals)}
              </text>
            </g>
          ),
        )}
        {path && <path d={path} className={styles.line} />}
        {days.map((p, i) => (
          <circle
            key={p.date}
            cx={x(p.day)}
            cy={y(p.value!)}
            r={hover === i ? 5 : 3.5}
            className={styles.point}
          />
        ))}
        {scanDays.map((s) => (
          <rect
            key={s.day.getTime()}
            x={x(s.day) - 4}
            y={y(s.value) - 4}
            width={8}
            height={8}
            transform={`rotate(45 ${x(s.day)} ${y(s.value)})`}
            className={styles.scan}
          >
            <title>
              Scan on {longDay.format(s.day)}: {fixed(s.value, decimals)} {unitLabel}
            </title>
          </rect>
        ))}
        {shown && (
          <line
            x1={x(shown.day)}
            x2={x(shown.day)}
            y1={PAD.top}
            y2={HEIGHT - PAD.bottom}
            className={styles.crosshair}
          />
        )}
      </svg>
      {shown && (
        <div
          className={styles.hover}
          style={{ left: Math.min(x(shown.day) + 12, w - 220), top: PAD.top }}
          role="status"
        >
          <strong>
            {fixed(shown.value, decimals)} {unitLabel}
          </strong>
          <span className="muted"> {longDay.format(shown.day)}</span>
          {shown.low != null && shown.high != null && (
            <div className="muted">
              likely {fixed(shown.low, decimals)} to {fixed(shown.high, decimals)}
            </div>
          )}
        </div>
      )}
      <div className={styles.legend}>
        <span>
          <i className={styles.sampleLine} /> Estimated
        </span>
        {band && (
          <span>
            <i className={styles.sampleBand} /> Likely range
          </span>
        )}
        {scanDays.length > 0 && (
          <span>
            <i className={styles.sampleScan} /> Scan
          </span>
        )}
      </div>
    </div>
  );
}
