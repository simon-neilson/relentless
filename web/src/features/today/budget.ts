// Today's calorie budget and the words for holding steady. The same sums as the phone's
// EnergyBudget and holding_steady.dart (FR-TRD-07, NFR-UX-12, SPEC §5.4):
//
//   burn   = Estimated BMR for the whole day + active burn so far
//   budget = burn − target deficit
//   left   = budget − eaten

import type { DayResponse, GoalProgress, TargetView } from '../../api/types';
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

const CEILINGS = ['atMost', 'about'];

/** The target deficit from a daily balance target that caps the balance ("at most −500"). */
export function targetDeficitOf(targets: readonly TargetView[]): number | null {
  for (const metric of ['energy.balance', 'energy.balanceSmoothed']) {
    const target = targets.find((t) => t.metric === metric && CEILINGS.includes(t.comparator ?? ''));
    if (target?.value != null) return -target.value;
  }
  return null;
}

/** A daily calorie limit: an intake.kcal target of at most, or about. */
export function intakeLimitOf(targets: readonly TargetView[]): number | null {
  const target = targets.find((t) => t.metric === 'intake.kcal' && CEILINGS.includes(t.comparator ?? ''));
  return target?.value ?? null;
}

/** The day's budget, or null with no Estimated BMR or no target deficit or limit. */
export function energyBudget(day: DayResponse): EnergyBudget | null {
  const burn = day.out;
  if (burn == null) return null;
  const eaten = day.intake?.kcal ?? 0;
  const targets = day.targets ?? [];
  const deficit = targetDeficitOf(targets);
  if (deficit != null) return make(burn, deficit, burn - deficit, eaten, 'deficit');
  const limit = intakeLimitOf(targets);
  if (limit != null) return make(burn, burn - limit, limit, eaten, 'intakeLimit');
  return null;
}

function make(
  burn: number,
  targetDeficit: number,
  budget: number,
  eaten: number,
  basis: BudgetBasis,
): EnergyBudget {
  const left = budget - eaten;
  const scale = targetDeficit > 0 ? targetDeficit : burn * 0.1;
  const severity = left >= 0 ? 0 : scale <= 0 ? 1 : Math.min(1, -left / scale);
  const status: BudgetStatus = left >= 0 ? 'onTrack' : severity < 1 ? 'behind' : 'over';
  return { burn, targetDeficit, budget, eaten, basis, left, deficit: burn - eaten, severity, status };
}

/**
 * Holding steady: a target deficit of zero, or a goal that holds a weight with no target deficit
 * saying otherwise. Only the words change, never the sums.
 */
export function isHoldingSteady(day: DayResponse, goals: readonly GoalProgress[] | undefined): boolean {
  const deficit = targetDeficitOf(day.targets ?? []);
  if (deficit != null) return Math.round(deficit) === 0;
  return holdsWeight(goals);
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
