import { fixture } from '../../test/fixture';
import { describe, expect, it } from 'vitest';
import type { CalorieBudget, DayResponse, GoalProgress } from '../../api/types';
import { energyBudget, holdsWeight, isHoldingSteady, levelInWords } from './budget';
import sharedCases from '../../../../testdata/calorie_budget.json?raw';

// Made-up figures.
function day(overrides: Partial<DayResponse>): DayResponse {
  return {
    date: '2026-12-02',
    activeSource: 'device',
    estimatedBmr: { coverage: 1, leaningOnPrior: false, lowConfidence: false, value: 1700 },
    paramsHash: 'x',
    partial: true,
    status: 'OPEN',
    targets: [],
    waist: {},
    weight: {},
    out: 2400,
    intake: { kcal: 900 },
    ...overrides,
  } as DayResponse;
}

const deficit500 = {
  name: 'Deficit',
  metric: 'energy.balance',
  comparator: 'atMost',
  value: -500,
  unit: 'kcal',
  byDefault: false,
};

interface BudgetCase {
  name: string;
  out: number | null;
  eaten: number | null;
  budget: CalorieBudget | null;
}

// The cases the server's and the phone's tests run too (FR-TRD-07, D74).
const cases = (JSON.parse(sharedCases) as { cases: BudgetCase[] }).cases;

const STATUS = { ON_TRACK: 'onTrack', BEHIND: 'behind', OVER: 'over' } as const;
const BASIS = { DEFICIT: 'deficit', INTAKE_LIMIT: 'intakeLimit' } as const;

describe('energyBudget, against the cases the server runs too', () => {
  it.each(cases.map((c) => [c.name, c] as const))('%s', (_name, c) => {
    const budget = energyBudget(
      day({ out: c.out, intake: { kcal: c.eaten }, budget: c.budget ?? undefined }),
    );
    if (c.budget == null) {
      expect(budget).toBeNull();
      return;
    }
    expect(budget).toEqual({
      burn: c.budget.burn,
      targetDeficit: c.budget.targetDeficit,
      budget: c.budget.budget,
      eaten: c.budget.eaten,
      basis: BASIS[c.budget.basis!],
      left: c.budget.left,
      deficit: c.budget.deficit,
      severity: c.budget.severity,
      status: STATUS[c.budget.status!],
    });
  });
});

/** A budget as the server sends it, for a target deficit. */
function sent(targetDeficit: number): CalorieBudget {
  return {
    basis: 'DEFICIT',
    burn: 2400,
    targetDeficit,
    budget: 2400 - targetDeficit,
    eaten: 900,
    left: 1500 - targetDeficit,
    deficit: 1500,
    severity: 0,
    status: 'ON_TRACK',
  };
}

describe('holding steady', () => {
  const hold = {
    kind: 'MEASURED',
    metric: 'weight.trend',
    comparator: 'BETWEEN',
    target: 70,
    targetHigh: 72,
    cadence: 'ONGOING',
  } as GoalProgress;

  it('holds for a weight goal inside a range, unless a target deficit says otherwise', () => {
    expect(holdsWeight([hold])).toBe(true);
    expect(isHoldingSteady(day({}), [hold])).toBe(true);
    expect(isHoldingSteady(day({ targets: [deficit500], budget: sent(500) }), [hold])).toBe(false);
    expect(
      isHoldingSteady(day({ targets: [fixture({ ...deficit500, value: 0 })], budget: sent(0) }), []),
    ).toBe(true);
  });

  it('is not holding for a loss by a date that started above the range', () => {
    expect(holdsWeight([{ ...hold, cadence: 'BY_DATE', start: 80 }])).toBe(false);
    expect(holdsWeight([{ ...hold, cadence: 'BY_DATE', start: 71 }])).toBe(true);
  });

  it('says how far from level', () => {
    expect(levelInWords(150)).toBe('150 kcal over level');
    expect(levelInWords(-320)).toBe('320 kcal under level');
    expect(levelInWords(0.3)).toBe('level');
  });
});
