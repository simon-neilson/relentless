import { describe, expect, it } from 'vitest';
import { searchSections, statusOf, type Section } from './data';
import { counts, diffLines, diffWords, oneColumn, sideBySide } from './diff';
import { byDay, type ChangesetView } from '../history/data';

// Made-up section text.
const before = ['# Goals', 'Lose 4 kg by March.', 'Train three times a week.', 'Sleep by 11.'].join('\n');
const after = [
  '# Goals',
  'Lose 5 kg by April.',
  'Train three times a week.',
  'Walk every day.',
  'Sleep by 11.',
].join('\n');

describe('section differences', () => {
  it('finds the smallest change, line by line', () => {
    const lines = diffLines(before, after);
    expect(lines.map((l) => `${l.kind[0]} ${l.text}`)).toEqual([
      's # Goals',
      'r Lose 4 kg by March.',
      'a Lose 5 kg by April.',
      's Train three times a week.',
      'a Walk every day.',
      's Sleep by 11.',
    ]);
    expect(counts(lines)).toEqual({ added: 2, removed: 1 });
    expect(diffLines('', 'One line')).toEqual([{ kind: 'added', text: 'One line' }]);
  });

  it('picks out the words that changed in an edited line', () => {
    const words = diffWords('Lose 4 kg by March.', 'Lose 5 kg by April.');
    expect(words.before.filter((p) => p.changed).map((p) => p.text)).toEqual(['4', 'March.']);
    expect(words.after.filter((p) => p.changed).map((p) => p.text)).toEqual(['5', 'April.']);
    expect(words.after.map((p) => p.text).join('')).toBe('Lose 5 kg by April.');
  });

  it('pairs an edited line side by side, and leaves a new line on its own', () => {
    const rows = sideBySide(diffLines(before, after));
    expect(rows.map((r) => r.kind)).toEqual(['same', 'changed', 'same', 'added', 'same']);
    expect(rows[3]!.before).toBeNull();
  });

  it('shows one column as each old line then its new one', () => {
    const column = oneColumn(diffLines(before, after));
    expect(column.map((l) => l.kind)).toEqual(['same', 'removed', 'added', 'same', 'added', 'same']);
  });
});

describe('sections', () => {
  it('reads a section’s status as the phone does', () => {
    expect(statusOf({ status: 'ACTIVE', bodyMd: 'x' }).label).toBe('In use');
    expect(statusOf({ status: 'DRAFT', bodyMd: '' }).label).toBe('Not started');
    expect(statusOf({ status: 'DRAFT', bodyMd: 'Text' }).label).toBe('Not in use');
    expect(statusOf({ status: 'ARCHIVED', bodyMd: 'x' }).label).toBe('Archived');
  });

  it('searches titles and text for every word', () => {
    const sections = [
      { id: 'a', title: 'Goals', bodyMd: 'Lose weight by March' },
      { id: 'b', title: 'Training', bodyMd: 'Three sessions a week' },
    ] as Section[];
    expect(searchSections(sections, 'march lose').map((s) => s.id)).toEqual(['a']);
    expect(searchSections(sections, '  ').length).toBe(2);
  });
});

describe('history', () => {
  it('groups changes by the day they were made, newest first', () => {
    const changes = [
      { id: '1', createdAt: '2026-11-30T09:00:00' },
      { id: '2', createdAt: '2026-12-01T08:00:00' },
      { id: '3', createdAt: '2026-12-01T20:00:00' },
    ] as ChangesetView[];
    expect(byDay(changes).map((g) => [g.day, g.changesets.map((c) => c.id)])).toEqual([
      ['2026-12-01', ['3', '2']],
      ['2026-11-30', ['1']],
    ]);
  });
});
