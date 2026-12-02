import { useMemo, useState, type KeyboardEvent, type PointerEvent } from 'react';
import { scaleLinear, scaleTime } from 'd3-scale';
import { line } from 'd3-shape';
import { addDays, isoDate } from '../../lib/dates';
import { figureText } from '../../lib/figures';
import { SLOTS } from './catalog';
import { extentOf, hasTrend, type Point, type Series } from './series';
import { useWidth } from './useWidth';
import styles from './Trends.module.css';

const HEIGHT = 420;
const AXIS = 52;

interface Props {
  series: Series[];
  from: Date;
  to: Date;
  pinned: string | null;
  onPin: (iso: string) => void;
}

const dayFormat = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });
const monthFormat = new Intl.DateTimeFormat('en-AU', { month: 'short', year: 'numeric' });
const longFormat = new Intl.DateTimeFormat('en-AU', {
  weekday: 'short',
  day: 'numeric',
  month: 'short',
  year: 'numeric',
});

/**
 * The workbench chart (WEB.md §4): up to four metrics, the first on the left axis and each other on
 * its own right axis in its colour and dash. Hover or the arrow keys show a day; a click or Enter
 * pins it and opens its working in the panel.
 */
export function TrendChart({ series, from, to, pinned, onPin }: Props) {
  const { ref, width } = useWidth<HTMLDivElement>();
  const [hover, setHover] = useState<Date | null>(null);
  const rightAxes = Math.max(0, series.length - 1);
  const margin = { top: 16, right: 16 + rightAxes * AXIS, bottom: 30, left: AXIS + 8 };
  const inner = {
    width: Math.max(80, width - margin.left - margin.right),
    height: HEIGHT - margin.top - margin.bottom,
  };

  const x = useMemo(() => scaleTime().domain([from, to]).range([0, inner.width]), [from, to, inner.width]);
  const ys = useMemo(
    () => series.map((s) => scaleLinear().domain(extentOf(s)).nice().range([inner.height, 0])),
    [series, inner.height],
  );
  const days = Math.round((to.getTime() - from.getTime()) / 86_400_000);
  const ticks = x.ticks(Math.max(2, Math.min(8, Math.floor(inner.width / 110))));
  const tickFormat = days > 120 ? monthFormat : dayFormat;

  const at = (date: Date | null) =>
    date == null
      ? null
      : series.map((s) => s.points.find((p) => p.date.getTime() === date.getTime()) ?? null);

  function dayAt(clientX: number, element: Element): Date {
    const box = element.getBoundingClientRect();
    const date = x.invert(clientX - box.left);
    const day = new Date(
      date.getFullYear(),
      date.getMonth(),
      date.getDate() + (date.getHours() >= 12 ? 1 : 0),
    );
    return day < from ? from : day > to ? to : day;
  }

  function onKeyDown(event: KeyboardEvent<SVGRectElement>) {
    const current = hover ?? to;
    if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
      event.preventDefault();
      event.stopPropagation();
      const next = addDays(current, event.key === 'ArrowLeft' ? -1 : 1);
      setHover(next < from ? from : next > to ? to : next);
    } else if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      onPin(isoDate(current));
    }
  }

  const shown = hover ?? null;
  const values = at(shown);
  const pinnedDate = pinned ? series[0]?.points.find((p) => p.iso === pinned)?.date : undefined;
  const gaps = series[0] ? missingRuns(series[0].points) : [];
  const xOf = (d: Date) => x(d);

  return (
    <div ref={ref} className={styles.chartBox}>
      <svg width={width} height={HEIGHT} className={styles.chart} role="img" aria-label={describe(series)}>
        <g transform={`translate(${margin.left},${margin.top})`}>
          {gaps.map(([start, end]) => (
            <rect
              key={start.getTime()}
              className={styles.gap}
              x={xOf(addDays(start, 0)) - 2}
              width={Math.max(4, xOf(end) - xOf(start) + 4)}
              y={0}
              height={inner.height}
            />
          ))}
          {ys[0]?.ticks(5).map((tick) => (
            <line
              key={tick}
              className={styles.grid}
              x1={0}
              x2={inner.width}
              y1={ys[0]!(tick)}
              y2={ys[0]!(tick)}
            />
          ))}
          {ticks.map((tick) => (
            <text
              key={tick.getTime()}
              className={styles.tick}
              x={x(tick)}
              y={inner.height + 20}
              textAnchor="middle"
            >
              {tickFormat.format(tick)}
            </text>
          ))}
          {series.map((s, index) => {
            const y = ys[index]!;
            const slot = SLOTS[s.slot % SLOTS.length]!;
            const axisX = index === 0 ? -8 : inner.width + 8 + (index - 1) * AXIS;
            return (
              <g key={s.metric} style={{ color: slot.colour }}>
                {y.ticks(5).map((tick) => (
                  <text
                    key={tick}
                    className={styles.axisTick}
                    x={axisX}
                    y={y(tick) + 4}
                    textAnchor={index === 0 ? 'end' : 'start'}
                  >
                    {compact(tick)}
                  </text>
                ))}
                {s.previous && <Lines points={s.previous} x={xOf} y={y} dash={slot.dash} faint />}
                <Lines points={s.points} x={xOf} y={y} dash={slot.dash} />
              </g>
            );
          })}
          {pinnedDate && (
            <line className={styles.pinned} x1={x(pinnedDate)} x2={x(pinnedDate)} y1={0} y2={inner.height} />
          )}
          {shown && (
            <line className={styles.crosshair} x1={x(shown)} x2={x(shown)} y1={0} y2={inner.height} />
          )}
          <rect
            className={styles.overlay}
            width={inner.width}
            height={inner.height}
            tabIndex={0}
            role="slider"
            aria-label="Day on the chart"
            aria-valuetext={shown ? longFormat.format(shown) : 'None'}
            aria-valuemin={from.getTime()}
            aria-valuemax={to.getTime()}
            aria-valuenow={(shown ?? to).getTime()}
            onPointerMove={(event: PointerEvent<SVGRectElement>) =>
              setHover(dayAt(event.clientX, event.currentTarget))
            }
            onPointerLeave={() => setHover(null)}
            onClick={(event) => onPin(isoDate(dayAt(event.clientX, event.currentTarget)))}
            onKeyDown={onKeyDown}
            onBlur={() => setHover(null)}
          />
        </g>
      </svg>
      {shown && values && (
        <div
          className={styles.hoverCard}
          style={{
            left: Math.min(width - 230, Math.max(0, margin.left + x(shown) + 14)),
            top: margin.top + 8,
          }}
          aria-hidden
        >
          <p className={styles.hoverDate}>{longFormat.format(shown)}</p>
          {series.map((s, index) => {
            const point = values[index];
            const slot = SLOTS[s.slot % SLOTS.length]!;
            return (
              <p key={s.metric} className={styles.hoverLine}>
                <svg width="18" height="8" aria-hidden>
                  <line
                    x1="0"
                    x2="18"
                    y1="4"
                    y2="4"
                    stroke={slot.colour}
                    strokeWidth="2"
                    strokeDasharray={slot.dash}
                  />
                </svg>
                <span className={styles.grow}>{s.label}</span>
                <strong>{figureText(s.metric, point?.trend ?? point?.value, s.unit)}</strong>
              </p>
            );
          })}
        </div>
      )}
    </div>
  );
}

