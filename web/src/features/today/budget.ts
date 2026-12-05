// Today's calorie budget and the words for holding steady (FR-TRD-07, NFR-UX-12, SPEC §5.4).
// The server works the budget out and sends it with the day (D74); the web shows it and never
// sums it, so it agrees with the phone and the coach. The cases in testdata/calorie_budget.json
// pin the sums:
//
//   burn   = Estimated BMR for the whole day + active burn so far
//   budget = burn − target deficit
//   left   = budget − eaten

import type { CalorieBudget, DayResponse, GoalProgress } from '../../api/types';
import { whole } from '../../lib/format';

export type BudgetBasis = 'deficit' | 'intakeLimit';
export type BudgetStatus = 'onTrack' | 'behind' | 'over';

export interface EnergyBudget {
  burn: number;
  /** The deficit aimed for, in kcal; with a limit, the deficit the limit implies. */
  targetDeficit: number;
  budget: number;
  eaten: number;
  basis: BudgetBasis;
  /** kcal left: negative once over. */
  left: number;
  /** The deficit if nothing more is eaten: burn − eaten. */
  deficit: number;
  /** 0 while on track, rising to 1 as being over eats the whole target deficit. */
  severity: number;
  status: BudgetStatus;
}

const BASES: Record<NonNullable<CalorieBudget['basis']>, BudgetBasis> = {
  DEFICIT: 'deficit',
  INTAKE_LIMIT: 'intakeLimit',
};

const STATUSES: Record<NonNullable<CalorieBudget['status']>, BudgetStatus> = {
  ON_TRACK: 'onTrack',
  BEHIND: 'behind',
  OVER: 'over',
};

/** The day's budget as the server sent it, or null with none (no Estimated BMR, no target). */
export function energyBudget(day: DayResponse): EnergyBudget | null {
  const sent = day.budget;
  if (sent?.basis == null || sent.status == null) return null;
  const { burn, targetDeficit, budget, eaten, left, deficit, severity } = sent;
  if (
    burn == null ||
    targetDeficit == null ||
    budget == null ||
    eaten == null ||
    left == null ||
    deficit == null ||
    severity == null
  ) {
    return null;
  }
  return {
    burn,
    targetDeficit,
    budget,
    eaten,
    basis: BASES[sent.basis],
    left,
    deficit,
    severity,
    status: STATUSES[sent.status],
  };
}

/**
 * Holding steady: a target deficit of zero, or a goal that holds a weight with no target deficit
 * saying otherwise. Only the words change, never the sums.
 */
export function isHoldingSteady(day: DayResponse, goals: readonly GoalProgress[] | undefined): boolean {
  const budget = energyBudget(day);
  if (budget?.basis === 'deficit') return Math.round(budget.targetDeficit) === 0;
  return holdsWeight(goals);
}

/**
 * Whether the energy ring shows the balance as a surplus the person isn't aiming for, in red: a
 * surplus, unless they're holding steady or their target deficit is negative, so a surplus is the
 * plan. As the phone's isUnplannedSurplus.
 */
export function isUnplannedSurplus(day: DayResponse, balance: number | null, holding: boolean): boolean {
  if (balance == null || balance <= 0 || holding) return false;
  const budget = energyBudget(day);
  return !(budget?.basis === 'deficit' && budget.targetDeficit < 0);
}

/** A measured weight goal of about a figure, or between two, that isn't a loss or a gain. */
export function holdsWeight(goals: readonly GoalProgress[] | undefined): boolean {
  for (const goal of goals ?? []) {
    const metric = goal.metric ?? '';
    if (goal.kind === 'HABIT') continue;
    if (metric !== 'weight' && !metric.startsWith('weight.')) continue;
    const target = goal.target;
    if (target == null) continue;
    let low: number | null = null;
    let high: number | null = null;
    if (goal.comparator === 'EQUAL') {
      low = target * 0.99;
      high = target * 1.01;
    } else if (goal.comparator === 'BETWEEN') {
      low = target;
      high = goal.targetHigh ?? target;
    }
    if (low == null || high == null) continue;
    if (goal.cadence === 'BY_DATE') {
      const start = goal.start ?? null;
      if (start != null && start >= low && start <= high) return true;
    } else if (goal.cadence !== 'WEEKLY' && goal.cadence !== 'MONTHLY') {
      return true;
    }
  }
  return false;
}

/** "150 kcal over level", "320 kcal under level" or "level". Positive is a surplus. */
export function levelInWords(balance: number | null | undefined): string {
  if (balance == null) return '–';
  if (Math.round(balance) === 0) return 'level';
  const amount = whole(Math.abs(balance));
  return balance > 0 ? `${amount} kcal over level` : `${amount} kcal under level`;
}
