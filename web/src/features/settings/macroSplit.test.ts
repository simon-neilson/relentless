import { describe, expect, it } from 'vitest';
import { macroSplit, ownGoals } from './macroSplit';

// Made-up figures.
describe('macroSplit (FR-TRD-17)', () => {
  it('shares the budget like the server, carbs taking the rest', () => {
    const split = macroSplit({
      budget: 2000,
      own: new Map(),
      proteinPct: 25,
      fatPct: 30,
      fibrePerThousand: 14,
    });
    expect(split.grams?.protein).toBeCloseTo(125);
    expect(split.grams?.fat).toBeCloseTo(66.67, 1);
    expect(split.grams?.carbs).toBeCloseTo(225);
    expect(split.grams?.fibre).toBeCloseTo(28);
    expect(split.shares.carbs).toBeCloseTo(0.45);
  });

  it('puts a goal of your own in place of its share', () => {
    const own = ownGoals({
      targets: [
        { metric: 'intake.protein', value: 160, byDefault: false },
        { metric: 'intake.fat', value: 60, byDefault: true },
      ],
    } as never);
    const split = macroSplit({ budget: 2000, own, proteinPct: 25, fatPct: 30, fibrePerThousand: 14 });
    expect(split.own.has('intake.protein')).toBe(true);
    expect(split.own.has('intake.fat')).toBe(false);
    expect(split.grams?.protein).toBe(160);
    expect(split.shares.protein).toBeCloseTo(0.32);
    expect(split.grams?.carbs).toBeCloseTo((2000 - 640 - 600) / 4);
  });

  it('has shares but no grams without a budget, and carbs never below nothing', () => {
    expect(
      macroSplit({ budget: null, own: new Map(), proteinPct: 30, fatPct: 30, fibrePerThousand: 14 }).grams,
    ).toBeNull();
    const tight = macroSplit({
      budget: 1000,
      own: new Map([['intake.protein', 200]]),
      proteinPct: 25,
      fatPct: 30,
      fibrePerThousand: 14,
    });
    expect(tight.grams?.carbs).toBe(0);
  });
});
