import { describe, expect, it } from 'vitest';
import type { DayResponse, GoalProgress } from '../../api/types';
import { energyBudget, holdsWeight, isHoldingSteady, levelInWords } from './budget';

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
};

describe('energyBudget', () => {
  it('takes the target deficit off the burn', () => {
    const budget = energyBudget(day({ targets: [deficit500] }))!;
    expect(budget.budget).toBe(1900);
    expect(budget.left).toBe(1000);
    expect(budget.deficit).toBe(1500);
    expect(budget.status).toBe('onTrack');
  });

  it('is behind while some deficit is left, and over once it has gone', () => {
    expect(energyBudget(day({ targets: [deficit500], intake: { kcal: 2100 } }))!.status).toBe('behind');
    expect(energyBudget(day({ targets: [deficit500], intake: { kcal: 2400 } }))!.status).toBe('over');
  });

  it('uses a calorie limit when there is no target deficit', () => {
    const limit = { name: 'Limit', metric: 'intake.kcal', comparator: 'atMost', value: 2000, unit: 'kcal' };
    const budget = energyBudget(day({ targets: [limit] }))!;
    expect(budget.basis).toBe('intakeLimit');
    expect(budget.budget).toBe(2000);
    expect(budget.targetDeficit).toBe(400);
  });

  it('has nothing to say without a burn or a target', () => {
    expect(energyBudget(day({ out: null }))).toBeNull();
    expect(energyBudget(day({}))).toBeNull();
    const floor = { ...deficit500, comparator: 'atLeast' };
    expect(energyBudget(day({ targets: [floor] }))).toBeNull();
  });
});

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
    expect(isHoldingSteady(day({ targets: [deficit500] }), [hold])).toBe(false);
    expect(isHoldingSteady(day({ targets: [{ ...deficit500, value: 0 }] }), [])).toBe(true);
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
