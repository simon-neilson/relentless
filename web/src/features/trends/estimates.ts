// Estimates worked out from measurements (FR-MEAS-06 to FR-MEAS-08): fetching them, and the plain
// sums the page shows. Every equation and its words come from the API, so a new one needs no change
// here.

import { useQuery } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';

export type EstimateResponse = components['schemas']['EstimateResponse'];
export type EstimateSummary = components['schemas']['EstimateSummary'];
export type EstimateEquation = components['schemas']['EstimateEquation'];
export type EstimatePoint = components['schemas']['EstimatePoint'];
export type EstimateNeeds = components['schemas']['EstimateNeeds'];
export type EstimateChange = components['schemas']['EstimateChange'];
export type EstimateDriver = components['schemas']['EstimateDriver'];

export function useEstimates() {
  return useQuery({
    queryKey: ['estimates'],
    queryFn: async () => data(await api.GET('/api/v1/trends/estimates')),
  });
}

export function useEstimate(key: string, window: string) {
  return useQuery({
    queryKey: ['estimate', key, window],
    queryFn: async () =>
      data(await api.GET('/api/v1/trends/estimates/{key}', { params: { path: { key }, query: { window } } })),
    placeholderData: (previous) => (previous?.equation?.key === key ? previous : undefined),
  });
}

/** A value with the equation's decimals, in en-AU. */
export function fixed(value: number | null | undefined, decimals: number): string {
  if (value == null || !Number.isFinite(value)) return '–';
  return value.toLocaleString('en-AU', { minimumFractionDigits: decimals, maximumFractionDigits: decimals });
}

/** A change with its sign: +1.5, −3. */
export function signed(value: number, decimals: number): string {
  const text = fixed(Math.abs(value), decimals);
  if (Number(text.replace(/,/g, '')) === 0) return text;
  return `${value < 0 ? '−' : '+'}${text}`;
}

/** The unit as it's read: a ratio has none. */
export function unitText(unit: string | null | undefined): string {
  return !unit || unit === 'ratio' ? '' : unit;
}

/** The measured inputs a day's estimate came from, as "waist at midpoint and upper thigh". */
export function inputNames(point: EstimatePoint): string {
  const names = (point.terms ?? [])
    .filter((t) => t.measuredOn)
    .map((t) => (t.label ?? t.input ?? '').toLowerCase())
    .filter(Boolean);
  if (names.length <= 1) return names.join('');
  return `${names.slice(0, -1).join(', ')} and ${names[names.length - 1]}`;
}

/** Why an estimate is shown with a note. */
export function cautionText(caution: string): string {
  switch (caution) {
    case 'OUTSIDE_AGES':
      return 'You’re outside the ages this equation was made for, so it may be less accurate.';
    case 'OUTSIDE_BMIS':
      return 'Your BMI is outside the range this equation was made for, so it may be less accurate.';
    case 'BELOW_ZERO':
      return 'The equation gave less than zero, which means very little. It’s shown as zero.';
    default:
      return caution;
  }
}

const PROFILE: Record<string, string> = {
  sex: 'your sex',
  dateOfBirth: 'your date of birth',
  height: 'your height',
};

/** The profile facts an estimate is waiting for, in words. */
export function profileText(fields: readonly string[]): string {
  const names = fields.map((f) => PROFILE[f] ?? f);
  if (names.length <= 1) return names.join('');
  return `${names.slice(0, -1).join(', ')} and ${names[names.length - 1]}`;
}

/** The driver that moved the estimate most, in words, such as "Mostly your waist: −2.0 cm". */
export function mostly(change: EstimateChange): string | null {
  const top = [...(change.drivers ?? [])].sort(
    (a, b) => Math.abs(b.contribution ?? 0) - Math.abs(a.contribution ?? 0),
  )[0];
  if (!top) return null;
  const amount = `${signed(top.inputChange ?? 0, 1)} ${top.unit ?? ''}`.trim();
  return `Mostly your ${(top.label ?? top.input ?? '').toLowerCase()}: ${amount}`;
}

/**
 * The input standing for fat under the skin that grew while the estimate fell, for the note that
 * part of the fall may be muscle (FR-MEAS-07).
 */
export function grewInput(change: EstimateChange | null | undefined): string {
  const grew = (change?.drivers ?? []).find((d) => (d.inputChange ?? 0) > 0 && (d.contribution ?? 0) < 0);
  return (grew?.label ?? '').toLowerCase();
}

/** The low and high a range line covers: the likely range, the estimate and every reference line. */
export function rangeExtent(
  low: number,
  high: number,
  value: number,
  lines: readonly number[],
): [number, number] {
  const all = [low, high, value, ...lines];
  const min = Math.min(...all);
  const max = Math.max(...all);
  const pad = (max - min) * 0.08 || 1;
  return [min - pad, max + pad];
}
