// A metric's figure in the unit people read it in (the phone's tileFigure).
import { hoursAndMinutes, MISSING, oneDp, pace, whole } from './format';

export interface Figure {
  value: string;
  unit: string | null;
}

export function figureOf(
  metric: string,
  value: number | null | undefined,
  unit: string | null | undefined,
): Figure {
  if (value == null) return { value: MISSING, unit: null };
  if (unit === 'h') return { value: hoursAndMinutes(value), unit: null };
  if (unit === 'min/km') return { value: pace(value), unit: '/km' };
  if (unit === 'km') return { value: oneDp(value), unit };
  if (metric.startsWith('measurement.')) return { value: oneDp(value), unit: unit ?? null };
  switch (unit) {
    case 'steps':
    case 'workouts':
      return { value: whole(value), unit: null };
    case 'std drinks':
      return { value: oneDp(value), unit: 'std drinks' };
    default:
      return { value: whole(value), unit: unit ?? null };
  }
}

export function figureText(
  metric: string,
  value: number | null | undefined,
  unit: string | null | undefined,
): string {
  const figure = figureOf(metric, value, unit);
  return figure.unit ? `${figure.value} ${figure.unit}` : figure.value;
}

/** A plain number for a table cell or a CSV: no separators, one decimal place at most. */
export function plainNumber(value: number | null | undefined): string {
  if (value == null) return '';
  return String(Math.round(value * 10) / 10);
}
