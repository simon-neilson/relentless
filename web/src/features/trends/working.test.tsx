import { render as renderPlain, screen, within } from '@testing-library/react';
import { QueryClientProvider } from '@tanstack/react-query';
import type { ReactElement } from 'react';
import { describe, expect, it } from 'vitest';
import type { Explanation } from './data';
import { ExplanationView } from './ExplanationView';
import { pathSteps, sideOf } from './BmrWorking';
import { barRows, historyCaption } from './WorkingPicture';
import { testClient } from '../../test/fakeApi';

const render = (ui: ReactElement) =>
  renderPlain(<QueryClientProvider client={testClient()}>{ui}</QueryClientProvider>);

// Made-up figures.
const history = Array.from({ length: 28 }, (_, i) => ({
  date: `2026-11-${String(i + 1).padStart(2, '0')}`,
  value: i % 7 === 6 ? null : -300 + i * 10,
  logged: i % 7 !== 6,
  flagged: i === 3,
}));

const balance: Explanation = {
  figure: 'energy.balance',
  label: 'Energy balance',
  date: '2026-11-28',
  value: -450,
  unit: 'kcal',
  summary: 'Eaten less resting burn less active burn.',
  formula: 'balance = intake − B − active',
  picture: {
    terms: [
      { label: 'eaten', value: 1800, unit: 'kcal', role: 'eaten', op: null },
      { label: 'resting burn', value: 1650, unit: 'kcal', role: 'resting', op: '−' },
      { label: 'active burn', value: 600, unit: 'kcal', role: 'active', op: '−' },
    ],
    result: { label: 'deficit', value: 450, unit: 'kcal', role: 'balance', op: null },
    untrusted: 'Resting burn can’t be trusted this week, so this balance can’t be either.',
    history,
    daysLogged: 24,
  },
};

const bmr: Explanation = {
  figure: 'bmr.estimate',
  label: 'Resting burn',
  date: '2026-11-28',
  value: 1700,
  unit: 'kcal',
  window: { days: 14 },
  inputs: Array.from({ length: 14 }, (_, i) => ({
    date: `2026-11-${String(i + 15).padStart(2, '0')}`,
    weight: i < 10 ? 1 : i < 12 ? 0.5 : 0,
    weighIn: i % 2 === 0 ? 80 - i * 0.05 : null,
    trend: 80 - i * 0.04,
  })),
  bmr: {
    meanIntake: 2100,
    meanActive: 500,
    impliedBalance: 100,
    observed: 1500,
    bandLow: 1550,
    bandHigh: 2200,
    held: true,
    observedUsed: 1550,
    prior: 1750,
    lambda: 0.6,
    raw: 1630,
    previous: 1720,
    estimate: 1705,
    smoothingBeta: 0.15,
    coverage: 0.8,
    minCoverage: 0.7,
    trendChange: 0.2,
    trendSpanDays: 14,
    lookBack: [
      { days: 7, sum: 1400, stored: 200, yours: false },
      { days: 14, sum: 1500, stored: 100, yours: true },
      { days: 21, sum: 1580, stored: 20, yours: false },
    ],
    history: Array.from({ length: 28 }, (_, i) => ({
      date: `2026-11-${String(i + 1).padStart(2, '0')}`,
      estimate: 1700 + i,
      observed: i % 5 === 0 ? 1500 : 1680,
      held: i % 5 === 0,
    })),
  },
};

describe('show the working as pictures', () => {
  it('draws a balance as its sum, a split bar and four weeks, with the untrusted warning', () => {
    render(<ExplanationView explanation={balance} />);
    const sum = screen.getByRole('region', { name: 'The sum' });
    expect(within(sum).getByText('1,800')).toBeInTheDocument();
    expect(within(sum).getByText('deficit')).toBeInTheDocument();
    expect(within(sum).getByText('450')).toBeInTheDocument();
    expect(within(sum).getAllByText('−')).toHaveLength(2);
    expect(screen.getByText(/can’t be trusted this week/)).toBeInTheDocument();
    expect(
      screen.getByRole('img', { name: 'Chart: 24 of 28 days logged. 1 day can’t be trusted, in amber.' }),
    ).toBeInTheDocument();
    // The words are still there, folded under the pictures.
    expect(screen.getByText('How it’s worked out')).toBeInTheDocument();
    expect(screen.getByText('Eaten less resting burn less active burn.')).toBeInTheDocument();
  });

  it('lists a day of many meals rather than tiling them', () => {
    const meals: Explanation = {
      ...balance,
      figure: 'energy.intake',
      picture: {
        terms: ['breakfast', 'lunch', 'snack', 'other meals'].map((label, i) => ({
          label,
          value: 400 + i,
          unit: 'kcal',
          role: 'meal',
          op: i === 0 ? null : '+',
        })),
        result: { label: 'eaten', value: 1606, unit: 'kcal', role: 'eaten', op: null },
        history: [],
        daysLogged: 0,
      },
    };
    render(<ExplanationView explanation={meals} />);
    expect(screen.getByRole('rowheader', { name: 'other meals' })).toBeInTheDocument();
    expect(screen.getByText('1,606 kcal')).toBeInTheDocument();
    expect(screen.queryByRole('img')).not.toBeInTheDocument();
  });

  it('compares a balance’s eaten against its burns, and a sum’s parts against the whole', () => {
    expect(barRows(balance.picture!.terms!, 'energy.balance')!.map((r) => r.length)).toEqual([1, 2]);
    const parts = [
      { label: 'steps', value: 300, op: null },
      { label: 'workouts', value: 200, op: '+' },
    ];
    expect(barRows(parts, 'energy.active')).toHaveLength(1);
    expect(barRows([{ value: 3 }, { value: 2, op: '÷' }], 'energy.balanceSmoothed')).toBeNull();
    expect(historyCaption(history.slice(7, 14), 6, true)).toBe('Weighed in on 6 of 7 days.');
  });

  it('works resting burn out as a sum, its drivers, a path to today and four weeks', () => {
    render(<ExplanationView explanation={bmr} />);
    expect(screen.getByText(/looking back 14 days/)).toBeInTheDocument();
    expect(screen.getByText('stored as weight')).toBeInTheDocument();
    expect(screen.getByText(/Resting burn should need at least 1,550/)).toBeInTheDocument();
    expect(screen.getByText('14 days (yours)')).toBeInTheDocument();
    expect(screen.getByText('Weight rose 0.20 kg')).toBeInTheDocument();
    expect(screen.getByText('12 of 14 days logged')).toBeInTheDocument();
    expect(screen.getByText('From 1,500 to today’s 1,705')).toBeInTheDocument();
    expect(screen.getByRole('img', { name: /The line is your resting burn/ })).toBeInTheDocument();
  });

  it('holds, mixes and moves resting burn in that order', () => {
    expect(sideOf(bmr.bmr!)).toBe(-1);
    expect(pathSteps(bmr.bmr!).map((s) => s.title)).toEqual([
      'The sum says 1,500',
      'Held to the range: 1,550',
      'Mixed: 1,630',
      'Moves 15% of the way: 1,705',
    ]);
  });
});
