import { fixture } from '../../test/fixture';
import { describe, expect, it } from 'vitest';
import { entryAmount } from '../entries/entryClass';
import { bodyUnit, bodyValue, goalIn, normalsIn, readingIn, trendIn, type Goal } from './bodyUnits';

/** Body weight in pounds (FR-MEAS-02, D63). Made-up figures. */
describe('body weight units', () => {
  it('shows a figure in kg in lb, and leaves anything else', () => {
    expect(bodyValue(45.359237, 'kg', 'LB')).toBeCloseTo(100, 9);
    expect(bodyUnit('kg', 'LB')).toBe('lb');
    expect(bodyValue(90, 'cm', 'LB')).toBe(90);
    expect(bodyValue(80, 'kg', 'KG')).toBe(80);
  });

  it('keeps a weigh-in typed in lb as typed, and converts one from a device to 0.1', () => {
    expect(readingIn({ value: 99.79, unit: 'kg', entered: 220, enteredUnit: 'lb' }, 'LB')).toEqual({
      value: 220,
      unit: 'lb',
    });
    expect(readingIn({ value: 80, unit: 'kg' }, 'LB')).toEqual({ value: 176.4, unit: 'lb' });
    expect(readingIn({ value: 99.79, unit: 'kg', entered: 220, enteredUnit: 'lb' }, 'KG')).toEqual({
      value: 99.79,
      unit: 'kg',
    });
    expect(
      entryAmount(
        fixture({
          kind: 'MEASUREMENT',
          measurement: fixture({ valueKind: 'NUMBER', value: 80, unit: 'kg' }),
        }),
        'LB',
      ),
    ).toBe('176.4 lb');
  });

  it('converts a trend in kg, and only that', () => {
    const trend = trendIn(
      fixture({
        unit: 'kg',
        latest: 45.359237,
        series: [fixture({ date: '2026-11-01', value: 45.359237, trend: 45.359237 })],
      }),
      'LB',
    );
    expect(trend.unit).toBe('lb');
    expect(trend.latest).toBeCloseTo(100, 9);
    expect(trend.series?.[0]?.trend).toBeCloseTo(100, 9);
    const steps: Parameters<typeof trendIn>[0] = fixture({ unit: 'steps', latest: 9000 });
    expect(trendIn(steps, 'LB')).toBe(steps);
  });

  it('shows a goal in kg, its milestones and its parts in lb', () => {
    const goal = goalIn(
      fixture<Goal>({
        unit: 'kg',
        value: 90.718474,
        target: 81.6466266,
        parts: [{ value: 45.359237 }],
        milestones: { toGo: 4.5359237, items: [{ value: 86.1825503 }] },
      }),
      'LB',
    );
    expect(goal.unit).toBe('lb');
    expect(goal.value).toBeCloseTo(200, 6);
    expect(goal.target).toBeCloseTo(180, 6);
    expect(goal.parts?.[0]?.value).toBeCloseTo(100, 6);
    expect(goal.milestones?.toGo).toBeCloseTo(10, 6);
    expect(goal.milestones?.items?.[0]?.value).toBeCloseTo(190, 6);
  });

  it('converts only the normals in kg', () => {
    const out = normalsIn(
      fixture({
        normals: [
          fixture({ metric: 'measurement.weight', unit: 'kg', low: 45.359237, high: 90.718474 }),
          fixture({ metric: 'measurement.waist', unit: 'cm', low: 80, high: 90 }),
        ],
      }),
      'LB',
    );
    expect(out.normals?.[0]?.low).toBeCloseTo(100, 9);
    expect(out.normals?.[0]?.unit).toBe('lb');
    expect(out.normals?.[1]).toEqual({ metric: 'measurement.waist', unit: 'cm', low: 80, high: 90 });
  });
});
