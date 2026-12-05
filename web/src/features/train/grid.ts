// The block grid's working (FR-TRN-16), kept apart from the table so it can be tested.

import type { BlockGrid, BlockGridSession, GridExercise } from '../../api/types';
import { volumeIn, type WeightUnit } from './units';

export type GridRow =
  | { kind: 'session'; session: BlockGridSession; open: boolean }
  | { kind: 'exercise'; exercise: GridExercise; session: BlockGridSession };

/** Sessions down, each followed by its exercises when it's open. */
export function gridRows(grid: BlockGrid | undefined, open: ReadonlySet<string>): GridRow[] {
  const rows: GridRow[] = [];
  for (const session of grid?.sessions ?? []) {
    const isOpen = open.has(session.sessionTemplateId ?? '');
    rows.push({ kind: 'session', session, open: isOpen });
    if (!isOpen) continue;
    for (const exercise of session.exercises ?? []) rows.push({ kind: 'exercise', exercise, session });
  }
  return rows;
}

export function weekNumbers(grid: BlockGrid | undefined): number[] {
  return Array.from({ length: grid?.weeks ?? 0 }, (_, i) => i + 1);
}

export function sessionCell(session: BlockGridSession, week: number) {
  return session.cells?.find((cell) => cell.week === week);
}

export function exerciseCell(exercise: GridExercise, week: number) {
  return exercise.cells?.find((cell) => cell.week === week);
}

/**
 * How strongly a cell is shaded for its change on the week before, as the phone does: blue for up,
 * amber for down, deeper the bigger the change. Null for no change or nothing to compare.
 */
export function shadeOf(
  percent: number | null | undefined,
): { tone: 'up' | 'down'; strength: number } | null {
  if (percent == null || percent === 0) return null;
  const size = Math.abs(percent);
  return percent > 0
    ? { tone: 'up', strength: clamp(0.08 + size / 100, 0.08, 0.35) }
    : { tone: 'down', strength: clamp(0.06 + size / 120, 0.06, 0.28) };
}

/** The session templates whose rows start open: the first, as on the phone. */
export function initiallyOpen(grid: BlockGrid | undefined): Set<string> {
  const first = grid?.sessions?.[0]?.sessionTemplateId;
  return new Set(first ? [first] : []);
}

/** The grid as rows of text, for the clipboard or a CSV file (FR-WEB-10), its volumes in [unit]. */
export function gridToDelimited(grid: BlockGrid, separator: '\t' | ',', unit: WeightUnit = 'KG'): string {
  const roundOrBlank = (kg: number | null | undefined) => roundIn(volumeIn(kg, unit));
  const weeks = weekNumbers(grid);
  const quote = (text: string) =>
    separator === ',' && /[",\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text;
  const line = (cells: (string | number | null | undefined)[]) =>
    cells.map((cell) => quote(cell == null ? '' : String(cell))).join(separator);
  const lines = [line(['Session', 'Exercise', ...weeks.map((w) => `Week ${w}`)])];
  for (const session of grid.sessions ?? []) {
    lines.push(line([session.name, '', ...weeks.map((w) => roundOrBlank(sessionCell(session, w)?.volume))]));
    for (const exercise of session.exercises ?? []) {
      lines.push(
        line([
          session.name,
          exercise.name,
          ...weeks.map((w) => roundOrBlank(exerciseCell(exercise, w)?.volume)),
        ]),
      );
    }
  }
  lines.push(
    line([
      'Week total',
      '',
      ...weeks.map((w) => roundOrBlank(grid.weekTotals?.find((total) => total.week === w)?.volume)),
    ]),
  );
  return lines.join('\n');
}

function roundIn(value: number | null | undefined): number | null {
  return value == null ? null : Math.round(value);
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value));
}
