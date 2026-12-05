import { fixture } from '../../test/fixture';
import { render as renderPlain, screen, within } from '@testing-library/react';
import { QueryClientProvider } from '@tanstack/react-query';
import type { ReactElement } from 'react';
import { describe, expect, it } from 'vitest';
import type { Explanation } from './data';
import { ExplanationView } from './ExplanationView';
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

const balance: Explanation = fixture({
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
    untrusted: 'Resting burn is outside its expected range, so this balance can’t be trusted either.',
    history,
    daysLogged: 24,
  },
});

describe('show the working as pictures', () => {
  it('draws a balance as its sum, a split bar and four weeks, with the untrusted warning', () => {
    render(<ExplanationView explanation={balance} />);
    const sum = screen.getByRole('region', { name: 'The sum' });
    expect(within(sum).getByText('1,800')).toBeInTheDocument();
    expect(within(sum).getByText('deficit')).toBeInTheDocument();
    expect(within(sum).getByText('450')).toBeInTheDocument();
    expect(within(sum).getAllByText('−')).toHaveLength(2);
    expect(screen.getByText(/outside its expected range/)).toBeInTheDocument();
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
      fixture<Parameters<typeof barRows>[0][number]>({ label: 'steps', value: 300, op: null }),
      fixture<Parameters<typeof barRows>[0][number]>({ label: 'workouts', value: 200, op: '+' }),
    ];
    expect(barRows(parts, 'energy.active')).toHaveLength(1);
    expect(
      barRows([fixture({ value: 3 }), fixture({ value: 2, op: '÷' })], 'energy.balanceSmoothed'),
    ).toBeNull();
    expect(historyCaption(history.slice(7, 14), 6, true)).toBe('Weighed in on 6 of 7 days.');
  });
});
