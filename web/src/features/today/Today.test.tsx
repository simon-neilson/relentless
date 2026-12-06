import { fixture } from '../../test/fixture';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { MemoryRouter } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { DayResponse, DayTile, Entry, GoalProgress } from '../../api/types';
import { PanelProvider, usePanel } from '../../shell/panel';
import { classOf, entryAmount, kindOf } from '../entries/entryClass';
import type { MetricStateView } from '../metrics/states';
import { BudgetCard, EnergyCard, goalStatusWord, MacrosCard, MetricsCard, tileFigure } from './Cards';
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
  // As the server works it out (FR-TRD-07, D74).
  budget: {
    basis: 'DEFICIT',
    burn: 2400,
    targetDeficit: 500,
    budget: 1900,
    eaten: 900,
    left: 1000,
    deficit: 1500,
    severity: 0,
    status: 'ON_TRACK',
  },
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
    const level = {
      ...day,
      targets: [{ ...day.targets![0]!, value: 0 }],
      budget: { ...day.budget!, targetDeficit: 0, budget: 2400, left: 1500 },
    } as DayResponse;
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
    expect(screen.getByText('Resting burn: so far, of 1,800 today · Early read')).toBeInTheDocument();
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
    expect(screen.getByText('Resting burn: Last checked 21 April')).toBeInTheDocument();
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
    expect(screen.getByText('Resting burn: Looks too low')).toBeInTheDocument();
  });

  it('shows a surplus nobody aimed for in red, and a deficit or a planned surplus in blue', () => {
    const ring = () => screen.getByRole('img', { name: /kcal/ });
    const { unmount } = render(
      wrap(<EnergyCard day={{ ...day, balance: 400 } as DayResponse} share={1} holding={false} />),
    );
    expect(ring()).toHaveAttribute('data-surplus', 'true');
    unmount();

    const second = render(
      wrap(<EnergyCard day={{ ...day, balance: -400 } as DayResponse} share={1} holding={false} />),
    );
    expect(ring()).not.toHaveAttribute('data-surplus');
    second.unmount();

    const gaining = {
      ...day,
      balance: 400,
      budget: { ...day.budget!, targetDeficit: -300 },
    } as DayResponse;
    const third = render(wrap(<EnergyCard day={gaining} share={1} holding={false} />));
    expect(ring()).not.toHaveAttribute('data-surplus');
    third.unmount();

    render(wrap(<EnergyCard day={{ ...day, balance: 400 } as DayResponse} share={1} holding />));
    expect(ring()).not.toHaveAttribute('data-surplus');
  });
});

