import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { describe, expect, it } from 'vitest';
import type { DayResponse, Entry } from '../../api/types';
import { PanelProvider, usePanel } from '../../shell/panel';
import { classOf, entryAmount, kindOf } from '../entries/entryClass';
import { BudgetCard, EnergyCard, tileFigure } from './Cards';
import { Timeline } from './Timeline';

// Made-up figures.
function wrap(children: ReactNode) {
  return (
    <QueryClientProvider client={new QueryClient()}>
      <PanelProvider>{children}</PanelProvider>
    </QueryClientProvider>
  );
}

const day = {
  date: '2026-12-02',
  partial: true,
  out: 2400,
  intake: { kcal: 900 },
  targets: [{ name: 'Deficit', metric: 'energy.balance', comparator: 'atMost', value: -500, unit: 'kcal' }],
} as DayResponse;

const entry = (id: string, extra: Partial<Entry>): Entry =>
  ({ id, occurredOn: '2026-12-02', deleted: false, source: 'CHAT', ...extra }) as Entry;

const entries = [
  entry('a', {
    kind: 'FOOD',
    description: 'Oats',
    time: '07:15:00',
    food: { mealSlot: 'BREAKFAST', kcal: 480 },
  }),
  entry('b', {
    kind: 'ACTIVITY',
    description: 'Steps',
    time: null,
    activity: { type: 'steps', steps: 8000 },
  }),
  entry('c', {
    kind: 'ACTIVITY',
    description: 'Run',
    time: '06:00:00',
    activity: { type: 'Running', activeKcal: 300 },
  }),
  entry('d', {
    kind: 'FOOD',
    description: 'Toast',
    time: '08:00:00',
    source: 'BACKFILL',
    food: { kcal: 100 },
  }),
];

describe('Calories left', () => {
  it('shows what is left of the budget and the deficit on course', () => {
    render(wrap(<BudgetCard day={day} holding={false} />));
    expect(screen.getByText('1,000')).toBeInTheDocument();
    expect(screen.getByText('kcal left')).toBeInTheDocument();
    expect(
      screen.getByText(/Target deficit 500 kcal · on course for a 1,500 kcal deficit/),
    ).toBeInTheDocument();
  });

  it('speaks of level, never a deficit, when holding steady', () => {
    const level = { ...day, targets: [{ ...day.targets![0]!, value: 0 }] } as DayResponse;
    render(wrap(<BudgetCard day={level} holding />));
    expect(
      screen.getByText(/Holding steady · on course to finish 1,500 kcal under level/),
    ).toBeInTheDocument();
  });
});

describe('Energy', () => {
  const withBmr = (estimatedBmr: DayResponse['estimatedBmr']) =>
    ({ ...day, activeKcal: 300, balance: -1500, estimatedBmr }) as DayResponse;

  it('says under resting burn what its working says beside the figure, in the server’s words', () => {
    const early = { value: 1800, coverage: 1, lowConfidence: false, leaningOnPrior: false };
    const { unmount } = render(
      wrap(
        <EnergyCard
          day={withBmr({ ...early, confidence: 'EARLY', note: 'Early read' })}
          share={0.5}
          holding={false}
        />,
      ),
    );
    expect(screen.getByText('so far, of 1,800 today · Early read')).toBeInTheDocument();
    unmount();

    render(
      wrap(
        <EnergyCard
          day={withBmr({ ...early, confidence: 'FIRM', note: 'Last checked 21 April' })}
          share={1}
          holding={false}
        />,
      ),
    );
    expect(screen.getByText('Last checked 21 April')).toBeInTheDocument();
  });

  it('says nothing of a figure with nothing to qualify, and warns of one that’s flagged', () => {
    const firm = { value: 1800, coverage: 1, lowConfidence: false, leaningOnPrior: false };
    const { unmount } = render(
      wrap(
        <EnergyCard day={withBmr({ ...firm, confidence: 'FIRM', note: null })} share={1} holding={false} />,
      ),
    );
    // Only the figure and its name: no words under it.
    expect(screen.queryByText(/Firm|Early read|Starting figure|Looks too/)).not.toBeInTheDocument();
    unmount();

    render(
      wrap(
        <EnergyCard
          day={withBmr({ ...firm, lowConfidence: true, note: 'Looks too low' })}
          share={1}
          holding={false}
        />,
      ),
    );
    expect(screen.getByText('Looks too low')).toBeInTheDocument();
  });
});

describe('Timeline', () => {
  it('lists entries by time, filters by class and opens one in the panel', async () => {
    function Shown() {
      const panel = usePanel();
      return <p data-testid="shown">{panel.details?.label ?? 'none'}</p>;
    }
    render(
      wrap(
        <>
          <Timeline entries={entries} failed={false} loading={false} />
          <Shown />
        </>,
      ),
    );
    const list = screen.getByRole('list');
    expect(
      within(list)
        .getAllByRole('button')
        .map((b) => b.textContent),
    ).toEqual([
      expect.stringContaining('Run'),
      expect.stringContaining('Oats'),
      expect.stringContaining('Toast'),
      expect.stringContaining('Steps'),
    ]);

    await userEvent.click(screen.getByRole('radio', { name: 'Out 2' }));
    expect(within(screen.getByRole('list')).getAllByRole('button')).toHaveLength(2);

    await userEvent.click(screen.getByRole('button', { name: /Run/ }));
    expect(screen.getByTestId('shown')).toHaveTextContent('Run');
  });

  it('classes and words entries as the phone does', () => {
    expect(classOf(entries[3]!)).toBe('estimated');
    expect(kindOf(entries[2]!).name).toBe('cardio');
    expect(kindOf(entries[1]!).name).toBe('steps');
    expect(entryAmount(entries[2]!)).toBe('−300 kcal');
    expect(entryAmount(entries[1]!)).toBe('8,000 steps');
  });
});

describe('metric tiles', () => {
  it('shows each figure in the unit people read it in', () => {
    expect(tileFigure('sleep.duration', 7.25, 'h')).toEqual({ value: '7 h 15 m', unit: null });
    expect(tileFigure('measurement.weight', 84.62, 'kg')).toEqual({ value: '84.6', unit: 'kg' });
    expect(tileFigure('activity.steps', 8412, 'steps')).toEqual({ value: '8,412', unit: null });
    expect(tileFigure('heart.resting', null, 'bpm').value).toBe('–');
  });
});
