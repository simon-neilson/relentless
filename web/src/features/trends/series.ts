import { parseIsoDate } from '../../lib/dates';
import type { TrendResponse } from './data';

export interface Point {
  date: Date;
  iso: string;
  value: number | null;
  trend: number | null;
}

export interface Series {
  metric: string;
  label: string;
  unit: string | null;
  slot: number;
  points: Point[];
  /** The range before, shifted onto this one's dates, for Compare. */
  previous?: Point[];
}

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

/** The low and high of everything a series draws, padded a little. */
export function extentOf(series: Series): [number, number] {
  const values: number[] = [];
  for (const p of [...series.points, ...(series.previous ?? [])]) {
    if (p.value != null) values.push(p.value);
    if (p.trend != null) values.push(p.trend);
  }
  if (values.length === 0) return [0, 1];
  const low = Math.min(...values);
  const high = Math.max(...values);
  if (low === high) return [low - 1, high + 1];
  const pad = (high - low) * 0.08;
  return [low - pad, high + pad];
}
