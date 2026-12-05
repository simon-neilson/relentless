import { fixture } from '../../test/fixture';
import { describe, expect, it } from 'vitest';
import type { BlockItem } from '../../api/types';
import {
  copyName,
  emptyState,
  fromBlock,
  fromDraft,
  libraryGroups,
  reduce,
  toRequest,
  type Action,
  type BuilderState,
  type ExerciseItem,
} from './builder';

// Made-up exercises and blocks.
const bench = {
  id: 'bench',
  name: 'Bench press',
  equipment: 'BARBELL',
  defaultRestSeconds: 120,
  muscles: [
    { groupKey: 'chest', key: 'mid_chest', name: 'Mid chest', role: 'PRIMARY' },
    { groupKey: 'arms', key: 'triceps', name: 'Triceps', role: 'SECONDARY' },
  ],
} as ExerciseItem;
const row = {
  id: 'row',
  name: 'Seated cable row',
  equipment: 'CABLE',
  defaultRestSeconds: 90,
  aliases: ['low row'],
  muscles: [{ groupKey: 'back', key: 'mid_back', name: 'Mid back', role: 'PRIMARY' }],
} as ExerciseItem;
const curl = {
  id: 'curl',
  name: 'Dumbbell curl',
  equipment: 'DUMBBELL',
  muscles: [{ groupKey: 'arms', key: 'biceps', name: 'Biceps', role: 'PRIMARY' }],
} as ExerciseItem;
const library = new Map([bench, row, curl].map((e) => [e.id!, e] as const));

const run = (state: BuilderState, ...actions: Action[]) => actions.reduce(reduce, state);
const first = (state: BuilderState) => state.sessions[0]!;

const saved = {
  id: 'b1',
  name: 'Winter strength',
  weeks: 6,
  status: 'ACTIVE',
  sessions: [
    {
      id: 's1',
      name: 'Upper',
      exercises: [
        {
          id: 't1',
          exerciseId: 'bench',
          exerciseName: 'Bench press',
          sets: 4,
          repMin: 6,
          repMax: 8,
          restSeconds: 120,
          restIsDefault: true,
          startLoad: 70,
          supersetWithNext: false,
          restAfter: false,
          notes: '',
        },
        {
          id: 't2',
          exerciseId: 'row',
          exerciseName: 'Seated cable row',
          sets: 3,
          repMin: 8,
          repMax: 12,
          restSeconds: 75,
          restIsDefault: false,
          supersetWithNext: true,
          notes: 'Pause at the top',
        },
      ],
    },
  ],
} as BlockItem;

