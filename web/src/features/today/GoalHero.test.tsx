import { render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { MemoryRouter } from 'react-router';
import { beforeEach, describe, expect, it } from 'vitest';
import type { GoalProgress, TodayLine } from '../../api/types';
import { resetEntrances } from '../../lib/motion';
import { PanelProvider } from '../../shell/panel';
import { GoalsCard } from './Cards';
import { goalsLineParts, goalsLineText } from './goalsLine';

// Made-up goals and figures.
function wrap(children: ReactNode) {
  return (
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter>
        <PanelProvider>{children}</PanelProvider>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

const goal = (id: string, more: Partial<GoalProgress>): GoalProgress =>
  ({ id, kind: 'MEASURED', cadence: 'DAILY', status: 'ON_TRACK', progress: 0.5, ...more }) as GoalProgress;

const goals = [
  goal('g1', {
    name: 'Walk more',
    value: 6420,
    target: 8000,
    unit: 'steps',
    progress: 0.8,
    status: 'TO_GO',
    streak: 12,
    showsCount: true,
  }),
  goal('g2', {
    name: 'Sleep 7 hours',
    value: 6.7,
    target: 7,
    unit: 'h',
    progress: 0.95,
    status: 'BEHIND',
    showsCount: true,
  }),
  goal('g3', {
    name: 'Weight to 82 kg',
    cadence: 'BY_DATE',
    value: 86.1,
    target: 82,
    unit: 'kg',
    start: 92.9,
    expected: 87,
    // As the server works it out: (87 - 92.9) / (82 - 92.9).
    paceShare: 5.9 / 10.9,
    progress: 0.62,
  }),
  goal('g4', { name: 'Stretch', kind: 'HABIT', progress: 1, status: 'DONE', ticked: true }),
];

const line = {
  kind: 'ATTENTION',
  total: 4,
  onTrack: 2,
  items: [
    { goalId: 'g2', name: 'Sleep', status: 'BEHIND', fix: 'UNDER_A_DAY_THIS_WEEK', amount: 0.3, unit: 'h' },
    { goalId: 'g1', name: 'Steps', status: 'TO_GO', fix: 'SHORT_TODAY', amount: 1580, unit: 'steps' },
  ],
} as TodayLine;

describe('goal hero', () => {
  beforeEach(() => resetEntrances());

  it('marks the goal to watch and the figures in the line', () => {
    const parts = goalsLineParts(line)!;
    expect(parts.map((p) => p.text).join('')).toBe(goalsLineText(line));
    expect(parts.filter((p) => p.kind === 'watch').map((p) => p.text)).toEqual(['Sleep']);
    expect(parts.filter((p) => p.kind === 'figure').map((p) => p.text)).toEqual(['0.3 h', '1,580 steps']);
    expect(goalsLineParts(null)).toBeNull();
  });

  it('counts goals on track over the rows', () => {
    render(wrap(<GoalsCard goals={goals} date="2026-12-03" line={line} />));
    for (const g of goals.filter((x) => x.name)) {
      expect(screen.getByRole('link', { name: g.name })).toHaveAttribute('href', `/goals/${g.id}`);
    }
    expect(screen.getByRole('img', { name: '2 of 4 goals on track' })).toBeInTheDocument();
    expect(screen.getByText('goals on track today')).toBeInTheDocument();
    expect(screen.getByTestId('goals-line')).toHaveTextContent(goalsLineText(line)!);
    expect(screen.getAllByTestId('ring-segment')).toHaveLength(4);
    // A daily goal's figure over its target, a by-date goal's pace tick, a streak.
    expect(screen.getByText('6,420')).toBeInTheDocument();
    expect(screen.getAllByTestId('pace-tick')).toHaveLength(1);
    expect(screen.getByLabelText('12 days in a row')).toBeInTheDocument();
  });

  it('rises in only on the day’s first open', () => {
    const { container, unmount } = render(wrap(<GoalsCard goals={goals} date="2026-12-03" line={line} />));
    expect(container.querySelectorAll('.rise')).toHaveLength(2);
    unmount();
    const again = render(wrap(<GoalsCard goals={goals} date="2026-12-03" line={line} />));
    expect(again.container.querySelectorAll('.rise')).toHaveLength(0);
  });
});
