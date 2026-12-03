import { render, screen } from '@testing-library/react';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { fakeApi, testClient, type FakeApi } from '../../test/fakeApi';
import EstimatesPage from './EstimatesPage';
import {
  cautionText,
  fixed,
  grewInput,
  inputNames,
  mostly,
  profileText,
  rangeExtent,
  signed,
} from './estimates';

// Made-up figures.
const equation = {
  key: 'visceralFat',
  metric: 'estimate.visceralFat',
  label: 'Visceral fat',
  unit: 'cm²',
  decimals: 0,
  about: 'The area of visceral fat a scan would show.',
  source: 'A published study',
  sourceNote: null,
  population: 'Adults in one study.',
  errorNote: '95 in 100 estimates were within this of the scan.',
  lines: [{ value: 130, label: 'Visceral obesity' }],
  inputs: [
    { key: 'waist_midpoint', label: 'Waist at midpoint', unit: 'cm', site: null, purpose: null },
    { key: 'upper_thigh', label: 'Upper thigh', unit: 'cm', site: null, purpose: null },
  ],
};

const point = (date: string, value: number) => ({
  date,
  value,
  low: value - 50,
  high: value + 50,
  cautions: [],
  terms: [
    {
      input: 'waist_midpoint',
      label: 'Waist at midpoint',
      coefficient: 6,
      value: 90,
      unit: 'cm',
      measuredOn: date,
      contribution: 540,
    },
    {
      input: 'upper_thigh',
      label: 'Upper thigh',
      coefficient: -4.4,
      value: 55,
      unit: 'cm',
      measuredOn: date,
      contribution: -242,
    },
    {
      input: 'age',
      label: 'Age',
      coefficient: 1.2,
      value: 40,
      unit: 'years',
      measuredOn: null,
      contribution: 48,
    },
  ],
});

const change = {
  from: '2026-11-01',
  to: '2026-11-29',
  change: -12,
  drivers: [
    { input: 'waist_midpoint', label: 'Waist at midpoint', inputChange: -1.5, unit: 'cm', contribution: -9 },
    { input: 'upper_thigh', label: 'Upper thigh', inputChange: 0.7, unit: 'cm', contribution: -3 },
  ],
};

let api: FakeApi | null = null;
afterEach(() => api?.restore());

function show(path: string) {
  const router = createMemoryRouter(
    [
      { path: '/trends/estimates', element: <EstimatesPage /> },
      { path: '/trends/estimates/:key', element: <EstimatesPage /> },
    ],
    { initialEntries: [path] },
  );
  render(
    <QueryClientProvider client={testClient()}>
      <PanelProvider>
        <RouterProvider router={router} />
      </PanelProvider>
    </QueryClientProvider>,
  );
}

describe('estimate words', () => {
  it('formats with the equation’s decimals and a real minus', () => {
    expect(fixed(1234.4, 0)).toBe('1,234');
    expect(fixed(null, 1)).toBe('–');
    expect(signed(-3.04, 1)).toBe('−3.0');
    expect(signed(0.01, 1)).toBe('0.0');
    expect(signed(2, 0)).toBe('+2');
  });

  it('names the measured inputs and what moved it most', () => {
    expect(inputNames(point('2026-11-29', 100))).toBe('waist at midpoint and upper thigh');
    expect(mostly(change)).toBe('Mostly your waist at midpoint: −1.5 cm');
    expect(grewInput(change)).toBe('upper thigh');
    expect(profileText(['sex', 'height'])).toBe('your sex and your height');
    expect(cautionText('BELOW_ZERO')).toMatch(/less than zero/);
  });

  it('fits the range line around the range, the estimate and the reference lines', () => {
    const [min, max] = rangeExtent(80, 180, 130, [100, 130]);
    expect(min).toBeLessThan(80);
    expect(max).toBeGreaterThan(180);
  });
});

describe('EstimatesPage', () => {
  it('lists each estimate with its latest value, or what it needs', async () => {
    api = fakeApi({
      'GET /api/v1/trends/estimates': () => ({
        estimates: [
          { equation, latest: point('2026-11-29', 118), needs: { profile: [], measurements: [] } },
          {
            equation: {
              ...equation,
              key: 'waistToHeight',
              label: 'Waist to height',
              unit: 'ratio',
              decimals: 2,
            },
            latest: null,
            needs: { profile: ['height'], measurements: [] },
          },
        ],
      }),
    });
    show('/trends/estimates');
    expect(await screen.findByText('118')).toBeInTheDocument();
    expect(screen.getByText('Not yet')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Visceral fat/ })).toHaveAttribute(
      'href',
      '/trends/estimates/visceralFat',
    );
  });

  it('shows one estimate with its range, the sum, what moved it and where it comes from', async () => {
    api = fakeApi({
      'GET /api/v1/trends/estimates/:key': () => ({
        equation,
        window: { from: '2026-11-01', to: '2026-11-29', days: 29, spec: 'last:30' },
        points: [point('2026-11-01', 130), point('2026-11-29', 118)],
        latest: point('2026-11-29', 118),
        change,
        mayBeMuscle: true,
        companion: {
          key: 'waistToHeight',
          label: 'Waist to height',
          unit: 'ratio',
          decimals: 2,
          latest: { date: '2026-11-29', value: 0.52, terms: [], cautions: [] },
          lines: [{ value: 0.5, label: 'Line' }],
        },
        scans: [],
        needs: { profile: [], measurements: [], noDayWithAll: false, underAge: false },
      }),
    });
    show('/trends/estimates/visceralFat?range=30');
    expect(await screen.findByText('likely 68 to 168')).toBeInTheDocument();
    expect(api.to('GET /api/v1/trends/estimates/visceralFat')[0]!.query.get('window')).toBe('last:30');
    expect(screen.getByText(/From your waist at midpoint and upper thigh/)).toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'Visceral fat, 2 estimates' })).toBeInTheDocument();
    expect(screen.getByText('The sum on 29 Nov 2026')).toBeInTheDocument();
    expect(screen.getByText('Part of the fall may be muscle.')).toBeInTheDocument();
    expect(screen.getByText('0.52')).toBeInTheDocument();
    expect(screen.getByText(/never saved as a measurement/)).toBeInTheDocument();
  });

  it('says what an estimate needs when there is none yet', async () => {
    api = fakeApi({
      'GET /api/v1/trends/estimates/:key': () => ({
        equation,
        window: { from: '2026-11-01', to: '2026-11-29', days: 29, spec: 'last:90' },
        points: [],
        latest: null,
        change: null,
        mayBeMuscle: false,
        companion: null,
        scans: [],
        needs: {
          profile: ['dateOfBirth'],
          measurements: [equation.inputs[1]],
          noDayWithAll: false,
          underAge: false,
        },
      }),
    });
    show('/trends/estimates/visceralFat');
    expect(await screen.findByText('To get an estimate')).toBeInTheDocument();
    expect(screen.getByText('Add your date of birth to your profile.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Upper thigh' })).toHaveAttribute(
      'href',
      '/trends?metrics=measurement.upper_thigh',
    );
  });
});
