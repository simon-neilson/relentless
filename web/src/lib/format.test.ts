import { describe, expect, it } from 'vitest';
import {
  change,
  hoursAndMinutes,
  inUnit,
  isCount,
  MISSING,
  nearest,
  oneDp,
  pace,
  places,
  tidy,
  weighIn,
  whole,
} from './format';
import { addDays, dayShareAt, formatDay, formatTime, isoDate, parseIsoDate } from './dates';
import unitCases from '../../../testdata/unit_places.json?raw';

describe('format', () => {
  it('writes whole numbers with separators and a true minus', () => {
    expect(whole(1954.4)).toBe('1,954');
    expect(whole(-1052)).toBe('−1,052');
    expect(whole(null)).toBe(MISSING);
  });

  it('rounds a half away from zero, as the phone and the server do', () => {
    expect(nearest(2.5)).toBe(3);
    expect(nearest(-2.5)).toBe(-3);
    expect(whole(-153.5)).toBe('−154');
    expect(whole(-0.4)).toBe('0');
  });

  it('writes a working’s numbers without places they don’t need', () => {
    expect(tidy(21)).toBe('21');
    expect(tidy(1.934)).toBe('1.93');
    expect(tidy(0.0394)).toBe('0.0394');
    expect(tidy(0.5)).toBe('0.50');
    expect(tidy(null)).toBe(MISSING);
    expect(weighIn(89.4)).toBe('89.4');
    expect(weighIn(8.95)).toBe('8.95');
    expect(change(1.934, 2)).toBe('+1.93');
    expect(change(-0.11, 2)).toBe('−0.11');
    expect(change(743, 0)).toBe('+743');
  });

  it('writes one place, changes with a sign, hours and paces', () => {
    expect(oneDp(84.62)).toBe('84.6');
    expect(change(0.4)).toBe('+0.4');
    expect(change(-0.2)).toBe('−0.2');
    expect(hoursAndMinutes(7.25)).toBe('7 h 15 m');
    expect(pace(5.7)).toBe('5:42');
    expect(inUnit(8412.3, 'steps')).toBe('8,412');
    expect(inUnit(91.04, 'cm')).toBe('91.0');
  });
});

describe('dates', () => {
  it('reads and writes the API date', () => {
    const day = parseIsoDate('2026-03-01');
    expect(day && isoDate(day)).toBe('2026-03-01');
    expect(parseIsoDate('2026-02-30')).toBeNull();
    expect(isoDate(addDays(new Date(2026, 1, 28), 1))).toBe('2026-03-01');
  });

  it('shows days and times as people read them', () => {
    expect(formatDay(new Date(2026, 11, 2))).toBe('Wed 2 Dec');
    expect(formatTime('06:40:00')).toBe('6:40 am');
    expect(formatTime('12:45')).toBe('12:45 pm');
    expect(formatTime('00:05')).toBe('12:05 am');
  });

  it('measures how far through the day it is', () => {
    const day = new Date(2026, 11, 2);
    expect(dayShareAt(day, new Date(2026, 11, 2, 12))).toBeCloseTo(0.5);
    expect(dayShareAt(day, new Date(2026, 11, 3, 1))).toBe(1);
  });
});

// The cases the phone runs too (docs/RULES.md).
describe('unit places', () => {
  const cases = (
    JSON.parse(unitCases) as { cases: { unit: string | null; places: number; count: boolean }[] }
  ).cases;
  it.each(cases)('$unit', ({ unit, places: expected, count }) => {
    expect(places(unit)).toBe(expected);
    expect(isCount(unit)).toBe(count);
  });
});
