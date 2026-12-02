// The workbench table's rows (FR-WEB-10): one per day or per week, a column per metric.
import { isoDate } from '../../lib/dates';
import { plainNumber } from '../../lib/figures';
import type { Series } from './series';

export type Grain = 'day' | 'week';

export interface Row {
  key: string;
  date: Date;
  values: (number | null)[];
}

/** The figure a metric shows on a row: its trend where it has one, else its value. */
function figure(series: Series, index: number): number | null {
  const point = series.points[index];
  return point ? (point.trend ?? point.value) : null;
}

export function rowsOf(series: Series[], grain: Grain): Row[] {
  const first = series[0];
  if (!first) return [];
  const days: Row[] = first.points.map((point, index) => ({
    key: point.iso,
    date: point.date,
    values: series.map((s) => {
      const match = s === first ? index : s.points.findIndex((p) => p.iso === point.iso);
      return match < 0 ? null : figure(s, match);
    }),
  }));
  if (grain === 'day') return days;
  const weeks = new Map<string, { date: Date; sums: number[]; counts: number[] }>();
  for (const row of days) {
    const monday = new Date(row.date);
    monday.setDate(monday.getDate() - ((monday.getDay() + 6) % 7));
    const key = isoDate(monday);
    let week = weeks.get(key);
    if (!week) {
      week = { date: monday, sums: series.map(() => 0), counts: series.map(() => 0) };
      weeks.set(key, week);
    }
    row.values.forEach((value, i) => {
      if (value != null) {
        week.sums[i]! += value;
        week.counts[i]! += 1;
      }
    });
  }
  return [...weeks.entries()].map(([key, week]) => ({
    key,
    date: week.date,
    values: week.sums.map((sum, i) => (week.counts[i] ? sum / week.counts[i]! : null)),
  }));
}

export function sortRows(rows: Row[], column: number, descending: boolean): Row[] {
  const sign = descending ? -1 : 1;
  return [...rows].sort((a, b) => {
    if (column < 0) return sign * (a.date.getTime() - b.date.getTime());
    const left = a.values[column] ?? null;
    const right = b.values[column] ?? null;
    // Gaps go last whichever way it's sorted.
    if (left == null && right == null) return 0;
    if (left == null) return 1;
    if (right == null) return -1;
    return sign * (left - right);
  });
}

/** The rows as delimited text, for the clipboard (tabs) or a CSV file (commas). */
export function toDelimited(series: Series[], rows: Row[], grain: Grain, separator: '\t' | ','): string {
  const quote = (text: string) =>
    separator === ',' && /[",\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
  const head = [
    grain === 'week' ? 'Week of' : 'Date',
    ...series.map((s) => (s.unit ? `${s.label} (${s.unit})` : s.label)),
  ];
  const lines = rows.map((row) =>
    [isoDate(row.date), ...row.values.map(plainNumber)].map(quote).join(separator),
  );
  return [head.map(quote).join(separator), ...lines].join('\n');
}
