// Training numbers as the phone shows them (TrainFormat): tabular figures, no needless decimals,
// a true minus sign, and an en dash for a missing value.

import { MISSING } from '../../lib/format';
import { loadIn, symbol, typedOf, volumeIn, type WeightUnit } from './units';

const loadFormat = new Intl.NumberFormat('en-AU', { maximumFractionDigits: 2 });
const volumeFormat = new Intl.NumberFormat('en-AU', { maximumFractionDigits: 0 });
const percentFormat = new Intl.NumberFormat('en-AU', {
  minimumFractionDigits: 1,
  maximumFractionDigits: 1,
  signDisplay: 'always',
});

type Num = number | null | undefined;

/** A load: 98.2, 40, 42.5. */
export function load(kg: Num): string {
  return kg == null ? MISSING : loadFormat.format(kg);
}

/** A volume, to the kilogram: 5,202. */
export function volume(kg: Num): string {
  return kg == null ? MISSING : volumeFormat.format(Math.round(kg));
}

/** A volume worked out in kg, shown in [unit] with it (FR-TRN-49): "4,321 lb". */
export function volumeText(kg: Num, unit: WeightUnit): string {
  return `${volume(volumeIn(kg, unit))} ${symbol(unit)}`;
}

/** A load worked out in kg, shown in [unit] with it, to the half pound in lb: "143.5 lb". */
export function loadText(kg: Num, unit: WeightUnit): string {
  return `${load(loadIn(kg, unit))} ${symbol(unit)}`;
}

/** A signed percentage: +15.3%, −0.6%. */
export function percent(value: Num): string {
  return value == null ? MISSING : `${percentFormat.format(value).replace('-', '−')}%`;
}

/** A percentage without its sign, after an arrow: ▲ 15.3%. */
export function arrowPercent(value: Num): string {
  if (value == null) return MISSING;
  const size = percentFormat.format(Math.abs(value)).replace('+', '');
  return value > 0 ? `▲ ${size}%` : value < 0 ? `▼ ${size}%` : `${size}%`;
}

/** "98.2 × 7", or "65 kg × 7" with the [unit] of a weight typed in the other unit (FR-TRN-49). */
export function set(kg: Num, reps: number | null | undefined, unit?: string): string {
  return `${[load(kg), kg != null ? unit : undefined].filter(Boolean).join(' ')} × ${reps ?? MISSING}`;
}

/** A set as typed, always with its unit, where no exercise's unit is shown: "135 lb × 8". */
export function typedSet(s: {
  enteredAmount?: number | null;
  enteredUnit?: string | null;
  loadEntered?: number | null;
  reps?: number | null;
}): string {
  const typed = typedOf(s);
  return set(typed.amount, s.reps, symbol(typed.unit));
}

/** How a block's status reads beside its name. */
export function blockStatus(status: string | undefined, endedAt?: string | null): string {
  switch (status) {
    case 'ACTIVE':
      return 'running';
    case 'PLANNED':
      return 'planned';
    case 'COMPLETED':
      return endedAt ? `finished ${shortDay(endedAt)}` : 'finished';
    default:
      return '';
  }
}

const dayFormat = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });
const dayYearFormat = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short', year: 'numeric' });

/** "3 Dec", from an ISO date or instant. */
export function shortDay(iso: string | null | undefined): string {
  if (!iso) return MISSING;
  const date = new Date(iso.length === 10 ? `${iso}T00:00:00` : iso);
  return Number.isNaN(date.getTime()) ? MISSING : dayFormat.format(date);
}

/** "3 Dec 2026". */
export function longDay(iso: string | null | undefined): string {
  if (!iso) return MISSING;
  const date = new Date(iso.length === 10 ? `${iso}T00:00:00` : iso);
  return Number.isNaN(date.getTime()) ? MISSING : dayYearFormat.format(date);
}

/** Minutes between two instants, or null while one is missing. */
export function minutesBetween(
  start: string | null | undefined,
  end: string | null | undefined,
): number | null {
  if (!start || !end) return null;
  const minutes = Math.round((new Date(end).getTime() - new Date(start).getTime()) / 60_000);
  return Number.isFinite(minutes) && minutes >= 0 ? minutes : null;
}

