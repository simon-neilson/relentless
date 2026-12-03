import { useMemo, useState, type KeyboardEvent, type PointerEvent } from 'react';
import { scaleLinear, scaleTime } from 'd3-scale';
import { line } from 'd3-shape';
import { addDays, isoDate } from '../../lib/dates';
import { figureText } from '../../lib/figures';
import { SLOTS } from './catalog';
import { extentOf, hasTrend, missingRuns, trendRuns, type Point, type Series } from './series';
import { useWidth } from './useWidth';
import styles from './Trends.module.css';

const HEIGHT = 420;
const AXIS = 52;
/** How close, in pixels, the pointer must be to a point to pick it rather than the day. */
const REACH = 10;

interface Props {
  series: Series[];
  from: Date;
  to: Date;
  pinned: string | null;
  /** Pins a day; with a metric when a point was clicked, so the panel opens at it. */
  onPin: (iso: string, metric?: string) => void;
}

/** A point under the pointer: which series, and its day. */
interface Hit {
  index: number;
  point: Point;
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
 * its own right axis in its colour and dash. Hover or the arrow keys show a day, and hovering near a
 * point shows that point; a click or Enter pins the day and opens it in the panel, where its
 * readings can be added, changed or deleted.
 *
 * Weight and other measurements show each reading as a point, with the trend drawn through the days
 * that have one. A gap of more than two weeks breaks the line, so it never implies readings that
 * weren't taken (FR-MEAS-03).
 */
export function TrendChart({ series, from, to, pinned, onPin }: Props) {
  const { ref, width } = useWidth<HTMLDivElement>();
  const [hover, setHover] = useState<Date | null>(null);
  const [hit, setHit] = useState<Hit | null>(null);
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

  /** The point nearest the pointer, if one is within reach. */
  function pointAt(clientX: number, clientY: number, element: Element): Hit | null {
    const box = element.getBoundingClientRect();
    const px = clientX - box.left;
    const py = clientY - box.top;
    let best: Hit | null = null;
    let bestDistance = REACH * REACH;
    series.forEach((s, index) => {
      const y = ys[index];
      if (!y) return;
      for (const point of s.points) {
        if (point.value == null) continue;
        const dx = x(point.date) - px;
        if (Math.abs(dx) > REACH) continue;
        const dy = y(point.value) - py;
        const distance = dx * dx + dy * dy;
        if (distance <= bestDistance) {
          best = { index, point };
          bestDistance = distance;
        }
      }
    });
    return best;
  }

  function onPointer(event: PointerEvent<SVGRectElement>) {
    const near = pointAt(event.clientX, event.clientY, event.currentTarget);
    setHit(near);
    setHover(near ? near.point.date : dayAt(event.clientX, event.currentTarget));
  }

  function onKeyDown(event: KeyboardEvent<SVGRectElement>) {
    const current = hover ?? to;
    if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
      event.preventDefault();
      event.stopPropagation();
      const next = addDays(current, event.key === 'ArrowLeft' ? -1 : 1);
      setHit(null);
      setHover(next < from ? from : next > to ? to : next);
    } else if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      onPin(isoDate(current));
    }
  }

  const shown = hover ?? null;
  const values = at(shown);
  const pinnedDate = pinned ? series[0]?.points.find((p) => p.iso === pinned)?.date : undefined;
  const gaps = series[0] ? missingRuns(series[0].points, from, to) : [];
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
                {s.normal && (
                  <rect
                    className={styles.normal}
                    data-testid={`normal-${s.metric}`}
                    x={0}
                    width={inner.width}
                    y={y(s.normal.high)}
                    height={Math.max(1, y(s.normal.low) - y(s.normal.high))}
                  />
                )}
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
          {hit && ys[hit.index] && hit.point.value != null && (
            <circle
              className={styles.pointRing}
              style={{ color: SLOTS[series[hit.index]!.slot % SLOTS.length]!.colour }}
              cx={x(hit.point.date)}
              cy={ys[hit.index]!(hit.point.value)}
              r={6}
            />
          )}
          <rect
            className={styles.overlay}
            width={inner.width}
            height={inner.height}
            tabIndex={0}
            role="slider"
            aria-label="Day on the chart. Enter opens the day to add, change or delete its readings."
            aria-valuetext={shown ? longFormat.format(shown) : 'None'}
            aria-valuemin={from.getTime()}
            aria-valuemax={to.getTime()}
            aria-valuenow={(shown ?? to).getTime()}
            onPointerMove={onPointer}
            onPointerLeave={() => {
              setHover(null);
              setHit(null);
            }}
            onClick={(event) => {
              const near = pointAt(event.clientX, event.clientY, event.currentTarget);
              if (near) onPin(near.point.iso, series[near.index]!.metric);
              else onPin(isoDate(dayAt(event.clientX, event.currentTarget)));
            }}
            onKeyDown={onKeyDown}
            onBlur={() => {
              setHover(null);
              setHit(null);
            }}
          />
        </g>
      </svg>
      {hit ? (
        <PointCard
          series={series[hit.index]!}
          point={hit.point}
          left={beside(margin.left + x(hit.point.date), width)}
          top={Math.max(0, margin.top + (ys[hit.index]?.(hit.point.value ?? 0) ?? 0) - 24)}
        />
      ) : (
        shown &&
        values && (
          <div
            className={styles.hoverCard}
            style={{
              left: beside(margin.left + x(shown), width),
              top: margin.top + 8,
            }}
            aria-hidden
          >
            <p className={styles.hoverDate}>{longFormat.format(shown)}</p>
            {series.map((s, index) => {
              const point = values[index];
              const slot = SLOTS[s.slot % SLOTS.length]!;
              const reading = hasTrend(s.points);
              return (
                <p key={s.metric} className={styles.hoverLine}>
                  <Swatch colour={slot.colour} dash={slot.dash} />
                  <span className={styles.grow}>{s.label}</span>
                  {point?.value != null ? (
                    <strong>{figureText(s.metric, point.value, s.unit)}</strong>
                  ) : (
                    <span className="muted">{reading ? 'No reading' : 'No data'}</span>
                  )}
                </p>
              );
            })}
          </div>
        )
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
  const daily = line<Point>()
    .defined((p) => p.value != null)
    .x((p) => x(p.date))
    .y((p) => y(p.value!));
  const smooth = line<Point>()
    .x((p) => x(p.date))
    .y((p) => y(p.trend!));
  const dots = trend || points.filter((p) => p.value != null).length <= 120;
  return (
    <g opacity={faint ? 0.35 : 1}>
      {dots &&
        points.map((p) =>
          p.value == null ? null : (
            <circle
              key={p.iso}
              className={trend ? styles.reading : undefined}
              cx={x(p.date)}
              cy={y(p.value)}
              r={trend ? 3.5 : 2}
              fill="currentColor"
              opacity={trend ? 1 : 0.8}
            />
          ),
        )}
      {trend ? (
        trendRuns(points).map((run) => (
          <path
            key={run[0]!.iso}
            d={smooth(run) ?? ''}
            fill="none"
            stroke="currentColor"
            strokeWidth={2}
            strokeDasharray={dash}
            opacity={0.75}
          />
        ))
      ) : (
        <path
          d={daily(points) ?? ''}
          fill="none"
          stroke="currentColor"
          strokeWidth={2}
          strokeDasharray={dash}
        />
      )}
    </g>
  );
}

/** One point under the pointer: its day, its value and, for a measurement, the trend that day. */
function PointCard({
  series,
  point,
  left,
  top,
}: {
  series: Series;
  point: Point;
  left: number;
  top: number;
}) {
  const slot = SLOTS[series.slot % SLOTS.length]!;
  const reading = hasTrend(series.points);
  const editable = series.metric.startsWith('measurement.');
  return (
    <div className={styles.hoverCard} style={{ left, top }} aria-hidden>
      <p className={styles.hoverDate}>{longFormat.format(point.date)}</p>
      <p className={styles.hoverLine}>
        <Swatch colour={slot.colour} dash={slot.dash} />
        <span className={styles.grow}>{reading ? `${series.label} reading` : series.label}</span>
        <strong>{figureText(series.metric, point.value, series.unit)}</strong>
      </p>
      {reading && point.trend != null && (
        <p className={`${styles.hoverLine} muted`}>
          <span className={styles.swatchSpace} />
          <span className={styles.grow}>Trend that day</span>
          <span>{figureText(series.metric, point.trend, series.unit)}</span>
        </p>
      )}
      <p className={`muted caption ${styles.hoverHint}`}>
        {editable ? 'Click to change or delete it' : 'Click to open the day'}
      </p>
    </div>
  );
}

function Swatch({ colour, dash }: { colour: string; dash: string }) {
  return (
    <svg width="18" height="8" aria-hidden>
      <line x1="0" x2="18" y1="4" y2="4" stroke={colour} strokeWidth="2" strokeDasharray={dash} />
    </svg>
  );
}

const CARD = 240;

/** Where a hover card goes: right of the point, or left of it when there's no room, so it never covers it. */
function beside(at: number, width: number): number {
  if (at + 14 + CARD <= width) return at + 14;
  return Math.max(0, at - 14 - CARD);
}

function compact(value: number): string {
  const abs = Math.abs(value);
  // Ticks a fraction apart, as on a weight axis, keep their decimal so they don't repeat.
  const text =
    abs >= 10_000
      ? `${Math.round(value / 1000)}k`
      : abs >= 1000 || Number.isInteger(value)
        ? String(Math.round(value))
        : String(Math.round(value * 10) / 10);
  return text.replace('-', '−');
}

function describe(series: Series[]): string {
  if (series.length === 0) return 'No metrics chosen';
  return `Chart of ${series.map((s) => s.label).join(', ')}. Use the table below for every value.`;
}
