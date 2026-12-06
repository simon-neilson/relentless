import { parseIsoDate } from '../../lib/dates';
import type { TrendResponse } from './data';

export interface Point {
  date: Date;
  iso: string;
  value: number | null;
  trend: number | null;
  /** The period is still under way, so the value is its figure so far: an outlined bar. */
  soFar?: boolean;
}

export interface Series {
  metric: string;
  label: string;
  unit: string | null;
  slot: number;
  points: Point[];
  /** The range before, shifted onto this one's dates, for Compare. */
  previous?: Point[];
  /** Your normal, as a band behind the line (FR-TRD-13). */
  normal?: { low: number; high: number };
  /** Each point is a week's figure, drawn as a bar from zero (FR-GOAL-16). */
  weekBars?: boolean;
}

/**
 * The longest gap between two readings that the trend line still joins. A longer gap breaks the
 * line, so the chart never draws a trend across weeks with no readings (FR-MEAS-03).
 */
export const TREND_GAP_DAYS = 14;

const DAY = 86_400_000;

export function pointsOf(trend: TrendResponse | undefined, shiftDays = 0): Point[] {
  const out: Point[] = [];
  for (const point of trend?.series ?? []) {
    const date = parseIsoDate(point.date);
    if (!date) continue;
    const shifted = shiftDays
      ? new Date(date.getFullYear(), date.getMonth(), date.getDate() + shiftDays)
      : date;
    out.push({ date: shifted, iso: point.date!, value: point.value ?? null, trend: point.trend ?? null });
  }
  return out;
}

/** Whether a series has a trend to draw as its line, as weight and waist do. */
export function hasTrend(points: readonly Point[]): boolean {
  return points.some((p) => p.trend != null);
}

/** Days with a reading, the only days a trend series has data. */
export function readingsOf(points: readonly Point[]): Point[] {
  return points.filter((p) => p.value != null);
}

/**
 * The trend line as runs of readings: the trend is drawn through the days with a reading, and a gap
 * longer than {@link TREND_GAP_DAYS} starts a new run instead of joining across it.
 */
export function trendRuns(points: readonly Point[], gapDays = TREND_GAP_DAYS): Point[][] {
  const runs: Point[][] = [];
  let run: Point[] = [];
  for (const p of points) {
    if (p.value == null || p.trend == null) continue;
    const last = run[run.length - 1];
    if (last && Math.round((p.date.getTime() - last.date.getTime()) / DAY) > gapDays) {
      runs.push(run);
      run = [];
    }
    run.push(p);
  }
  if (run.length > 0) runs.push(run);
  return runs;
}

/** The newest day with a reading, or null. */
export function latestReading(points: readonly Point[]): Point | null {
  for (let i = points.length - 1; i >= 0; i--) {
    if (points[i]!.value != null) return points[i]!;
  }
  return null;
}

/**
 * The low and high of everything a series draws, padded a little. A trend series draws only its
 * readings and the trend on those days, so a trend held over a long gap doesn't stretch the axis.
 */
export function extentOf(series: Series): [number, number] {
  const values: number[] = [];
  const trend = hasTrend(series.points);
  for (const p of [...series.points, ...(series.previous ?? [])]) {
    if (p.value != null) values.push(p.value);
    if (p.trend != null && (!trend || p.value != null)) values.push(p.trend);
  }
  if (values.length === 0) return [0, 1];
  if (series.normal) values.push(series.normal.low, series.normal.high);
  if (series.weekBars) values.push(0);
  const low = Math.min(...values);
  const high = Math.max(...values);
  if (low === high) return [low - 1, high + 1];
  const pad = (high - low) * 0.08;
  return [low - pad, high + pad];
}

/**
 * Runs of days from `from` to `to` with no data, shaded as missing. For a trend series only a gap the
 * trend line doesn't join counts, since a reading every few days is complete.
 */
export function missingRuns(points: readonly Point[], from: Date, to: Date): [Date, Date][] {
  const minDays = hasTrend(points) ? TREND_GAP_DAYS + 1 : 1;
  const days = new Set(points.filter((p) => p.value != null).map((p) => p.date.getTime()));
  const runs: [Date, Date][] = [];
  let start: Date | null = null;
  let last: Date | null = null;
  let length = 0;
  const close = () => {
    if (start && last && length >= minDays) runs.push([start, last]);
    start = null;
    last = null;
    length = 0;
  };
  for (let day = from; day <= to; day = new Date(day.getFullYear(), day.getMonth(), day.getDate() + 1)) {
    if (days.has(day.getTime())) {
      close();
    } else {
      start ??= day;
      last = day;
      length++;
    }
  }
  close();
  return runs;
}