const oneDecimalFormat = new Intl.NumberFormat('en-AU', { maximumFractionDigits: 1 });

/** Sets a week: 12.5, 8. */
export function oneDecimal(value: Num): string {
  return value == null ? MISSING : oneDecimalFormat.format(value);
}

type SetFigures = {
  loadEntered?: number | null;
  enteredAmount?: number | null;
  enteredUnit?: string | null;
  reps?: number | null;
  durationSeconds?: number | null;
  distanceMeters?: number | null;
  count?: number | null;
  value?: number | null;
};

/** A time as the phone's timer shows it: 0:45, 12:05, 1:04:07. */
export function clock(seconds: number | null | undefined): string {
  if (seconds == null) return MISSING;
  const s = Math.max(0, Math.round(seconds));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const rest = String(s % 60).padStart(2, '0');
  return h > 0 ? `${h}:${String(m).padStart(2, '0')}:${rest}` : `${m}:${rest}`;
}

/**
 * A set's figures for what its exercise records (FR-TRN-40), as the phone gives them: "60 × 8",
 * "0:45", "400 m · 1:35", "12", "7 points", or "Done". Weight and reps when it says nothing. The
 * weight shows as typed (FR-TRN-49), with its unit when that isn't the exercise's [weightUnit].
 */
export function setFigures(
  records: readonly string[] | null | undefined,
  s: SetFigures,
  unit?: string | null,
  weightUnit: WeightUnit = 'KG',
): string {
  const q = new Set(records && records.length > 0 ? records : ['WEIGHT', 'REPS']);
  const parts: string[] = [];
  const typed = typedOf(s);
  if (q.has('WEIGHT') || q.has('REPS'))
    parts.push(set(typed.amount, s.reps, typed.unit === weightUnit ? undefined : symbol(typed.unit)));
  if (q.has('DISTANCE')) {
    const m = s.distanceMeters;
    parts.push(
      m == null ? MISSING : m >= 1000 ? `${loadFormat.format(m / 1000)} km` : `${volumeFormat.format(m)} m`,
    );
  }
  if (q.has('TIME')) parts.push(clock(s.durationSeconds));
  if (q.has('COUNT')) parts.push(s.count == null ? MISSING : String(s.count));
  if (q.has('NUMBER'))
    parts.push(s.value == null ? MISSING : [load(s.value), unit].filter(Boolean).join(' '));
  return parts.length === 0 ? 'Done' : parts.join(' · ');
}

/** How a set's effort is entered and shown (`training.effortScale`, FR-TRN-12). Stored as RPE. */
export type EffortScale = 'rpe' | 'rir';

/** The efforts offered: RPE 6 to 10 in halves, or 5 to 0 reps left. */
export const EFFORT_CHOICES: Record<EffortScale, number[]> = {
  rpe: [6, 6.5, 7, 7.5, 8, 8.5, 9, 9.5, 10],
  rir: [5, 4, 3, 2, 1, 0],
};

/** The RPE stored for [value] on [scale]: RIR 2 is RPE 8. */
export function toRpe(value: number, scale: EffortScale): number {
  return scale === 'rir' ? 10 - value : value;
}

/** [rpe] on [scale]. */
export function fromRpe(rpe: number, scale: EffortScale): number {
  return scale === 'rir' ? 10 - rpe : rpe;
}

/** A set's effort as it reads beside its figures: "@ 8", "@ 7.5" or "2 RIR"; empty with none. */
export function effort(rpe: number | null | undefined, scale: EffortScale): string {
  if (rpe == null) return '';
  const value = oneDecimalFormat.format(fromRpe(rpe, scale));
  return scale === 'rir' ? `${value} RIR` : `@ ${value}`;
}

/** [figures] with the set's effort after them: "100 × 8 · @ 8". */
export function withEffort(figures: string, rpe: number | null | undefined, scale: EffortScale): string {
  const e = effort(rpe, scale);
  return e ? `${figures} · ${e}` : figures;
}

/** Whether an exercise's sets are weight and reps: what it says, or weight and reps when it says nothing. */
export function isWeightAndReps(records: readonly string[] | null | undefined): boolean {
  if (!records || records.length === 0) return true;
  return records.includes('WEIGHT') && records.includes('REPS');
}
