import { fixture } from '../../test/fixture';
import { describe, expect, it } from 'vitest';
import {
  activityDraft,
  activityInput,
  foodDraft,
  foodInput,
  mealDraft,
  mealInput,
  parseNumber,
  sortBy,
  suggestedFood,
  typeKey,
  typeLabel,
  exerciseDraft,
  exerciseInput,
  musclesLabel,
  recordsLabel,
  restLabel,
} from './data';

describe('library drafts', () => {
  it('reads blank as not known and refuses numbers out of range', () => {
    expect(parseNumber('', 0, 10)).toBeNull();
    expect(parseNumber(' 2,5 ', 0, 10)).toBe(2.5);
    expect(parseNumber('11', 0, 10)).toBeUndefined();
    expect(parseNumber('a lot', 0, 10)).toBeUndefined();
  });

  it('saves a food with blanks left out rather than zero, keeping its other names and provenance', () => {
    const draft = { ...foodDraft(), name: ' Test oats ', kcal: '380', proteinG: '13' };
    const checked = foodInput({ ...draft, provenance: 'ESTIMATED' }, { aliases: ['porridge'] });
    expect(checked).toEqual({
      ok: true,
      input: expect.objectContaining({
        name: 'Test oats',
        kcal: 380,
        proteinG: 13,
        fatG: null,
        aliases: ['porridge'],
        provenance: 'ESTIMATED',
      }),
    });
  });

  it('says what a food is missing', () => {
    const checked = foodInput({ ...foodDraft(), fatG: '9000' });
    expect(checked.ok).toBe(false);
    if (!checked.ok) expect(Object.keys(checked.problems).sort()).toEqual(['fatG', 'kcal', 'name']);
  });

  it('turns a suggestion into an estimated food per serving', () => {
    const food = suggestedFood({
      description: 'A made-up snack',
      times: 4,
      example: { kind: 'FOOD', food: { kcal: 210 } },
    });
    expect(foodDraft(food)).toMatchObject({
      name: 'A made-up snack',
      kcal: '210',
      basis: 'PER_SERVING',
      provenance: 'ESTIMATED',
    });
  });

  it('keeps activity types as data, in words on screen and as a key when saved', () => {
    expect(typeLabel('long_walk')).toBe('Long walk');
    expect(typeKey(' Long walk ')).toBe('long_walk');
    expect(typeKey('')).toBe('other');
    const draft = activityDraft(
      fixture({
        name: 'Example',
        type: 'long_walk',
        basis: 'PER_HOUR',
        typicalActiveKcal: 300,
      }),
    );
    const checked = activityInput(draft);
    expect(checked.ok && checked.input).toMatchObject({
      type: 'long_walk',
      basis: 'PER_HOUR',
      typicalActiveKcal: 300,
    });
  });

  it('saves a meal without its blank rows, keeping what each item had that the editor hides', () => {
    const draft = mealDraft({
      name: 'Example meal',
      items: [{ description: 'Thing one', kcal: 100, quantity: 2, unit: 'slice', foodItemId: 'f1' }],
    });
    draft.items.push({ description: '  ', kcal: '' }, { description: 'Thing two', kcal: '50' });
    const checked = mealInput(draft);
    expect(checked.ok && checked.input.items).toEqual([
      { description: 'Thing one', kcal: 100, quantity: 2, unit: 'slice', foodItemId: 'f1' },
      { description: 'Thing two', kcal: 50 },
    ]);
    expect(mealInput(mealDraft()).ok).toBe(false);
  });

  it('sorts missing values last either way', () => {
    const rows = [{ v: 2 }, { v: null }, { v: 5 }];
    expect(sortBy(rows, (r) => r.v, false).map((r) => r.v)).toEqual([2, 5, null]);
    expect(sortBy(rows, (r) => r.v, true).map((r) => r.v)).toEqual([5, 2, null]);
  });
});

describe('exercises', () => {
  it('reads rest, records and muscles', () => {
    expect(restLabel(45)).toBe('45 s');
    expect(restLabel(120)).toBe('2 min');
    expect(restLabel(150)).toBe('2:30');
    expect(recordsLabel(['WEIGHT', 'REPS'])).toBe('weight × reps');
    expect(recordsLabel(['NUMBER'], 'laps')).toBe('laps');
    expect(
      musclesLabel({
        muscles: [
          fixture({ name: 'Quads', role: 'PRIMARY' }),
          fixture({ name: 'Glutes', role: 'SECONDARY' }),
        ],
      }),
    ).toEqual({ primary: 'Quads', secondary: 'Glutes' });
  });

  it('checks an edit and sends only what changed', () => {
    const exercise = {
      id: 'e1',
      name: 'Row',
      equipment: 'CABLE',
      defaultRestSeconds: 90,
      weightStep: 5,
      records: ['WEIGHT', 'REPS'],
    } as const;
    const draft = exerciseDraft(fixture({ ...exercise, records: [...exercise.records] }));
    expect(
      exerciseInput({ ...draft, step: '2.5' }, fixture({ ...exercise, records: [...exercise.records] })),
    ).toEqual({
      ok: true,
      input: { weightStep: 2.5 },
    });
    const bad = exerciseInput(
      { ...draft, name: ' ', rest: '1000' },
      fixture({ ...exercise, records: [...exercise.records] }),
    );
    expect(bad.ok).toBe(false);
    expect(!bad.ok && Object.keys(bad.problems)).toEqual(['name', 'rest']);
  });
});
