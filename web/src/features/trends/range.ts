// The chart's period (FR-TRD-02) as the stats API's window, and back.
import { addDays, isoDate, parseIsoDate } from '../../lib/dates';

export type Period = '7' | '30' | '90' | '365' | 'all' | 'custom';

export interface Range {
  period: Period;
  from?: Date;
  to?: Date;
}

export const PERIODS: { value: Exclude<Period, 'custom'>; label: string }[] = [
  { value: '7', label: '7D' },
  { value: '30', label: '30D' },
  { value: '90', label: '90D' },
  { value: '365', label: '1Y' },
  { value: 'all', label: 'All' },
];

export function windowOf(range: Range): string {
  if (range.period === 'custom' && range.from && range.to) {
    return `range:${isoDate(range.from)}..${isoDate(range.to)}`;
  }
  if (range.period === 'all' || range.period === 'custom') return 'all';
  return `last:${range.period}`;
}

/** The window of the same length just before a range's own dates, for Compare. */
export function previousWindow(from: Date, to: Date): string {
  const days = Math.round((to.getTime() - from.getTime()) / 86_400_000) + 1;
  const end = addDays(from, -1);
  return `range:${isoDate(addDays(end, -(days - 1)))}..${isoDate(end)}`;
}

export function readRange(params: URLSearchParams): Range {
  const period = params.get('range');
  if (period === 'custom') {
    const from = parseIsoDate(params.get('from'));
    const to = parseIsoDate(params.get('to'));
    if (from && to && from <= to) return { period, from, to };
  }
  if (PERIODS.some((p) => p.value === period)) return { period: period as Period };
  return { period: '90' };
}

export function writeRange(params: URLSearchParams, range: Range): void {
  params.set('range', range.period);
  if (range.period === 'custom' && range.from && range.to) {
    params.set('from', isoDate(range.from));
    params.set('to', isoDate(range.to));
  } else {
    params.delete('from');
    params.delete('to');
  }
}
