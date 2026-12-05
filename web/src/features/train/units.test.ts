import { fixture } from '../../test/fixture';
import { describe, expect, it } from 'vitest';
import { gridToDelimited } from './grid';
import { loadText, set, setFigures, typedSet, volumeText } from './format';
import { fromKg, loadIn, toKg, typedOf, unitOf, volumeIn } from './units';

/** Pounds and kilograms on the web (FR-TRN-49, D63). Made-up figures. */
describe('weight units', () => {
  it('a pound is exactly 0.45359237 kg, both ways', () => {
    expect(toKg(15, 'LB')).toBeCloseTo(6.80388555, 9);
    expect(fromKg(toKg(15, 'LB'), 'LB')).toBeCloseTo(15, 9);
    expect(toKg(60, 'KG')).toBe(60);
    expect(unitOf('LB')).toBe('LB');
    expect(unitOf(null)).toBe('KG');
  });

  it('shows figures worked out in kg to the half pound', () => {
    expect(loadIn(100, 'LB')).toBe(220.5);
    expect(loadIn(100, 'KG')).toBe(100);
    expect(loadText(100, 'LB')).toBe('220.5 lb');
    expect(volumeText(1000, 'LB')).toBe('2,205 lb');
    expect(volumeIn(null, 'LB')).toBeNull();
  });

  it('keeps a set as typed, and sets from before units are kg', () => {
    expect(typedOf({ loadEntered: 6.8039, enteredAmount: 15, enteredUnit: 'LB' })).toEqual({
      amount: 15,
      unit: 'LB',
    });
    expect(typedOf({ loadEntered: 60 })).toEqual({ amount: 60, unit: 'KG' });
  });

  it('carries a set’s unit beside an exercise in the other one', () => {
    const lbSet = { loadEntered: 61.235, enteredAmount: 135, enteredUnit: 'LB', reps: 8 };
    const kgSet = { loadEntered: 65, enteredAmount: 65, enteredUnit: 'KG', reps: 8 };
    expect(setFigures(null, lbSet, null, 'LB')).toBe('135 × 8');
    expect(setFigures(null, kgSet, null, 'LB')).toBe('65 kg × 8');
    expect(setFigures(null, kgSet)).toBe('65 × 8');
    expect(typedSet(lbSet)).toBe('135 lb × 8');
    expect(set(null, 8, 'kg')).toBe('– × 8');
  });

  it('copies the block grid in the unit asked for', () => {
    const grid: Parameters<typeof gridToDelimited>[0] = fixture({
      weeks: 1,
      sessions: [
        {
          name: 'Push',
          cells: [{ week: 1, volume: 1000 }],
          exercises: [],
        },
      ],
      weekTotals: [{ week: 1, volume: 1000 }],
    });
    expect(gridToDelimited(grid, ',', 'LB').split('\n')[1]).toBe('Push,,2205');
    expect(gridToDelimited(grid, ',').split('\n')[1]).toBe('Push,,1000');
  });
});