describe('the block builder', () => {
  it('names a new block after its sessions until you name it', () => {
    let state = emptyState();
    expect(state.name).toBe('New block');
    state = run(
      state,
      { type: 'renameSession', session: first(state).key, name: 'Push' },
      { type: 'addSession' },
    );
    expect(state.name).toBe('Push');
    state = run(state, { type: 'renameSession', session: state.sessions[1]!.key, name: 'Pull' });
    expect(state.name).toBe('Push/Pull');
    state = run(state, { type: 'name', name: 'My block' }, { type: 'addSession' });
    expect(state.name).toBe('My block');
  });

  it('adds exercises with the phone’s defaults and keeps numbers in range', () => {
    let state = emptyState();
    const session = first(state).key;
    state = run(state, { type: 'addExercise', exercise: bench, to: { session, index: 0 } });
    const item = first(state).items[0]!;
    expect(item).toMatchObject({
      exerciseId: 'bench',
      sets: 3,
      repMin: 8,
      repMax: 12,
      rest: null,
      defaultRest: 120,
    });
    state = run(state, {
      type: 'update',
      session,
      item: item.key,
      patch: { sets: 9, repMin: 15, repMax: 10 },
    });
    expect(first(state).items[0]).toMatchObject({ sets: 6, repMin: 10, repMax: 15 });
    expect(state.dirty).toBe(true);
  });

  it('moves rows within a session and to another, where they become new rows', () => {
    let state = fromBlock(saved, library);
    const upper = first(state);
    const [benchRow, rowRow] = upper.items;
    state = run(state, {
      type: 'move',
      session: upper.key,
      item: rowRow!.key,
      to: { session: upper.key, index: 0 },
    });
    expect(first(state).items.map((i) => i.exerciseId)).toEqual(['row', 'bench']);
    // Dropping a row just below itself leaves it where it is.
    const unchanged = run(state, {
      type: 'move',
      session: upper.key,
      item: rowRow!.key,
      to: { session: upper.key, index: 1 },
    });
    expect(unchanged).toBe(state);

    state = run(state, { type: 'addSession' });
    const second = state.sessions[1]!.key;
    state = run(state, {
      type: 'move',
      session: upper.key,
      item: benchRow!.key,
      to: { session: second, index: 0 },
    });
    expect(first(state).items.map((i) => i.exerciseId)).toEqual(['row']);
    expect(state.sessions[1]!.items[0]).toMatchObject({ exerciseId: 'bench', id: undefined });
  });

  it('copies rows and pastes them into another session as new rows', () => {
    let state = fromBlock(saved, library);
    const upper = first(state);
    state = run(
      state,
      { type: 'copy', session: upper.key, items: upper.items.map((i) => i.key) },
      { type: 'addSession' },
    );
    state = run(state, { type: 'paste', session: state.sessions[1]!.key });
    const pasted = state.sessions[1]!.items;
    expect(pasted.map((i) => i.exerciseId)).toEqual(['bench', 'row']);
    expect(pasted.every((i) => i.id === undefined)).toBe(true);
    expect(pasted[1]).toMatchObject({ rest: 75, superset: true, notes: 'Pause at the top' });
  });

  it('saves as the phone does: ids kept on an edit, the exercise’s rest left out', () => {
    const state = fromBlock(saved, library);
    expect(state.dirty).toBe(false);
    const request = toRequest(state, false);
    expect(request).toEqual({
      name: 'Winter strength',
      weeks: 6,
      sessions: [
        {
          id: 's1',
          name: 'Upper',
          exercises: [
            // "Rest after each set" is sent only when off (FR-TRN-05).
            { id: 't1', exerciseId: 'bench', sets: 4, repMin: 6, repMax: 8, startLoad: 70, restAfter: false },
            {
              id: 't2',
              exerciseId: 'row',
              sets: 3,
              repMin: 8,
              repMax: 12,
              restSeconds: 75,
              supersetWithNext: true,
              notes: 'Pause at the top',
            },
          ],
        },
      ],
    });
  });

  it('saves a copy as a new block, copied from the first, and starts it only when asked', () => {
    const copy = fromBlock(saved, library, true);
    expect(copy.name).toBe('Winter strength 2');
    expect(copy.blockId).toBeNull();
    const request = toRequest(copy, true);
    expect(request.copiedFromBlockId).toBe('b1');
    expect(request.activate).toBe(true);
    expect(request.sessions[0]!.id).toBeUndefined();
    expect(request.sessions[0]!.exercises![0]!.id).toBeUndefined();
    expect(toRequest(run(copy, { type: 'startNow', on: false }), true).activate).toBe(false);
    expect(toRequest(copy, false).activate).toBeUndefined();
  });

  it('turns an open block into a new copy of itself', () => {
    const state = run(fromBlock(saved, library), { type: 'copyAsNew' });
    expect(state).toMatchObject({ blockId: null, name: 'Winter strength 2', copiedFrom: 'b1', dirty: true });
  });

  it('fills in from a split’s draft', () => {
    const state = fromDraft(
      {
        name: 'Upper/Lower',
        weeks: 5,
        sessions: [
          {
            name: 'Upper',
            exercises: [
              fixture({
                exerciseId: 'bench',
                exerciseName: 'Bench press',
                sets: 3,
                repMin: 8,
                repMax: 10,
                defaultRestSeconds: 120,
              }),
            ],
          },
        ],
      },
      'Fallback',
    );
    expect(state).toMatchObject({ name: 'Upper/Lower', weeks: 5, dirty: true });
    expect(first(state).items[0]).toMatchObject({
      exerciseId: 'bench',
      repMax: 10,
      defaultRest: 120,
      rest: null,
    });
  });

  it('numbers copies', () => {
    expect(copyName('Block')).toBe('Block 2');
    expect(copyName('Block 4')).toBe('Block 5');
    expect(copyName('x'.repeat(60))).toHaveLength(60);
  });
});

describe('loading, saving and removing a row', () => {
  it('takes a loaded block as it is, marks a save clean, and a removed row dirty', () => {
    const loaded = fromBlock(saved, library);
    const state = run(emptyState(), { type: 'load', state: loaded });
    expect(state).toEqual(loaded);
    expect(state.dirty).toBe(false);

    const session = first(state);
    const removed = run(state, { type: 'remove', session: session.key, item: session.items[0]!.key });
    expect(first(removed).items.map((i) => i.exerciseId)).toEqual(
      session.items.slice(1).map((i) => i.exerciseId),
    );
    expect(removed.dirty).toBe(true);

    expect(run(removed, { type: 'saved' }).dirty).toBe(false);
    // Removing a row that isn't there changes nothing.
    const missing = run(state, { type: 'remove', session: session.key, item: 'none' });
    expect(first(missing).items).toEqual(session.items);
  });
});

describe('the library', () => {
  it('lists exercises under their primary muscle group, filtered by search, group and equipment', () => {
    expect(libraryGroups([curl, row, bench], '', null, null).map((g) => g.group)).toEqual([
      'chest',
      'back',
      'arms',
    ]);
    expect(libraryGroups([curl, row, bench], 'low', null, null)[0]!.exercises[0]!.id).toBe('row');
    expect(libraryGroups([curl, row, bench], '', 'arms', null)[0]!.exercises.map((e) => e.id)).toEqual([
      'bench',
      'curl',
    ]);
    expect(
      libraryGroups([curl, row, bench], '', null, 'CABLE').flatMap((g) => g.exercises.map((e) => e.id)),
    ).toEqual(['row']);
    expect(libraryGroups([{ ...curl, archivedAt: '2026-11-01T00:00:00Z' }], '', null, null)).toEqual([]);
  });
});
