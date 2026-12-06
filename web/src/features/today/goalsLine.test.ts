import { describe, expect, it } from 'vitest';

import type { TodayLineItem } from '../../api/types';
import { goalsLineItemText, goalsLineText } from './goalsLine';

// Today's line (FR-GOAL-13), worded as the phone words it, with made-up goals.
describe('goalsLine', () => {
  const item = (fix: TodayLineItem['fix'], more: Partial<TodayLineItem> = {}): TodayLineItem => ({
    goalId: 'g1',
    name: 'Steps',
    status: 'BEHIND',
    fix,
    amount: null,
    unit: 'steps',
    due: null,
    ...more,
  });

  it('says what would put each goal right today', () => {
    expect(goalsLineItemText(item('SHORT_TODAY', { amount: 2400 }))).toBe('Steps: 2,400 steps to go today.');
    expect(goalsLineItemText(item('SHORT_FINAL', { amount: 2400 }))).toBe(
      'Steps: 2,400 steps short for the day.',
    );
    expect(goalsLineItemText(item('UNDER_A_DAY_THIS_WEEK', { name: 'Sleep', amount: 50, unit: 'min' }))).toBe(
      'Sleep: 50 min a day under this week.',
    );
    expect(
      goalsLineItemText(item('ABOVE_LINE', { name: 'Weight', amount: 0.3, unit: 'kg', due: '2026-06-01' })),
    ).toBe('Weight: 0.3 kg above the line to 1 June.');
    expect(goalsLineItemText(item('SHORT_THIS_WEEK', { name: 'Train', amount: 1, unit: 'sessions' }))).toBe(
      'Train: 1 session to go this week.',
    );
    expect(goalsLineItemText(item('SHORT_THIS_WEEK', { name: 'Train', amount: 2, unit: 'sessions' }))).toBe(
      'Train: 2 sessions to go this week.',
    );
    expect(goalsLineItemText(item('TICK_TODAY', { name: 'Stretch' }))).toBe('Stretch: not ticked yet today.');
    expect(goalsLineItemText(item('STATUS', { name: 'Protein' }))).toBe('Protein: Behind.');
  });

  it('names the goals that need attention, in the order given', () => {
    expect(
      goalsLineText({
        kind: 'ATTENTION',
        total: 2,
        onTrack: 0,
        items: [item('SHORT_TODAY', { amount: 2400 }), item('TICK_TODAY', { name: 'Stretch' })],
        missing: null,
      } as never),
    ).toBe('Steps: 2,400 steps to go today. Stretch: not ticked yet today.');
  });

  it('all on track says so with the count, and what is missing once', () => {
    expect(goalsLineText({ kind: 'ON_TRACK', total: 4, onTrack: 4, items: [] } as never)).toBe(
      'All 4 goals on track.',
    );
    expect(
      goalsLineText({
        kind: 'ON_TRACK',
        total: 3,
        onTrack: 2,
        items: [],
        missing: item('NO_DATA', { name: 'Waist', status: 'NO_DATA', unit: 'cm' }),
      } as never),
    ).toBe('2 of 3 goals on track. Waist: no data yet.');
  });

  it('adds nothing with no goals, as the card offers to set them', () => {
    expect(goalsLineText({ kind: 'NO_GOALS', total: 0, onTrack: 0, items: [] } as never)).toBeNull();
    expect(goalsLineText(undefined)).toBeNull();
  });
});
