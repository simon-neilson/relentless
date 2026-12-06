import { useMemo, useState, type KeyboardEvent, type PointerEvent } from 'react';
import { scaleLinear, scaleTime } from 'd3-scale';
import { line } from 'd3-shape';
import { addDays, isoDate } from '../../lib/dates';
import { figureText } from '../../lib/figures';
import { SLOTS } from './catalog';
import { extentOf, hasTrend, missingRuns, trendRuns, type Point, type Series } from './series';
import { useWidth } from './useWidth';
import type { CorridorPoint, Projection } from '../goals/projection';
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
  /** A goal's marks on the first series' scale (FR-GOAL-16): target, pace band and the rate shown. */
  goal?: GoalOverlay;
}

/** A goal's marks on its chart: the target line, the pace band and the straight line at the rate shown. */
export interface GoalOverlay {
  target?: number | null;
  corridor?: CorridorPoint[];
  projection?: Projection | null;
  /** By the end of a projection that reaches the goal's date, such as "85.9 at this rate". */
  projectionLabel?: string;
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
export function TrendChart({ series, from, to, pinned, onPin, goal }: Props) {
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
    () =>
      series.map((s, index) =>
        scaleLinear()
          .domain(index === 0 && goal ? withGoal(extentOf(s), goal) : extentOf(s))
          .nice()
          .range([inner.height, 0]),
      ),
    [series, inner.height, goal],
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
                {s.weekBars ? (
                  <WeekBars points={s.points} x={xOf} y={y} />
                ) : (
                  <Lines points={s.points} x={xOf} y={y} dash={slot.dash} />
                )}
              </g>
            );
          })}
          {goal && ys[0] && (
            <GoalMarks goal={goal} x={x} y={ys[0]} height={inner.height} width={inner.width} />
          )}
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
                <div key={s.metric}>
                  <p className={styles.hoverLine}>
                    <Swatch colour={slot.colour} dash={slot.dash} />
                    <span className={styles.grow}>{reading ? `${s.label} reading` : s.label}</span>
                    {point?.value != null ? (
                      <strong>{figureText(s.metric, point.value, s.unit)}</strong>
                    ) : (
                      <span className="muted">{reading ? 'No reading' : 'No data'}</span>
                    )}
                  </p>
                  {reading && point?.trend != null && (
                    <p className={`${styles.hoverLine} muted`}>
                      <span className={styles.swatchSpace} />
                      <span className={styles.grow}>Trend that day</span>
                      <span>{figureText(s.metric, point.trend, s.unit)}</span>
                    </p>
                  )}
                </div>
              );
            })}
          </div>
        )
      )}
      <ChartKey series={series} goal={goal} />
    </div>
  );
}

/** The y scale's extent with a goal's marks in it, so none fall off the chart. */
function withGoal([low, high]: [number, number], goal: GoalOverlay): [number, number] {
  const values = [
    low,
    high,
    ...(goal.target != null ? [goal.target] : []),
    ...(goal.corridor ?? []).flatMap((c) => [c.low, c.high]),
    ...(goal.projection ? [goal.projection.fromValue, goal.projection.toValue] : []),
  ];
  return [Math.min(...values), Math.max(...values)];
}

/** A goal's target line, pace band and the rate shown, with a line at today where it runs past it. */
function GoalMarks({
  goal,
  x,
  y,
  height,
  width,
}: {
  goal: GoalOverlay;
  x: (d: Date) => number;
  y: (v: number) => number;
  height: number;
  width: number;
}) {
  const corridor = goal.corridor ?? [];
  const p = goal.projection;
  const band =
    corridor.length > 1
      ? [
          ...corridor.map((c) => `${x(c.date)},${y(c.high)}`),
          ...[...corridor].reverse().map((c) => `${x(c.date)},${y(c.low)}`),
        ].join(' ')
      : null;
  return (
    <g data-testid="goal-marks">
      {band && <polygon className={styles.corridor} points={band} />}
      {goal.target != null && (
        <g>
          <line className={styles.target} x1={0} x2={width} y1={y(goal.target)} y2={y(goal.target)} />
          <text className={styles.tick} x={4} y={y(goal.target) - 6}>
            Target {compact(goal.target)}
          </text>
        </g>
      )}
      {p?.reachesDate && (
        <g>
          <line className={styles.today} x1={x(p.from)} x2={x(p.from)} y1={0} y2={height} />
          <text className={styles.tick} x={x(p.from)} y={-4} textAnchor="middle">
            Today
          </text>
        </g>
      )}
      {p && (
        <line
          className={styles.projection}
          data-testid="goal-projection"
          x1={x(p.from)}
          y1={y(p.fromValue)}
          x2={x(p.to)}
          y2={y(p.toValue)}
        />
      )}
      {p?.reachesDate && (
        <g>
          <circle className={styles.projectionEnd} cx={x(p.to)} cy={y(p.toValue)} r={5} />
          {goal.projectionLabel && (
            <text className={styles.projectionLabel} x={x(p.to) - 8} y={y(p.toValue) + 20} textAnchor="end">
              {goal.projectionLabel}
            </text>
          )}
        </g>
      )}
    </g>
  );
}

/** What the marks are: readings and trend for a measurement, and a goal's lines. */
function ChartKey({ series, goal }: { series: Series[]; goal?: GoalOverlay }) {
  const readings = series.some((s) => hasTrend(s.points));
  const p = goal?.projection;
  if (!readings && !goal) return null;
  return (
    <p className={styles.chartKey} data-testid="chart-key">
      {readings && (
        <>
          <span>
            <i className={styles.keyReading} aria-hidden /> Readings
          </span>
          <span>
            <i className={styles.keyTrend} aria-hidden /> Trend
          </span>
        </>
      )}
      {p && (
        <span>
          <i className={styles.keyProjection} aria-hidden />{' '}
          {p.reachesDate ? 'At this rate' : 'Straight line'}
        </span>
      )}
      {(goal?.corridor?.length ?? 0) > 1 && (
        <span>
          <i className={styles.keyBand} aria-hidden /> On pace
        </span>
      )}
      {goal?.target != null && (
        <span>
          <i className={styles.keyTarget} aria-hidden /> Target
        </span>
      )}
    </p>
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

/** A bar for each week from zero; the week under way is outlined, its figure so far (FR-GOAL-16). */
function WeekBars({ points, x, y }: { points: Point[]; x: (d: Date) => number; y: (v: number) => number }) {
  return (
    <g>
      {points.map((p) => {
        if (p.value == null) return null;
        const left = x(p.date);
        const width = Math.max(2, (x(addDays(p.date, 7)) - left) * 0.6);
        const top = Math.min(y(p.value), y(0));
        return (
          <rect
            key={p.iso}
            data-testid={p.soFar ? 'week-so-far' : 'week'}
            x={left + width / 3}
            y={top}
            width={width}
            height={Math.max(1, Math.abs(y(0) - y(p.value)))}
            rx={1}
            fill={p.soFar ? 'none' : 'currentColor'}
            fillOpacity={0.45}
            stroke={p.soFar ? 'currentColor' : 'none'}
            strokeWidth={1.2}
          />
        );
      })}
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
