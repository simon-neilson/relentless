// What changed between two versions of a section (FR-CTX-10, D37), line by line as the phone's
// LineDiff works it out, with the words that changed within an edited line picked out.

export type DiffKind = 'same' | 'added' | 'removed';

export interface DiffLine {
  kind: DiffKind;
  text: string;
}

/** A piece of a line, marked when it's the part that changed. */
export interface Piece {
  text: string;
  changed: boolean;
}

/** One row of the side-by-side view: the older line on the left, the newer on the right. */
export interface SideRow {
  kind: 'same' | 'changed' | 'added' | 'removed';
  before: Piece[] | null;
  after: Piece[] | null;
}

/** The longest run of items the two lists share, walked in reading order. */
function lcs<T>(a: T[], b: T[]): { kind: DiffKind; value: T }[] {
  const common: number[][] = Array.from({ length: a.length + 1 }, () =>
    new Array<number>(b.length + 1).fill(0),
  );
  for (let i = a.length - 1; i >= 0; i--) {
    for (let j = b.length - 1; j >= 0; j--) {
      common[i]![j] =
        a[i] === b[j] ? common[i + 1]![j + 1]! + 1 : Math.max(common[i + 1]![j]!, common[i]![j + 1]!);
    }
  }
  const out: { kind: DiffKind; value: T }[] = [];
  let i = 0;
  let j = 0;
  while (i < a.length && j < b.length) {
    if (a[i] === b[j]) {
      out.push({ kind: 'same', value: a[i]! });
      i++;
      j++;
    } else if (common[i + 1]![j]! >= common[i]![j + 1]!) {
      out.push({ kind: 'removed', value: a[i++]! });
    } else {
      out.push({ kind: 'added', value: b[j++]! });
    }
  }
  while (i < a.length) out.push({ kind: 'removed', value: a[i++]! });
  while (j < b.length) out.push({ kind: 'added', value: b[j++]! });
  return out;
}

/** The lines of [after] set against the lines of [before], in reading order. */
export function diffLines(before: string, after: string): DiffLine[] {
  const a = before === '' ? [] : before.split('\n');
  const b = after === '' ? [] : after.split('\n');
  return lcs(a, b).map(({ kind, value }) => ({ kind, text: value }));
}

/** Two versions of one line, each split into the words both share and the words that changed. */
export function diffWords(before: string, after: string): { before: Piece[]; after: Piece[] } {
  const tokens = (text: string) => text.match(/\s+|[^\s]+/g) ?? [];
  const steps = lcs(tokens(before), tokens(after));
  const left: Piece[] = [];
  const right: Piece[] = [];
  const push = (list: Piece[], text: string, changed: boolean) => {
    const last = list[list.length - 1];
    // Spaces between two changed words stay part of the change, so it reads as one run.
    if (last && (last.changed === changed || (/^\s+$/.test(text) && last.changed))) last.text += text;
    else list.push({ text, changed });
  };
  for (const { kind, value } of steps) {
    if (kind !== 'added') push(left, value, kind === 'removed');
    if (kind !== 'removed') push(right, value, kind === 'added');
  }
  return { before: tidy(left), after: tidy(right) };
}

/** Trailing spaces of a change go back to the unchanged text after it. */
function tidy(pieces: Piece[]): Piece[] {
  const out: Piece[] = [];
  for (const piece of pieces) {
    const match = piece.changed ? /^(.*?)(\s+)$/s.exec(piece.text) : null;
    if (match && match[1]) {
      out.push({ text: match[1], changed: true }, { text: match[2]!, changed: false });
    } else {
      out.push({ ...piece });
    }
  }
  return out.reduce<Piece[]>((merged, piece) => {
    const last = merged[merged.length - 1];
    if (last && last.changed === piece.changed) last.text += piece.text;
    else merged.push(piece);
    return merged;
  }, []);
}

/**
 * The diff as rows for side by side: in each run of changes, removed lines pair up with added ones
 * in order as edits of each other, and the rest stand alone.
 */
export function sideBySide(lines: DiffLine[]): SideRow[] {
  const rows: SideRow[] = [];
  let removed: string[] = [];
  let added: string[] = [];
  const flush = () => {
    const pairs = Math.min(removed.length, added.length);
    for (let k = 0; k < pairs; k++) {
      const words = diffWords(removed[k]!, added[k]!);
      rows.push({ kind: 'changed', before: words.before, after: words.after });
    }
    for (const text of removed.slice(pairs)) rows.push({ kind: 'removed', before: whole(text), after: null });
    for (const text of added.slice(pairs)) rows.push({ kind: 'added', before: null, after: whole(text) });
    removed = [];
    added = [];
  };
  for (const line of lines) {
    if (line.kind === 'removed') removed.push(line.text);
    else if (line.kind === 'added') added.push(line.text);
    else {
      flush();
      rows.push({ kind: 'same', before: plain(line.text), after: plain(line.text) });
    }
  }
  flush();
  return rows;
}

/**
 * The diff in one column, as the phone shows it (D23): each removed line, then the line that
 * replaced it, with the changed words picked out in both.
 */
export function oneColumn(lines: DiffLine[]): { kind: DiffKind; pieces: Piece[] }[] {
  const out: { kind: DiffKind; pieces: Piece[] }[] = [];
  for (const row of sideBySide(lines)) {
    if (row.kind === 'same') out.push({ kind: 'same', pieces: row.before! });
    if (row.before && row.kind !== 'same') out.push({ kind: 'removed', pieces: row.before });
    if (row.after && row.kind !== 'same') out.push({ kind: 'added', pieces: row.after });
  }
  return out;
}

const plain = (text: string): Piece[] => [{ text, changed: false }];
const whole = (text: string): Piece[] => [{ text, changed: true }];

/** How many lines were added and removed. */
export function counts(lines: DiffLine[]): { added: number; removed: number } {
  return {
    added: lines.filter((l) => l.kind === 'added').length,
    removed: lines.filter((l) => l.kind === 'removed').length,
  };
}
