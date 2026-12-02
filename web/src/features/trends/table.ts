// The workbench table's rows (FR-WEB-10): one per day or per week, a column per metric.
import { isoDate } from '../../lib/dates';
import { plainNumber } from '../../lib/figures';
import { hasTrend, type Series } from './series';

export type Grain = 'day' | 'week';

export interface Row {
  key: string;
  date: Date;
  values: (number | null)[];
}

/**
 * A column of the table. A measurement has two: its readings, and its trend on the days with a
 * reading, so the table never shows a trend as if it were a reading (FR-MEAS-03).
 */
export interface Column {
  series: Series;
  field: 'value' | 'trend';
  label: string;
}

export function columnsOf(series: Series[]): Column[] {
  return series.flatMap((s): Column[] =>
    hasTrend(s.points)
      ? [
          { series: s, field: 'value', label: `${s.label} reading` },
          { series: s, field: 'trend', label: `${s.label} trend` },
        ]
      : [{ series: s, field: 'value', label: s.label }],
  );
}

export function columnHeading(column: Column): string {
  return column.series.unit ? `${column.label} (${column.series.unit})` : column.label;
}

export function rowsOf(series: Series[], grain: Grain): Row[] {
  const columns = columnsOf(series);
  const dates = new Map<string, Date>();
  for (const s of series) {
    for (const p of s.points) {
      if (p.value != null) dates.set(p.iso, p.date);
    }
  }
  const byDay = new Map(series.map((s) => [s, new Map(s.points.map((p) => [p.iso, p]))]));
  const days: Row[] = [...dates.entries()]
    .sort((a, b) => a[1].getTime() - b[1].getTime())
    .map(([iso, date]) => ({
      key: iso,
      date,
      values: columns.map((column) => {
        const point = byDay.get(column.series)?.get(iso);
        if (!point || point.value == null) return null;
        return column.field === 'trend' ? point.trend : point.value;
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
      week = { date: monday, sums: columns.map(() => 0), counts: columns.map(() => 0) };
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
  const head = [grain === 'week' ? 'Week of' : 'Date', ...columnsOf(series).map(columnHeading)];
  const lines = rows.map((row) =>
    [isoDate(row.date), ...row.values.map(plainNumber)].map(quote).join(separator),
  );
  return [head.map(quote).join(separator), ...lines].join('\n');
}
