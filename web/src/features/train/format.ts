// Training numbers as the phone shows them (TrainFormat): tabular figures, no needless decimals,
// a true minus sign, and an en dash for a missing value.

import { MISSING } from '../../lib/format';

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

/** "98.2 × 7". */
export function set(kg: Num, reps: number | null | undefined): string {
  return `${load(kg)} × ${reps ?? MISSING}`;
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
