import { fixture } from '../../test/fixture';
import { describe, expect, it } from 'vitest';
import {
  emptyState,
  fromDraft,
  MAX_EXERCISES,
  MAX_SESSIONS,
  NEW_BLOCK_NAME,
  reduce,
  toRequest,
  type Action,
  type BuilderState,
  type ExerciseItem,
} from './builder';
import { blockStatus, longDay, minutesBetween, shortDay } from './format';

// The block builder's limits and edge cases (FR-TRN-04 to FR-TRN-06), beside builder.test.ts's
// main flows. Made-up exercises.
const press = { id: 'press', name: 'Shoulder press', defaultRestSeconds: 90 } as ExerciseItem;
const run = (state: BuilderState, ...actions: Action[]) => actions.reduce(reduce, state);
const add = (state: BuilderState, session = state.sessions[0]!.key): Action => ({
  type: 'addExercise',
  exercise: press,
  to: { session, index: 99 },
});

describe('the block builder’s limits', () => {
  it('stops at seven sessions, adding or duplicating', () => {
    let state = emptyState();
    for (let i = 0; i < 10; i++) state = run(state, { type: 'addSession' });
    expect(state.sessions).toHaveLength(MAX_SESSIONS);

    const full = run(state, { type: 'duplicateSession', session: state.sessions[0]!.key });
    expect(full).toBe(state);
  });

  it('duplicates a session beside it, as new rows named a copy', () => {
    let state = emptyState();
    const key = state.sessions[0]!.key;
    state = run(state, { type: 'renameSession', session: key, name: 'Push' }, add(state, key), {
      type: 'addSession',
    });

    const copied = run(state, { type: 'duplicateSession', session: key });

    expect(copied.sessions.map((s) => s.name)).toEqual(['Push', 'Push copy', 'Session 2']);
    const [original, copy] = copied.sessions;
    expect(copy!.items).toHaveLength(1);
    expect(copy!.items[0]!.key).not.toBe(original!.items[0]!.key);
    expect(copy!.items[0]!.id).toBeUndefined();
    expect(run(state, { type: 'duplicateSession', session: 'nope' })).toBe(state);
  });

  it('moves sessions within bounds only', () => {
    const state = run(emptyState(), { type: 'addSession' });
    const [first, second] = state.sessions.map((s) => s.key);

    expect(run(state, { type: 'moveSession', session: first!, by: -1 })).toBe(state);
    expect(run(state, { type: 'moveSession', session: second!, by: 1 })).toBe(state);
    const moved = run(state, { type: 'moveSession', session: second!, by: -1 });
    expect(moved.sessions.map((s) => s.key)).toEqual([second, first]);
  });

  it('always keeps one session', () => {
    const state = emptyState();
    const left = run(state, { type: 'removeSession', session: state.sessions[0]!.key });

    expect(left.sessions).toHaveLength(1);
    expect(left.sessions[0]!.name).toBe('Session 1');
  });

  it('stops at thirty exercises a session, and pastes only what fits', () => {
    let state = emptyState();
    for (let i = 0; i < MAX_EXERCISES + 3; i++) state = run(state, add(state));
    expect(state.sessions[0]!.items).toHaveLength(MAX_EXERCISES);

    state = run(state, { type: 'addSession' });
    const [full, other] = state.sessions.map((s) => s.key);
    state = run(state, add(state, other), add(state, other));
    const items = state.sessions[1]!.items.map((i) => i.key);
    state = run(state, { type: 'copy', session: other!, items });

    expect(run(state, { type: 'paste', session: full! })).toBe(state);
    const moved = run(state, {
      type: 'move',
      session: other!,
      item: items[0]!,
      to: { session: full!, index: 0 },
    });
    expect(moved).toBe(state);
  });

  it('ignores an exercise without an id, and a move that changes nothing', () => {
    const empty = emptyState();
    const state = run(empty, add(empty));
    const session = state.sessions[0]!.key;
    const item = state.sessions[0]!.items[0]!.key;

    expect(
      run(state, {
        type: 'addExercise',
        exercise: { name: 'Mystery' } as ExerciseItem,
        to: { session, index: 0 },
      }),
    ).toBe(state);
    expect(run(state, { type: 'move', session, item, to: { session, index: 0 } })).toBe(state);
    expect(run(state, { type: 'copy', session, items: ['nope'] })).toBe(state);
    expect(run(state, { type: 'paste', session })).toBe(state);
  });

  it('keeps weeks between 1 and 12, and rows in range with the low reps first', () => {
    let state = run(emptyState(), { type: 'weeks', weeks: 40 });
    expect(state.weeks).toBe(12);
    state = run(state, { type: 'weeks', weeks: 0 }, add(state));
    expect(state.weeks).toBe(1);

    const session = state.sessions[0]!.key;
    const item = state.sessions[0]!.items[0]!.key;
    const tidied = run(state, {
      type: 'update',
      session,
      item,
      patch: { sets: 0, repMin: 15, repMax: 6, rest: 5000, startLoad: -5, notes: 'n'.repeat(400) },
    }).sessions[0]!.items[0]!;

    expect(tidied).toMatchObject({ sets: 1, repMin: 6, repMax: 15, rest: 900, startLoad: 0 });
    expect(tidied.notes).toHaveLength(300);
  });

  it('saving fills blank names and leaves activation to a new block while another runs', () => {
    let state = emptyState();
    const key = state.sessions[0]!.key;
    state = run(state, { type: 'name', name: '   ' }, { type: 'renameSession', session: key, name: '  ' });

    const request = toRequest(state, false);
    expect(request.name).toBe(NEW_BLOCK_NAME);
    expect(request.sessions[0]!.name).toBe('Session 1');
    expect(request).not.toHaveProperty('activate');

    expect(toRequest(run(state, { type: 'startNow', on: false }), true).activate).toBe(false);
    expect(toRequest({ ...state, blockId: 'b1' }, true)).not.toHaveProperty('activate');
  });

  it('fills a draft with no sessions or name from the fallback', () => {
    const state = fromDraft(fixture({ sessions: [] }), 'Coach’s block');

    expect(state.name).toBe('Coach’s block');
    expect(state.sessions).toHaveLength(1);
    expect(state.weeks).toBe(4);
    expect(state.dirty).toBe(true);
  });
});

describe('training dates and statuses', () => {
  it('reads a block’s status', () => {
    expect(blockStatus('ACTIVE')).toBe('running');
    expect(blockStatus('PLANNED')).toBe('planned');
    expect(blockStatus('COMPLETED')).toBe('finished');
    expect(blockStatus('COMPLETED', '2026-11-03')).toBe('finished 3 Nov');
    expect(blockStatus(undefined)).toBe('');
  });

  it('shows days short and long, with a dash for none or nonsense', () => {
    expect(shortDay('2026-12-03')).toBe('3 Dec');
    expect(longDay('2026-12-03')).toBe('3 Dec 2026');
    expect(shortDay(null)).toBe('–');
    expect(longDay('not a date')).toBe('–');
  });

  it('counts minutes between two instants, or none while one is missing', () => {
    expect(minutesBetween('2026-12-03T08:00:00Z', '2026-12-03T09:05:20Z')).toBe(65);
    expect(minutesBetween('2026-12-03T08:00:00Z', null)).toBeNull();
  });
});
