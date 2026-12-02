import { describe, expect, it } from 'vitest';
import { catalog, workingFigure } from './catalog';
import { previousWindow, readRange, windowOf } from './range';
import type { Series } from './series';
import { rowsOf, sortRows, toDelimited } from './table';

// Made-up figures.
const day = (d: number) => new Date(2026, 10, d);
const weight: Series = {
  metric: 'measurement.weight',
  label: 'Weight',
  unit: 'kg',
  slot: 0,
  points: [2, 3, 4, 9].map((d, i) => ({
    date: day(d),
    iso: `2026-11-0${d}`,
    value: i === 1 ? null : 80 + i,
    trend: 80 + i / 2,
  })),
};
const intake: Series = {
  metric: 'intake.kcal',
  label: 'Energy in',
  unit: 'kcal',
  slot: 1,
  points: [2, 3, 9].map((d) => ({ date: day(d), iso: `2026-11-0${d}`, value: 2000 + d, trend: null })),
};

describe('range', () => {
  it('reads the period from the address and writes the API window', () => {
    expect(windowOf(readRange(new URLSearchParams('range=30')))).toBe('last:30');
    expect(windowOf(readRange(new URLSearchParams('range=custom&from=2026-01-01&to=2026-02-14')))).toBe(
      'range:2026-01-01..2026-02-14',
    );
    expect(readRange(new URLSearchParams('range=custom&from=2026-03-01&to=2026-02-01')).period).toBe('90');
    expect(windowOf({ period: 'all' })).toBe('all');
  });

  it('compares with the same number of days just before', () => {
    expect(previousWindow(new Date(2026, 0, 31), new Date(2026, 1, 9))).toBe('range:2026-01-21..2026-01-30');
  });
});

describe('table', () => {
  it('has a row per day with each metric’s trend or value, and a week’s mean', () => {
    const rows = rowsOf([weight, intake], 'day');
    expect(rows.map((r) => r.values)).toEqual([
      [80, 2002],
      [80.5, 2003],
      [81, null],
      [81.5, 2009],
    ]);
    const weeks = rowsOf([weight, intake], 'week');
    expect(weeks).toHaveLength(2);
    expect(weeks[0]!.values).toEqual([80.5, 2002.5]);
  });

  it('sorts by a column with gaps last, and writes CSV', () => {
    const rows = sortRows(rowsOf([weight, intake], 'day'), 1, true);
    expect(rows.map((r) => r.values[1])).toEqual([2009, 2003, 2002, null]);
    const csv = toDelimited([weight, intake], rowsOf([weight, intake], 'day'), 'day', ',');
    expect(csv.split('\n')[0]).toBe('Date,Weight (kg),Energy in (kcal)');
    expect(csv.split('\n')[3]).toBe('2026-11-04,81,');
  });
});

describe('catalog', () => {
  it('adds measurement types under Body and finds each figure’s working', () => {
    const all = catalog([{ key: 'chest', label: 'Chest', valueKind: 'NUMBER' } as never]);
    expect(all.filter((m) => m.group === 'Body').map((m) => m.metric)).toEqual([
      'measurement.weight',
      'measurement.waist',
      'measurement.chest',
    ]);
    expect(workingFigure('measurement.weight')).toBe('weight.trend');
    expect(workingFigure('measurement.chest')).toBe('measurement.chest.trend');
    expect(workingFigure('sleep.duration')).toBeNull();
  });
});
