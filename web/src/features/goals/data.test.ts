import { describe, expect, it } from 'vitest';
import { yearEarlier } from './data';

describe("a goal's year-earlier line (FR-GOAL-16)", () => {
  it('is the same days a year before', () => {
    expect(yearEarlier('2026-03-01', '2026-05-31')).toBe('range:2025-03-01..2025-05-31');
  });

  it('moves a leap day to the 28th', () => {
    expect(yearEarlier('2028-02-29', '2028-03-10')).toBe('range:2027-02-28..2027-03-10');
  });
});
