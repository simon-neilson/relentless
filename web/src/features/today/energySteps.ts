// The day's energy as steps to the balance (FR-TRD-01): eating moves it towards a surplus, each part
// of the burn back towards a deficit, each row starting where the last one stopped, and the balance
// row lands where the steps end, with the target marked. Positions run along one axis, a deficit to
// the right (positive) and a surplus to the left (negative), from `low` to `high`: whole steps of
// TIDY kcal that hold zero, every row, the balance and the target. A row that rounds to nothing is
// left out. The phone works this out too (today/energy_steps.dart), because an open day's resting
// burn grows by the minute on the device, so testdata/energy_steps.json pins both (docs/RULES.md).

export type EnergyStepKind = 'eaten' | 'resting' | 'active' | 'steps' | 'workouts' | 'other';

export interface EnergyStep {
  kind: EnergyStepKind;
  kcal: number;
  from: number;
  to: number;
}

export interface EnergySteps {
  rows: EnergyStep[];
  /** Where the balance row ends: the deficit, negative for a surplus. Null with no balance yet. */
  deficit: number | null;
  /** The target's mark, or null with no deficit target. */
  target: number | null;
  low: number;
  high: number;
}

export interface EnergyStepsInput {
  eaten?: number | null;
  resting?: number | null;
  active?: number | null;
  /** Replace the active burn when the day has them. */
  parts?: { steps: number; workouts: number; other: number } | null;
  /** Eaten less burnt: negative is a deficit. */
  balance?: number | null;
  /** The deficit aimed for, as a position on the axis. */
  target?: number | null;
}

/** The axis runs in whole steps of this many kcal. */
export const TIDY = 250;

export function energySteps(input: EnergyStepsInput): EnergySteps {
  const rows: EnergyStep[] = [];
  let at = 0;
  const add = (kind: EnergyStepKind, kcal: number | null | undefined, sign = 1) => {
    if (kcal == null || Math.round(kcal) === 0) return;
    const to = at + sign * kcal;
    rows.push({ kind, kcal, from: at, to });
    at = to;
  };
  add('eaten', input.eaten, -1);
  add('resting', input.resting);
  if (input.parts) {
    add('steps', input.parts.steps);
    add('workouts', input.parts.workouts);
    add('other', input.parts.other);
  } else {
    add('active', input.active);
  }
  const deficit = input.balance == null ? null : -input.balance;
  const target = input.target ?? null;
  const reach = [0, ...rows.map((r) => r.to)];
  if (deficit != null) reach.push(deficit);
  if (target != null) reach.push(target);
  const low = Math.floor(Math.min(...reach) / TIDY) * TIDY;
  let high = Math.ceil(Math.max(...reach) / TIDY) * TIDY;
  if (high === low) high = low + TIDY;
  return { rows, deficit, target, low: low + 0, high: high + 0 };
}

/** Where `kcal` sits along the axis, from 0 at `low` to 1 at `high`. */
export function shareOf(steps: EnergySteps, kcal: number): number {
  return (kcal - steps.low) / (steps.high - steps.low);
}
