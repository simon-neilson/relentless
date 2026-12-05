// A goal by a date at the rate the chart shows (FR-GOAL-16; Simon, 5 Dec 2026). The same rule as
// the phone's GoalProjection: a straight line fitted through the days on the chart. When the
// goal's date is no further ahead than the range looks back (All always reaches it), the line
// carries the latest figure on to the date; otherwise it runs through just the days shown.
import type { GoalProgress } from '../../api/types';
import { parseIsoDate } from '../../lib/dates';
import type { Point } from '../trends/series';

const DAY = 86_400_000;
const MIN_DAYS = 3;
const MIN_SPAN_DAYS = 7;

export interface Projection {
  perWeek: number;
  from: Date;
  fromValue: number;
  to: Date;
  toValue: number;
  /** The line runs on to the goal's date, and `toValue` is where it lands. */
  reachesDate: boolean;
}

export interface CorridorPoint {
  date: Date;
  low: number;
  high: number;
}

const days = (a: Date, b: Date) => Math.round((b.getTime() - a.getTime()) / DAY);

/** [rangeDays] is how far back the range looks; null for All. */
export function projectionOf(
  goal: GoalProgress,
  points: Point[],
  rangeDays: number | null,
): Projection | null {
  const due = parseIsoDate(goal.due);
  if (goal.cadence !== 'BY_DATE' || !due) return null;
  const shown = points
    .map((p) => ({ date: p.date, value: p.trend ?? p.value }))
    .filter((p): p is { date: Date; value: number } => p.value != null);
  if (shown.length < MIN_DAYS) return null;
  const first = shown[0]!.date;
  const last = shown[shown.length - 1]!;
  const span = days(first, last.date);
  if (span < MIN_SPAN_DAYS) return null;
  const xs = shown.map((p) => days(first, p.date));
  const mx = xs.reduce((s, x) => s + x, 0) / xs.length;
  const my = shown.reduce((s, p) => s + p.value, 0) / shown.length;
  let sxy = 0;
  let sxx = 0;
  shown.forEach((p, i) => {
    sxy += (xs[i]! - mx) * (p.value - my);
    sxx += (xs[i]! - mx) ** 2;
  });
  const slope = sxx === 0 ? 0 : sxy / sxx;
  const intercept = my - slope * mx;
  const ahead = days(last.date, due);
  if (ahead > 0 && (rangeDays == null || ahead <= rangeDays)) {
    return {
      perWeek: slope * 7,
      from: last.date,
      fromValue: last.value,
      to: due,
      toValue: last.value + slope * ahead,
      reachesDate: true,
    };
  }
  return {
    perWeek: slope * 7,
    from: first,
    fromValue: intercept,
    to: last.date,
    toValue: intercept + slope * span,
    reachesDate: false,
  };
}

/** Whether the line lands on the goal's side of its target. */
export function lands(projection: Projection, target: number, start: number): boolean {
  return target < start ? projection.toValue <= target : projection.toValue >= target;
}

/**
 * The pace corridor for a goal by a date, from today to its date (or its next milestone's): at today
 * it spans where the goal is and where the pace line says it should be, and it closes on the target.
 */
export function corridorOf(goal: GoalProgress): CorridorPoint[] {
  const number = goal.milestones?.next;
  const next = number == null ? undefined : goal.milestones?.items?.find((m) => m.number === number);
  const due = parseIsoDate(next?.due ?? goal.due);
  const to = parseIsoDate(goal.periodTo);
  const target = next?.value ?? goal.target;
  const value = goal.value;
  const expected = goal.expected ?? value;
  if (
    goal.cadence !== 'BY_DATE' ||
    !due ||
    !to ||
    target == null ||
    value == null ||
    expected == null ||
    due <= to
  )
    return [];
  return [
    { date: to, low: Math.min(value, expected), high: Math.max(value, expected) },
    { date: due, low: target, high: target },
  ];
}
