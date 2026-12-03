import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';

import type { GoalProgress } from '../../api/types';
import { milestoneReachedText, milestoneText, nextMilestone } from './milestones';
import { MilestoneTrack } from './MilestoneTrack';

// Milestones on Today's goals (FR-GOAL-20), with made-up figures.
describe('milestones', () => {
  const goal = (more: Partial<GoalProgress> = {}): GoalProgress =>
    ({
      id: 'w1',
      name: 'Weight',
      unit: 'kg',
      value: 101.9,
      milestones: {
        count: 3,
        reached: 1,
        next: 2,
        nextProgress: 0.4,
        toGo: 0.4,
        plannedFrom: 104,
        plannedOn: '2026-12-01',
        items: [
          {
            number: 1,
            value: 102.5,
            due: '2027-01-01',
            state: 'REACHED',
            reachedOn: '2026-12-06',
            daysEarly: 26,
            last: false,
          },
          { number: 2, value: 101.5, due: '2027-03-01', state: 'NEXT', last: false },
          { number: 3, value: 95, due: '2027-06-01', state: 'AHEAD', last: true },
        ],
      },
      ...more,
    }) as GoalProgress;

  it('leads with the next milestone and the figure against it', () => {
    expect(nextMilestone(goal())?.value).toBe(101.5);
    expect(milestoneText(goal())).toBe('Milestone 2 of 3 · 101.9 → 101.5 kg by 1 Mar');
    expect(milestoneText(goal({ value: null }))).toBe('Milestone 2 of 3 · next 101.5 kg by 1 Mar');
    expect(milestoneText(goal({ milestones: undefined }))).toBeNull();
  });

  it('says when every milestone is reached', () => {
    const all = goal();
    all.milestones = { ...all.milestones!, next: null, reached: 3 };
    expect(milestoneText(all)).toBe('Every milestone reached');
  });

  it('marks a milestone reached in the last few days, and not after', () => {
    expect(milestoneReachedText(goal(), '2026-12-07')).toBe('Milestone 1 reached · 26 days early');
    expect(milestoneReachedText(goal(), '2026-12-06')).toBe('Milestone 1 reached · 26 days early');
    expect(milestoneReachedText(goal(), '2026-12-09')).toBeNull();
    expect(milestoneReachedText(goal(), '2026-12-05')).toBeNull();
  });

  it('draws a segment per milestone and reads out how many are reached', () => {
    render(<MilestoneTrack goal={goal()} warn={false} severity={0} />);
    const track = screen.getByTestId('milestone-track');
    expect(track.children).toHaveLength(3);
    expect(track).toHaveAccessibleName('Weight: 1 of 3 milestones reached');
  });
});
