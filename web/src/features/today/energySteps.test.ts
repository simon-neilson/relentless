import { describe, expect, it } from 'vitest';
import { energySteps, type EnergyStepsInput } from './energySteps';
import sharedCases from '../../../../testdata/energy_steps.json?raw';

interface Case {
  name: string;
  in: EnergyStepsInput;
  out: ReturnType<typeof energySteps>;
}

// The cases the phone runs too, so the two can't drift apart.
describe('energySteps', () => {
  for (const c of (JSON.parse(sharedCases) as { cases: Case[] }).cases) {
    it(c.name, () => {
      const got = energySteps(c.in);
      expect(got.rows.map((r) => r.kind)).toEqual(c.out.rows.map((r) => r.kind));
      got.rows.forEach((r, i) => {
        const want = c.out.rows[i]!;
        expect(r.kcal).toBeCloseTo(want.kcal, 9);
        expect(r.from).toBeCloseTo(want.from, 9);
        expect(r.to).toBeCloseTo(want.to, 9);
      });
      expect(got.deficit).toBe(c.out.deficit);
      expect(got.target).toBe(c.out.target);
      expect(got.low).toBe(c.out.low);
      expect(got.high).toBe(c.out.high);
    });
  }
});
