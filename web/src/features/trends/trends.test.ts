import { describe, expect, it } from 'vitest';
import { catalog, workingFigure } from './catalog';
import { previousWindow, readRange, windowOf } from './range';
import { measurementKey, overrideMetric, parseNumber } from './edits';
import { extentOf, latestReading, missingRuns, trendRuns, type Point, type Series } from './series';
import { columnsOf, rowsOf, sortRows, toDelimited } from './table';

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
  it('has a row per day with data, a reading and a trend column for a measurement, and a week’s mean', () => {
    expect(columnsOf([weight, intake]).map((c) => c.label)).toEqual([
      'Weight reading',
      'Weight trend',
      'Energy in',
    ]);
    const rows = rowsOf([weight, intake], 'day');
    // 3 Nov has no weigh-in, so its held trend isn't shown as if it were one.
    expect(rows.map((r) => r.values)).toEqual([
      [80, 80, 2002],
      [null, null, 2003],
      [82, 81, null],
      [83, 81.5, 2009],
    ]);
    const weeks = rowsOf([weight, intake], 'week');
    expect(weeks).toHaveLength(2);
    expect(weeks[0]!.values).toEqual([81, 80.5, 2002.5]);
  });

  it('sorts by a column with gaps last, and writes CSV', () => {
    const rows = sortRows(rowsOf([weight, intake], 'day'), 2, true);
    expect(rows.map((r) => r.values[2])).toEqual([2009, 2003, 2002, null]);
    const byWeight = sortRows(rowsOf([weight, intake], 'day'), 0, true);
    expect(byWeight.map((r) => r.values[0])).toEqual([83, 82, 80, null]);
    const csv = toDelimited([weight, intake], rowsOf([weight, intake], 'day'), 'day', ',');
    expect(csv.split('\n')[0]).toBe('Date,Weight reading (kg),Weight trend (kg),Energy in (kcal)');
    expect(csv.split('\n')[2]).toBe('2026-11-03,,,2003');
  });
});

describe('readings and the trend', () => {
  // Readings on 1, 3 and 30 Sep, with the trend held on every day between, as the API sends it.
  const sept = (d: number) => new Date(2026, 8, d);
  const held: Point[] = Array.from({ length: 30 }, (_, i) => {
    const d = i + 1;
    const value = d === 1 ? 90 : d === 3 ? 91 : d === 30 ? 89 : null;
    const trend = d < 3 ? 90 : d < 30 ? 90.1 : 90;
    return { date: sept(d), iso: `2026-09-${String(d).padStart(2, '0')}`, value, trend };
  });
  const series: Series = { metric: 'measurement.weight', label: 'Weight', unit: 'kg', slot: 0, points: held };

  it('draws the trend only through readings, breaking it across a long gap', () => {
    const runs = trendRuns(held);
    expect(runs.map((run) => run.map((p) => p.iso))).toEqual([['2026-09-01', '2026-09-03'], ['2026-09-30']]);
  });

  it('shades only a gap the trend doesn’t join, and every empty day for a daily metric', () => {
    expect(missingRuns(held, sept(1), sept(30))).toEqual([[sept(4), sept(29)]]);
    const daily: Point[] = [1, 2, 5].map((d) => ({ date: sept(d), iso: '', value: 1, trend: null }));
    expect(missingRuns(daily, sept(1), sept(6))).toEqual([
      [sept(3), sept(4)],
      [sept(6), sept(6)],
    ]);
  });

  it('scales to readings and the trend on their days, and finds the newest reading', () => {
    const [low, high] = extentOf(series);
    expect(low).toBeCloseTo(89 - 0.16);
    expect(high).toBeCloseTo(91 + 0.16);
    expect(latestReading(held)?.iso).toBe('2026-09-30');
  });
});

describe('edits', () => {
  it('knows which metrics are readings, device figures, and reads typed numbers', () => {
    expect(measurementKey('measurement.weight')).toBe('weight');
    expect(measurementKey('measurement.weight.trend')).toBeNull();
    expect(measurementKey('intake.kcal')).toBeNull();
    expect(overrideMetric('activity.steps')).toBe('STEPS');
    expect(overrideMetric('activity.activeKcal')).toBe('ACTIVE_KCAL');
    expect(overrideMetric('sleep.duration')).toBeNull();
    expect(parseNumber(' 101,4 ')).toBe(101.4);
    expect(parseNumber('12a')).toBeNull();
    expect(parseNumber('')).toBeNull();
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

describe('your normal on a chart (FR-TRD-13)', () => {
  it('widens the scale to take in the band', async () => {
    const points = [
      { date: new Date(2026, 5, 1), iso: '2026-06-01', value: 10, trend: null },
      { date: new Date(2026, 5, 2), iso: '2026-06-02', value: 12, trend: null },
    ];
    const [low, high] = extentOf({
      metric: 'm',
      label: 'M',
      unit: null,
      slot: 0,
      points,
      normal: { low: 4, high: 20 },
    });

    expect(low).toBeLessThanOrEqual(4);
    expect(high).toBeGreaterThanOrEqual(20);
  });
});