describe('Timeline', () => {
  it('lists all-day entries apart, then entries by time, filters by class and opens one in the panel', async () => {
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
    // FR-TRD-18: the day's steps under All day, above the timed entries.
    const allDay = screen.getByRole('region', { name: 'All day' });
    expect(
      within(allDay)
        .getAllByRole('button')
        .map((b) => b.textContent),
    ).toEqual([expect.stringContaining('Steps')]);
    const byTime = screen.getByRole('region', { name: 'By time' });
    expect(
      within(byTime)
        .getAllByRole('button')
        .map((b) => b.textContent),
    ).toEqual([
      expect.stringContaining('Run'),
      expect.stringContaining('Oats'),
      expect.stringContaining('Toast'),
    ]);
    expect(screen.getAllByRole('heading', { level: 3 }).map((h) => h.textContent)).toEqual([
      'All day',
      'By time',
    ]);

    await userEvent.click(screen.getByRole('radio', { name: 'Out 2' }));
    const shown = screen.getAllByRole('list').flatMap((l) => within(l).getAllByRole('button'));
    expect(shown).toHaveLength(2);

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

describe('Your metrics and where they come from (FR-MET-03, FR-MET-04, FR-MET-06)', () => {
  afterEach(() => vi.unstubAllGlobals());

  // Made-up figures and a made-up device.
  const tiles: DayTile[] = [
    fixture({ metric: 'activity.steps', label: 'Steps', value: 6420, unit: 'steps', average7: 8105 }),
    fixture({ metric: 'sleep.duration', label: 'Sleep', value: 6.5, unit: 'h' }),
    fixture({ metric: 'measurement.waist', label: 'Waist', value: null, unit: 'cm' }),
    fixture({ metric: 'heart.resting', label: 'Resting HR', value: 58, unit: 'bpm' }),
    fixture({ metric: 'heart.average', label: 'Average HR', value: 240, unit: 'bpm' }),
  ];
  const view = (metric: string, extra: Partial<MetricStateView>): MetricStateView =>
    fixture({
      metric,
      types: [{ key: 'sleepSession', health: 'STALE', ignored: false, error: null }],
      logged: false,
      inputs: [],
      notTracked: false,
      ...extra,
    });
  const states: Record<string, MetricStateView> = {
    'activity.steps': view('activity.steps', { label: 'Steps', state: 'COMING_IN' }),
    'sleep.duration': view('sleep.duration', {
      label: 'Sleep',
      state: 'LATE',
      cause: 'STOPPED',
      lastOn: '2026-11-28',
      hiddenOn: '2026-12-12',
      lastDevice: 'Made-up Band',
    }),
    'measurement.waist': view('measurement.waist', { label: 'Waist', state: 'NO_SOURCE', cause: 'NEVER' }),
    'heart.resting': view('heart.resting', { label: 'Resting HR', state: 'IGNORED', cause: 'IGNORED' }),
    'heart.average': view('heart.average', {
      label: 'Average HR',
      state: 'COMING_IN',
      plausibleMin: 25,
      plausibleMax: 220,
    }),
  };

  it('leaves off a tile with no source or ignored, and flags a late one and a wrong one', () => {
    render(wrap(<MetricsCard tiles={tiles} loading={false} states={states} />));
    expect(screen.getByText('Steps')).toBeInTheDocument();
    expect(screen.getByText('Sleep')).toBeInTheDocument();
    expect(screen.queryByText('Waist')).not.toBeInTheDocument();
    expect(screen.queryByText('Resting HR')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Sleep is late. Why?' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Average HR looks wrong. Why?' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Steps .* Why\?/ })).not.toBeInTheDocument();
  });

  it('says the figures are the day’s, and shows each tile’s line and which way it’s going', async () => {
    const series = Array.from({ length: 30 }, (_, i) => ({
      date: `2026-11-${String(i + 1).padStart(2, '0')}`,
      value: 6000 + i * 100,
    }));
    vi.stubGlobal(
      'fetch',
      vi.fn((input: RequestInfo | URL) => {
        const url = new URL((input as Request).url);
        const body =
          url.pathname === '/api/v1/trends'
            ? { metric: url.searchParams.get('metric'), series, latest: 8900, slopePerWeek: 700 }
            : {};
        return Promise.resolve(
          new Response(JSON.stringify(body), {
            status: 200,
            headers: { 'Content-Type': 'application/json' },
          }),
        );
      }),
    );
    render(
      wrap(
        <MetricsCard tiles={tiles.slice(0, 1)} loading={false} states={states} date="2026-11-30" isToday />,
      ),
    );
    expect(screen.getByRole('heading', { name: 'Your metrics today' })).toBeInTheDocument();
    expect(screen.getByText(/line and direction over the last 30 days/)).toBeInTheDocument();
    expect(screen.getByText('7-day avg 8,105')).toBeInTheDocument();
    expect(await screen.findByRole('img', { name: 'Steps, last 30 days' })).toBeInTheDocument();
    expect(screen.getByText('rising')).toBeInTheDocument();
  });

  it('says so when none of the chosen metrics are coming in', () => {
    render(wrap(<MetricsCard tiles={tiles.slice(2, 4)} loading={false} states={states} />));
    expect(screen.getByText(/None of these metrics are coming in/)).toBeInTheDocument();
  });

  it('opens the (!) to say what is wrong and where it came from, and ignores it until it is back', async () => {
    const fetch = vi.fn((input: RequestInfo | URL) => {
      void input;
      return Promise.resolve(
        new Response(JSON.stringify({ ...states['sleep.duration'], state: 'IGNORED', cause: 'IGNORED' }), {
          status: 200,
          headers: { 'Content-Type': 'application/json' },
        }),
      );
    });
    vi.stubGlobal('fetch', fetch);
    render(wrap(<MetricsCard tiles={tiles} loading={false} states={states} hub="Health Connect" />));

    await userEvent.click(screen.getByRole('button', { name: 'Sleep is late. Why?' }));
    const popover = screen.getByRole('dialog', { name: 'Sleep is late' });
    expect(
      within(popover).getByText(/Nothing new for Sleep since 28 Nov. It last came from Made-up Band./),
    ).toBeInTheDocument();
    expect(within(popover).getByText('From Made-up Band through Health Connect')).toBeInTheDocument();
    expect(within(popover).getByText(/If nothing comes by 12 Dec/)).toBeInTheDocument();

    await userEvent.click(within(popover).getByRole('button', { name: 'Ignore until it’s back' }));
    // Other reads (the body-weight unit) may go first: find the ignore.
    const ignore = () => fetch.mock.calls.map((c) => c[0] as Request).find((r) => r.method === 'POST');
    await waitFor(() => expect(ignore()).toBeDefined());
    const request = ignore()!;
    expect(request.method).toBe('POST');
    expect(new URL(request.url).pathname).toBe('/api/v1/metrics/ignored');
    expect(await request.json()).toEqual({ metric: 'sleep.duration' });
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('closes the (!) with Escape', async () => {
    render(wrap(<MetricsCard tiles={tiles} loading={false} states={states} />));
    await userEvent.click(screen.getByRole('button', { name: 'Sleep is late. Why?' }));
    expect(screen.getByRole('dialog', { name: 'Sleep is late' })).toBeInTheDocument();
    await userEvent.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('says a figure outside what it can be looks wrong, with no Ignore', async () => {
    render(wrap(<MetricsCard tiles={tiles} loading={false} states={states} />));
    await userEvent.click(screen.getByRole('button', { name: 'Average HR looks wrong. Why?' }));
    const popover = screen.getByRole('dialog', { name: 'Average HR looks wrong' });
    expect(within(popover).getByText(/240 bpm is outside what Average HR can be/)).toBeInTheDocument();
    expect(within(popover).queryByRole('button', { name: /Ignore/ })).not.toBeInTheDocument();
  });
});

describe('Macros', () => {
  it('fills against your own target, and says when a target is a default from the budget', () => {
    const withMacros = {
      ...day,
      intake: { kcal: 900, proteinG: 60, carbsG: 50, fatG: 20, fibreG: 5 },
      targets: [
        ...(day.targets ?? []),
        { name: 'Protein', metric: 'intake.protein', comparator: 'atLeast', value: 180, unit: 'g' },
        {
          name: 'Carbs',
          metric: 'intake.carbs',
          comparator: 'about',
          value: 220,
          unit: 'g',
          byDefault: true,
        },
      ],
    } as DayResponse;
    render(
      wrap(
        <MemoryRouter>
          <MacrosCard day={withMacros} />
        </MemoryRouter>,
      ),
    );
    expect(screen.getByText(/of 180 g$/)).toBeInTheDocument();
    // A default can be changed in Settings (D78).
    expect(screen.getByRole('link', { name: 'Change defaults' })).toHaveAttribute(
      'href',
      '/you/settings?c=details&at=defaultMacros',
    );
    expect(screen.getByText(/of 220 g, default/)).toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'Carbs: 50 g of 220 g default target' })).toBeInTheDocument();
  });
});

describe('goalStatusWord', () => {
  it('says when a goal is judged on the day’s deficit', () => {
    expect(goalStatusWord({ status: 'ON_TRACK', onDeficit: true } as GoalProgress)).toBe(
      'On track on today’s deficit',
    );
    expect(goalStatusWord({ status: 'BEHIND' } as GoalProgress)).toBe('Behind');
  });

  it('says how much is left while a goal is To go', () => {
    const toGo = { status: 'TO_GO', target: 4, value: 3, unit: 'sessions' } as GoalProgress;
    expect(goalStatusWord(toGo)).toBe('1 to go');
    expect(goalStatusWord({ ...toGo, target: 160, value: 119, unit: 'g' })).toBe('41 g to go');
    expect(goalStatusWord({ ...toGo, target: undefined })).toBe('To go');
  });
});
