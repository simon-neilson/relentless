// How the day's calorie budget splits between macros, as Today's bars use it (FR-TRD-17). The
// sums mirror the server's CalorieBudgets.defaultMacros, so the card shows grams as shares change.
import type { DayResponse } from '../../api/types';

export const MACROS = {
  protein: 'intake.protein',
  fat: 'intake.fat',
  carbs: 'intake.carbs',
  fibre: 'intake.fibre',
} as const;

const KCAL = { protein: 4, fat: 9, carbs: 4 };

export interface MacroSplit {
  /** Shares of the budget, 0 to 1, for the split bar. */
  shares: { protein: number; fat: number; carbs: number };
  /** Grams at the day's budget; null with no budget. */
  grams: { protein: number; fat: number; carbs: number; fibre: number } | null;
  /** The macros with a goal of the person's own. */
  own: Set<string>;
}

/** The goals of the person's own on a day's macros, in grams, by stats metric. */
export function ownGoals(day: DayResponse | undefined): Map<string, number> {
  const goals = new Map<string, number>();
  for (const t of [...(day?.targets ?? [])].reverse()) {
    if (!t.byDefault && t.metric && t.value != null) goals.set(t.metric, t.value);
  }
  return goals;
}

const clamp01 = (n: number) => Math.min(1, Math.max(0, n));

export function macroSplit({
  budget,
  own,
  proteinPct,
  fatPct,
  fibrePerThousand,
}: {
  budget: number | null;
  own: Map<string, number>;
  proteinPct: number;
  fatPct: number;
  fibrePerThousand: number;
}): MacroSplit {
  const mine = new Set(Object.values(MACROS).filter((m) => own.has(m)));
  if (budget == null || budget <= 0) {
    return {
      shares: {
        protein: proteinPct / 100,
        fat: fatPct / 100,
        carbs: clamp01((100 - proteinPct - fatPct) / 100),
      },
      grams: null,
      own: mine,
    };
  }
  const protein = own.get(MACROS.protein) ?? (budget * proteinPct) / 100 / KCAL.protein;
  const fat = own.get(MACROS.fat) ?? (budget * fatPct) / 100 / KCAL.fat;
  const carbs =
    own.get(MACROS.carbs) ?? Math.max(0, (budget - protein * KCAL.protein - fat * KCAL.fat) / KCAL.carbs);
  const fibre = own.get(MACROS.fibre) ?? (budget / 1000) * fibrePerThousand;
  return {
    shares: {
      protein: clamp01((protein * KCAL.protein) / budget),
      fat: clamp01((fat * KCAL.fat) / budget),
      carbs: clamp01((carbs * KCAL.carbs) / budget),
    },
    grams: { protein, fat, carbs, fibre },
    own: mine,
  };
}
