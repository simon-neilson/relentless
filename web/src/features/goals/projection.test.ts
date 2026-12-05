import { describe, expect, it } from 'vitest';
import type { GoalProgress } from '../../api/types';
import type { Point } from '../trends/series';
import { corridorOf, lands, projectionOf } from './projection';

// Made-up figures: a steady fall of 0.1 a day from 90, ending 5 Dec 2026.
function days(count: number): Point[] {
  return Array.from({ length: count }, (_, i) => {
    const date = new Date(2026, 11, 5 - (count - 1 - i));
    return { date, iso: '', value: null, trend: 90 - 0.1 * i };
  });
}
const goal = (due: string | null, cadence = 'BY_DATE'): GoalProgress =>
  ({ cadence, due, target: 84, start: 90 }) as GoalProgress;

describe('projectionOf (FR-GOAL-16)', () => {
  it('runs on to a date the range reaches, at the rate shown', () => {
    const p = projectionOf(goal('2027-01-04'), days(30), 30)!;
    expect(p.reachesDate).toBe(true);
    expect(p.perWeek).toBeCloseTo(-0.7);
    expect(p.fromValue).toBeCloseTo(87.1);
    expect(p.toValue).toBeCloseTo(84.1);
    expect(lands(p, 84, 90)).toBe(false);
  });

  it('draws through just the days shown when the date is past the range', () => {
    const p = projectionOf(goal('2027-03-01'), days(30), 30)!;
    expect(p.reachesDate).toBe(false);
    expect(p.fromValue).toBeCloseTo(90);
    expect(p.toValue).toBeCloseTo(87.1);
    expect(projectionOf(goal('2028-01-01'), days(30), null)!.reachesDate).toBe(true);
  });

  it('has nothing for a goal without a date, or too few days', () => {
    expect(projectionOf(goal(null), days(30), 30)).toBeNull();
    expect(projectionOf(goal('2027-01-04', 'ONGOING'), days(30), 30)).toBeNull();
    expect(projectionOf(goal('2027-01-04'), days(5), 30)).toBeNull();
  });
});

describe('corridorOf', () => {
  it('runs from today to the date, closing on the target', () => {
    const band = corridorOf({
      cadence: 'BY_DATE',
      due: '2027-01-04',
      periodTo: '2026-12-05',
      target: 84,
      value: 87,
      expected: 86.5,
    } as GoalProgress);
    expect(band).toHaveLength(2);
    expect(band[0]).toMatchObject({ low: 86.5, high: 87 });
    expect(band[1]).toMatchObject({ low: 84, high: 84 });
  });
});