function Lines({
  points,
  x,
  y,
  dash,
  faint = false,
}: {
  points: Point[];
  x: (d: Date) => number;
  y: (v: number) => number;
  dash: string;
  faint?: boolean;
}) {
  const trend = hasTrend(points);
  const path = line<Point>()
    .defined((p) => (trend ? p.trend : p.value) != null)
    .x((p) => x(p.date))
    .y((p) => y((trend ? p.trend : p.value)!));
  const dots = trend || points.filter((p) => p.value != null).length <= 120;
  return (
    <g opacity={faint ? 0.35 : 1}>
      {dots &&
        points.map((p) =>
          p.value == null ? null : (
            <circle
              key={p.iso}
              cx={x(p.date)}
              cy={y(p.value)}
              r={trend ? 2.5 : 2}
              fill="currentColor"
              opacity={trend ? 0.45 : 0.8}
            />
          ),
        )}
      <path d={path(points) ?? ''} fill="none" stroke="currentColor" strokeWidth={2} strokeDasharray={dash} />
    </g>
  );
}

/** Runs of days with no value, shaded as missing data. */
function missingRuns(points: readonly Point[]): [Date, Date][] {
  const runs: [Date, Date][] = [];
  let start: Date | null = null;
  let last: Date | null = null;
  for (const p of points) {
    if (p.value == null && p.trend == null) {
      start ??= p.date;
      last = p.date;
    } else if (start && last) {
      runs.push([start, last]);
      start = null;
    }
  }
  if (start && last) runs.push([start, last]);
  return runs;
}

function compact(value: number): string {
  const abs = Math.abs(value);
  const text =
    abs >= 10_000
      ? `${Math.round(value / 1000)}k`
      : abs >= 100
        ? String(Math.round(value))
        : String(Math.round(value * 10) / 10);
  return text.replace('-', '−');
}

function describe(series: Series[]): string {
  if (series.length === 0) return 'No metrics chosen';
  return `Chart of ${series.map((s) => s.label).join(', ')}. Use the table below for every value.`;
}
