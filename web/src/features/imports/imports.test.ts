import { fixture } from '../../test/fixture';
import { describe, expect, it } from 'vitest';
import {
  bulkChanges,
  draftDay,
  edited,
  filterRows,
  rowsOf,
  tick,
  withAmount,
  type DraftItem,
  type DraftView,
} from './data';

const food = (id: string, kcal: number, status: DraftItem['status'] = 'INCLUDED'): DraftItem => ({
  id,
  status,
  entry: {
    kind: 'FOOD',
    occurredOn: '2025-03-03',
    description: `Made-up ${id}`,
    food: { kcal, proteinG: 10, mealSlot: 'LUNCH' },
  },
});

const draft: DraftView = fixture({
  days: [
    fixture({ date: '2025-03-03', items: [food('a', 500), food('b', 300, 'EXCLUDED')] }),
    fixture({
      date: '2025-03-04',
      items: [
        food('c', 200, 'COMMITTED'),
        {
          id: 'd',
          status: 'INCLUDED',
          entry: { kind: 'MEASUREMENT', measurement: { typeKey: 'weight', value: 80, unit: 'kg' } },
        },
      ],
    }),
  ],
});

describe('draft review', () => {
  it('names a day with its year when it isn’t this one', () => {
    const now = new Date('2026-12-02T10:00:00');
    expect(draftDay('2026-03-03', now)).toBe('Tue 3 Mar');
    expect(draftDay('2025-03-03', now)).toBe('Mon 3 Mar 2025');
  });

  it('ticks one, or a run with shift, in the order shown', () => {
    const shown = ['a', 'b', 'c', 'd'];
    const one = tick(new Set(), shown, 'b', null, false);
    expect([...one]).toEqual(['b']);
    const run = tick(one, shown, 'd', 'b', true);
    expect([...run].sort()).toEqual(['b', 'c', 'd']);
    const off = tick(run, shown, 'b', 'd', true);
    expect([...off]).toEqual([]);
  });

  it('filters by status and kind', () => {
    const rows = rowsOf(draft);
    expect(filterRows(rows, 'INCLUDED', 'all').map((r) => r.item.id)).toEqual(['a', 'd']);
    expect(filterRows(rows, 'all', 'MEASUREMENT').map((r) => r.item.id)).toEqual(['d']);
  });

  it('applies a bulk edit to what isn’t saved, scaling food and activity but never a measurement', () => {
    const items = rowsOf(draft).map((r) => r.item);
    const changes = bulkChanges(items, { date: '2025-03-05', mealSlot: 'DINNER', scale: 0.5 });
    expect(changes.map((c) => c.id)).toEqual(['a', 'b', 'd']);
    expect(changes[0]!.entry).toMatchObject({
      occurredOn: '2025-03-05',
      food: { kcal: 250, proteinG: 5, mealSlot: 'DINNER' },
    });
    expect(bulkChanges(items, { scale: 0.5 }).map((c) => c.id)).toEqual(['a', 'b']);
  });

  it('keeps missing figures missing when scaling', () => {
    const out = edited({ kind: 'FOOD', food: { kcal: 100, fatG: null } }, { scale: 2 });
    expect(out.food).toMatchObject({ kcal: 200, fatG: null });
  });

  it('edits one item’s description and amount in the field it lives in', () => {
    expect(withAmount(food('a', 500).entry!, ' Soup ', 420)).toMatchObject({
      description: 'Soup',
      food: { kcal: 420 },
    });
    expect(withAmount(draft.days![1]!.items![1]!.entry!, '', 79.5).measurement?.value).toBe(79.5);
  });
});
