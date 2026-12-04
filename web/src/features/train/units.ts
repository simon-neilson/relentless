// Kilograms or pounds (FR-TRN-49, D63), as the phone has them. The server works everything out in
// kg; a weight typed in lb is kept as typed, with its unit, and shown that way. Only figures worked
// out from several sets (volumes, records, counted loads) are converted for showing.

import { useProfile } from '../settings/data';

export type WeightUnit = 'KG' | 'LB';

/** Kilograms in a pound, exactly. */
export const KG_PER_LB = 0.45359237;

/** "kg" or "lb", beside a number. */
export function symbol(unit: WeightUnit): string {
  return unit === 'LB' ? 'lb' : 'kg';
}

/** A unit from the API, or kg when it says nothing. */
export function unitOf(value: string | null | undefined): WeightUnit {
  return value === 'LB' ? 'LB' : 'KG';
}

export function toKg(amount: number, unit: WeightUnit): number {
  return unit === 'LB' ? amount * KG_PER_LB : amount;
}

export function fromKg(kg: number, unit: WeightUnit): number {
  return unit === 'LB' ? kg / KG_PER_LB : kg;
}

/** A load worked out in kg, as a number in [unit]: as it is in kg, to the nearest 0.5 in lb. */
export function loadIn(kg: number | null | undefined, unit: WeightUnit): number | null {
  if (kg == null) return null;
  return unit === 'LB' ? Math.round(fromKg(kg, unit) * 2) / 2 : kg;
}

/** A volume worked out in kg, in [unit], as a whole number or null. */
export function volumeIn(kg: number | null | undefined, unit: WeightUnit): number | null {
  return kg == null ? null : fromKg(kg, unit);
}

interface Typed {
  enteredAmount?: number | null;
  enteredUnit?: string | null;
  loadEntered?: number | null;
}

/** A set's weight as typed and its unit. Sets from before units were kept are kg. */
export function typedOf(set: Typed): { amount: number | null; unit: WeightUnit } {
  return { amount: set.enteredAmount ?? set.loadEntered ?? null, unit: unitOf(set.enteredUnit) };
}

/** The gym-weights default from the profile: kg until it says otherwise. */
export function useGymUnit(): WeightUnit {
  return unitOf(useProfile().data?.gymWeightUnit);
}
