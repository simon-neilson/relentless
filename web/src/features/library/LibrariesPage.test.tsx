import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import ExercisePage from '../train/ExercisePage';
import LibrariesPage from './LibrariesPage';

// The Libraries screen against a fake API: what it sends when a row is edited, added, archived or
// saved from a suggestion. Made-up foods and figures.
const foods = [
  {
    id: 'f1',
    name: 'Test oats',
    basis: 'PER_100G',
    kcal: 380,
    proteinG: 13,
    provenance: 'PRECISE',
    useCount: 9,
    aliases: ['porridge'],
    version: 5,
  },
  {
    id: 'f2',
    name: 'Test yoghurt',
    basis: 'PER_100G',
    kcal: 97,
    proteinG: 9,
    provenance: 'ESTIMATED',
    useCount: 3,
    aliases: null,
  },
];
const meals = [
  {
    id: 'm1',
    name: 'Test breakfast',
    mealSlot: 'BREAKFAST',
    kcal: 500,
    useCount: 4,
    items: [{ description: 'Oats', kcal: 150, foodItemId: 'f1', quantity: 40, unit: 'g' }],
  },
];
const activities = [
  {
    id: 'a1',
    name: 'Test walk',
    type: 'long_walk',
    basis: 'PER_HOUR',
    typicalActiveKcal: 250,
    learnedFrom: 'DEVICE',
    samples: 4,
    useCount: 4,
  },
];

let server: FakeApi;
afterEach(() => server.restore());

async function open(path = '/you/libraries', routes: Record<string, Handler> = {}) {
  server = await signedInApi({
    'GET /api/v1/library/foods': () => ({ foods }),
    'GET /api/v1/library/meals': () => ({ meals }),
    'GET /api/v1/library/activities': () => ({ activities }),
    'GET /api/v1/library/suggestions': () => ({
      foods: [{ description: 'Test banana', times: 5, example: { kind: 'FOOD', food: { kcal: 105 } } }],
      meals: [{ descriptions: ['Toast', 'Jam'], times: 3, mealSlot: 'BREAKFAST' }],
    }),
    ...routes,
  });
  const router = createMemoryRouter(
    [
      { path: '/you/libraries', element: <LibrariesPage /> },
      { path: '/you/libraries/exercises/:id', element: <ExercisePage /> },
    ],
    { initialEntries: [path] },
  );
  render(
    <QueryClientProvider client={testClient()}>
      <PanelProvider>
        <RouterProvider router={router} />
      </PanelProvider>
    </QueryClientProvider>,
  );
  return router;
}

describe('the Libraries screen', () => {
  it('searches by other names and edits a food in place, keeping what it doesn’t show', async () => {
    await open('/you/libraries', { 'PUT /api/v1/library/foods/:id': (call) => call.body });
    const user = userEvent.setup();

    expect(await screen.findByText('Test oats')).toBeInTheDocument();
    await user.type(screen.getByLabelText('Search foods'), 'porridge');
    expect(screen.queryByText('Test yoghurt')).not.toBeInTheDocument();
    await user.clear(screen.getByLabelText('Search foods'));

    await user.click(screen.getByRole('button', { name: 'Edit Test yoghurt' }));
    const fat = screen.getByLabelText('Fat g');
    await user.type(fat, '9000{Enter}');
    expect(await screen.findByText('From 0 to 2,000 g.')).toBeInTheDocument();
    expect(server.to('PUT /api/v1/library/foods/f2')).toHaveLength(0);

    await user.clear(fat);
    await user.type(fat, '4.5{Enter}');
    await waitFor(() => expect(server.to('PUT /api/v1/library/foods/f2')).toHaveLength(1));
    expect(server.to('PUT /api/v1/library/foods/f2')[0]!.body).toEqual({
      name: 'Test yoghurt',
      basis: 'PER_100G',
      kcal: 97,
      proteinG: 9,
      carbsG: null,
      fatG: 4.5,
      fibreG: null,
      sugarG: null,
      alcoholStd: null,
      servingNote: null,
      serveSize: null,
      aliases: null,
      provenance: 'ESTIMATED',
    });
  });

  it('sets a food’s standard serve, in its unit (D76)', async () => {
    await open('/you/libraries', { 'PUT /api/v1/library/foods/:id': (call) => call.body });
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Edit Test oats' }));
    await user.type(screen.getByLabelText('One serve, g'), '40{Enter}');
    await waitFor(() => expect(server.to('PUT /api/v1/library/foods/f1')).toHaveLength(1));
    expect(server.to('PUT /api/v1/library/foods/f1')[0]!.body).toMatchObject({
      basis: 'PER_100G',
      serveSize: 40,
      // The version it was made from (FR-SYNC-05).
      expectedVersion: 5,
    });
  });

  it('archives only after asking, and says when it couldn’t', async () => {
    await open('/you/libraries', {
      'DELETE /api/v1/library/foods/:id': () => json(409, { detail: 'It’s in use right now.' }),
    });
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Edit Test oats' }));
    await user.click(screen.getByRole('button', { name: 'Archive' }));
    expect(screen.getByText('Archive Test oats?')).toBeInTheDocument();
    // The dialog's own Archive, after the row's.
    await user.click(screen.getAllByRole('button', { name: 'Archive', hidden: true }).at(-1)!);
    expect(await screen.findByText('It’s in use right now.')).toBeInTheDocument();
    expect(server.to('DELETE /api/v1/library/foods/f1')).toHaveLength(1);
    expect(server.to('DELETE /api/v1/library/foods/f1')[0]!.query.get('expectedVersion')).toBe('5');
  });

  it('adds an activity, keeping its type as data', async () => {
    await open('/you/libraries?tab=activities', { 'POST /api/v1/library/activities': (call) => call.body });
    const user = userEvent.setup();

    expect(await screen.findByText('Test walk')).toBeInTheDocument();
    expect(screen.getByText('Long walk')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Add an activity' }));
    await user.type(screen.getByLabelText('Name'), 'Test paddle');
    await user.type(screen.getByLabelText('Type'), 'Open water paddle');
    await user.type(screen.getByLabelText('Typical active kcal'), '400{Enter}');

    await waitFor(() => expect(server.to('POST /api/v1/library/activities')).toHaveLength(1));
    expect(server.to('POST /api/v1/library/activities')[0]!.body).toMatchObject({
      name: 'Test paddle',
      type: 'open_water_paddle',
      basis: 'PER_SESSION',
      typicalActiveKcal: 400,
      typicalDurationMin: null,
    });
  });

  it('edits a meal’s items, keeping each item’s food and amount', async () => {
    await open('/you/libraries?tab=meals', { 'PUT /api/v1/library/meals/:id': (call) => call.body });
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Edit Test breakfast' }));
    await user.click(screen.getByRole('button', { name: 'Add an item' }));
    await user.type(screen.getByLabelText('Item 2'), 'Berries');
    await user.type(screen.getByLabelText('Item 2 kcal'), '60');
    await user.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(server.to('PUT /api/v1/library/meals/m1')).toHaveLength(1));
    expect(server.to('PUT /api/v1/library/meals/m1')[0]!.body).toEqual({
      name: 'Test breakfast',
      mealSlot: 'BREAKFAST',
      items: [
        { description: 'Oats', kcal: 150, foodItemId: 'f1', quantity: 40, unit: 'g' },
        { description: 'Berries', kcal: 60 },
      ],
    });
  });

  it('saves a suggestion as an estimated food, filled in', async () => {
    const router = await open('/you/libraries?tab=suggestions', {
      'POST /api/v1/library/foods': (call) => json(201, call.body),
    });
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Save as a food' }));
    await waitFor(() => expect(router.state.location.search).toBe(''));
    expect(screen.getByLabelText('Name')).toHaveValue('Test banana');
    await user.click(within(screen.getByRole('table')).getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(server.to('POST /api/v1/library/foods')).toHaveLength(1));
    expect(server.to('POST /api/v1/library/foods')[0]!.body).toMatchObject({
      name: 'Test banana',
      basis: 'PER_SERVING',
      kcal: 105,
      provenance: 'ESTIMATED',
    });
  });

  it('edits an exercise in place, sending only what changed', async () => {
    await open('/you/libraries?tab=exercises', {
      'GET /api/v1/exercises': () => ({
        exercises: [
          {
            id: 'e1',
            name: 'Test press',
            equipment: 'DUMBBELL',
            defaultRestSeconds: 90,
            weightStep: 2,
            records: ['WEIGHT', 'REPS'],
            aliases: ['db press'],
            muscles: [
              { name: 'Mid chest', role: 'PRIMARY' },
              { name: 'Triceps', role: 'SECONDARY' },
            ],
          },
          {
            id: 'e2',
            name: 'Test plank',
            equipment: 'BODYWEIGHT',
            defaultRestSeconds: 60,
            records: ['TIME'],
          },
        ],
      }),
      'PATCH /api/v1/exercises/:id': (call) => ({ id: call.params.id, ...(call.body as object) }),
    });
    const user = userEvent.setup();

    expect(await screen.findByText('Test press')).toBeInTheDocument();
    expect(screen.getByText('1:30')).toBeInTheDocument();
    expect(screen.getByText('weight × reps')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Add an exercise/ })).not.toBeInTheDocument();
    await user.type(screen.getByLabelText('Search exercises'), 'triceps');
    expect(screen.queryByText('Test plank')).not.toBeInTheDocument();
    await user.clear(screen.getByLabelText('Search exercises'));

    await user.click(screen.getByRole('button', { name: 'Edit Test press' }));
    const rest = screen.getByLabelText('Rest, seconds');
    await user.clear(rest);
    await user.type(rest, '120{Enter}');

    await waitFor(() => expect(server.to('PATCH /api/v1/exercises/e1')).toHaveLength(1));
    expect(server.to('PATCH /api/v1/exercises/e1')[0]!.body).toEqual({ defaultRestSeconds: 120 });
  });

  it('compares exercises that look alike, merges them with Undo, or leaves them as not the same (FR-TRN-02, D61)', async () => {
    const exercises = [
      { id: 'e1', name: 'Test slope press', equipment: 'MACHINE', records: ['WEIGHT', 'REPS'] },
      { id: 'e2', name: 'Test press slope', equipment: 'MACHINE', records: ['WEIGHT', 'REPS'] },
    ];
    await open('/you/libraries?tab=exercises', {
      'GET /api/v1/exercises': () => ({ exercises }),
      'GET /api/v1/exercises/duplicates': () => ({ groups: [{ exercises }] }),
      'GET /api/v1/training/reports/exercises': () => ({
        exercises: [
          { exerciseId: 'e2', sessions: 3, sets: 9, firstDone: '2026-10-01', lastDone: '2026-11-20' },
        ],
      }),
      'POST /api/v1/exercises/:id/merge': () => ({ exercise: exercises[1], mergeId: 'm1' }),
      'POST /api/v1/exercises/merges/:id/undo': () => exercises[0],
      'POST /api/v1/exercises/duplicates/dismiss': () => json(204, null),
    });
    const user = userEvent.setup();

    expect(await screen.findByText('Test slope press · Test press slope')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Compare and merge' }));
    const dialog = screen.getByRole('dialog', { hidden: true });
    expect(within(dialog).getByText('Keep which one?')).toBeInTheDocument();
    // The one with more history is picked to keep.
    await user.click(
      within(dialog).getByRole('button', { name: 'Merge into Test press slope', hidden: true }),
    );

    await waitFor(() => expect(server.to('POST /api/v1/exercises/e1/merge')).toHaveLength(1));
    expect(server.to('POST /api/v1/exercises/e1/merge')[0]!.body).toEqual({ intoId: 'e2' });
    expect(await screen.findByText('Merged into Test press slope')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Undo' }));
    await waitFor(() => expect(server.to('POST /api/v1/exercises/merges/m1/undo')).toHaveLength(1));

    await user.click(screen.getByRole('button', { name: 'Not the same' }));
    await waitFor(() => expect(server.to('POST /api/v1/exercises/duplicates/dismiss')).toHaveLength(1));
    expect(server.to('POST /api/v1/exercises/duplicates/dismiss')[0]!.body).toEqual({
      exerciseIds: ['e1', 'e2'],
    });
  });

  it('lists exercises with their history, most recent first, each opening its page (FR-TRN-47)', async () => {
    const exercises = [
      { id: 'e1', name: 'Test row', equipment: 'CABLE', records: ['WEIGHT', 'REPS'] },
      { id: 'e2', name: 'Test pull', equipment: 'CABLE', records: ['WEIGHT', 'REPS'] },
    ];
    const router = await open('/you/libraries?tab=exercises', {
      'GET /api/v1/exercises': () => ({ exercises }),
      'GET /api/v1/exercises/duplicates': () => ({ groups: [] }),
      'GET /api/v1/training/reports/exercises': () => ({
        exercises: [
          {
            exerciseId: 'e2',
            sessions: 4,
            sets: 12,
            firstDone: '2026-10-01',
            lastDone: '2026-11-24',
            lastBest: { loadEntered: 50, reps: 9 },
          },
        ],
      }),
      'GET /api/v1/training/reports/exercises/:id': () => ({
        exerciseId: 'e2',
        name: 'Test pull',
        history: [],
      }),
    });
    const user = userEvent.setup();

    expect(await screen.findByText('50 × 9')).toBeInTheDocument();
    const names = screen.getAllByRole('row').map((r) => r.textContent ?? '');
    expect(names.findIndex((n) => n.includes('Test pull'))).toBeLessThan(
      names.findIndex((n) => n.includes('Test row')),
    );
    await user.click(screen.getByRole('link', { name: 'Test pull' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/you/libraries/exercises/e2'));
  });

  it("an exercise's page: every set opens its editor, saves with Undo, and merges with another (FR-TRN-47, FR-TRN-48)", async () => {
    const exercises = [
      { id: 'e1', name: 'Test row', equipment: 'CABLE', records: ['WEIGHT', 'REPS'] },
      { id: 'e2', name: 'Test cable row', equipment: 'CABLE', records: ['WEIGHT', 'REPS'] },
    ];
    await open('/you/libraries/exercises/e1', {
      'GET /api/v1/exercises': () => ({ exercises }),
      'GET /api/v1/exercises/duplicates': () => ({ groups: [] }),
      'GET /api/v1/training/reports/exercises': () => ({ exercises: [] }),
      'GET /api/v1/training/reports/exercises/:id': () => ({
        exerciseId: 'e1',
        name: 'Test row',
        quantities: ['WEIGHT', 'REPS'],
        history: [
          {
            workoutId: 'w1',
            occurredOn: '2026-11-20',
            sessionName: 'Pull',
            weekNo: 2,
            volume: 400,
            topLoad: 50,
            sets: [
              { id: 's1', workoutExerciseId: 'we1', setNo: 1, kind: 'WORKING', loadEntered: 50, reps: 8 },
            ],
          },
        ],
        records: {
          heaviestLoad: 50,
          heaviestSet: { setId: 's1', workoutId: 'w1', occurredOn: '2026-11-20', loadEntered: 50, reps: 8 },
          bestE1rm: 63,
          bestVolume: 400,
          mostRepsAtLoad: [{ load: 50, reps: 8, occurredOn: '2026-11-20', setId: 's1', workoutId: 'w1' }],
        },
      }),
      'PATCH /api/v1/sets/:id': () => ({}),
      'POST /api/v1/exercises/:id/merge': () => ({ exercise: exercises[0], mergeId: 'm1' }),
    });
    const user = userEvent.setup();

    expect(await screen.findByRole('heading', { name: 'Test row', level: 1 })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Set 1 of Test row, 50 × 8. Edit' }));
    const dialog = screen.getByRole('dialog', { hidden: true });
    const reps = within(dialog).getByLabelText('Reps');
    await user.clear(reps);
    await user.type(reps, '9{Enter}');
    await waitFor(() => expect(server.to('PATCH /api/v1/sets/s1')).toHaveLength(1));
    expect(server.to('PATCH /api/v1/sets/s1')[0]!.body).toEqual({ loadEntered: 50, reps: 9 });
    await user.click(await screen.findByRole('button', { name: 'Undo' }));
    await waitFor(() => expect(server.to('PATCH /api/v1/sets/s1')).toHaveLength(2));
    expect(server.to('PATCH /api/v1/sets/s1')[1]!.body).toMatchObject({ loadEntered: 50, reps: 8 });

    await user.click(screen.getByRole('button', { name: 'Merge with another…' }));
    // A name sharing a word is offered first.
    await user.click(await screen.findByRole('button', { name: /Test cable row/, hidden: true }));
    await user.click(screen.getByRole('button', { name: 'Merge into Test row', hidden: true }));
    await waitFor(() => expect(server.to('POST /api/v1/exercises/e2/merge')).toHaveLength(1));
    expect(server.to('POST /api/v1/exercises/e2/merge')[0]!.body).toEqual({ intoId: 'e1' });
  });
  it('a set changed on another device first: the change is refused, said once, and what’s saved shows (FR-SYNC-05)', async () => {
    let reads = 0;
    await open('/you/libraries/exercises/e1', {
      'GET /api/v1/exercises': () => ({
        exercises: [{ id: 'e1', name: 'Test row', equipment: 'CABLE', records: ['WEIGHT', 'REPS'] }],
      }),
      'GET /api/v1/exercises/duplicates': () => ({ groups: [] }),
      'GET /api/v1/training/reports/exercises': () => ({ exercises: [] }),
      'GET /api/v1/training/reports/exercises/:id': () => {
        reads += 1;
        return {
          exerciseId: 'e1',
          name: 'Test row',
          quantities: ['WEIGHT', 'REPS'],
          history: [
            {
              workoutId: 'w1',
              occurredOn: '2026-11-20',
              sessionName: 'Pull',
              volume: 400,
              topLoad: 50,
              sets: [
                {
                  id: 's1',
                  workoutExerciseId: 'we1',
                  setNo: 1,
                  kind: 'WORKING',
                  loadEntered: 50,
                  reps: 8,
                  version: 3,
                },
              ],
            },
          ],
          records: { heaviestLoad: 50, bestVolume: 400, mostRepsAtLoad: [] },
        };
      },
      'PATCH /api/v1/sets/:id': () =>
        json(409, { status: 409, detail: 'Changed on another device.', reason: 'CHANGED_ELSEWHERE' }),
    });
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Set 1 of Test row, 50 × 8. Edit' }));
    const reps = within(screen.getByRole('dialog', { hidden: true })).getByLabelText('Reps');
    await user.clear(reps);
    await user.type(reps, '9{Enter}');

    await waitFor(() => expect(server.to('PATCH /api/v1/sets/s1')).toHaveLength(1));
    expect(server.to('PATCH /api/v1/sets/s1')[0]!.body).toEqual({
      loadEntered: 50,
      reps: 9,
      expectedVersion: 3,
    });
    expect(
      await screen.findByText(/Changed on another device, so that change wasn’t saved/),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Undo' })).not.toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await waitFor(() => expect(reads).toBeGreaterThan(1));
  });
  it('switching an exercise to lb asks about its earlier sets, relabels them, and undoes it (FR-TRN-49)', async () => {
    const exercises = [
      { id: 'e1', name: 'Test press', equipment: 'MACHINE', records: ['WEIGHT', 'REPS'], weightUnit: 'KG' },
    ];
    await open('/you/libraries/exercises/e1', {
      'GET /api/v1/exercises': () => ({ exercises }),
      'GET /api/v1/exercises/duplicates': () => ({ groups: [] }),
      'GET /api/v1/training/reports/exercises': () => ({ exercises: [] }),
      'GET /api/v1/training/reports/exercises/:id': () => ({
        exerciseId: 'e1',
        name: 'Test press',
        quantities: ['WEIGHT', 'REPS'],
        weightUnit: 'KG',
        ownWeightUnit: null,
        setsInKg: 2,
        setsInLb: 0,
        history: [
          {
            workoutId: 'w1',
            occurredOn: '2026-11-20',
            sessionName: 'Push',
            volume: 1000,
            topLoad: 100,
            sets: [
              {
                id: 's1',
                setNo: 1,
                kind: 'WORKING',
                loadEntered: 100,
                enteredAmount: 100,
                enteredUnit: 'KG',
                reps: 10,
              },
            ],
          },
        ],
      }),
      'PATCH /api/v1/exercises/:id': () => ({ ...exercises[0], weightUnit: 'LB', ownWeightUnit: 'LB' }),
      'POST /api/v1/exercises/:id/relabel-sets': () => ({ setIds: ['s1', 's2'], unit: 'LB', from: 'KG' }),
    });
    const user = userEvent.setup();

    expect(await screen.findByText('1,000')).toBeInTheDocument();
    await user.selectOptions(screen.getByLabelText('Weights in'), 'LB');
    await waitFor(() => expect(server.to('PATCH /api/v1/exercises/e1')).toHaveLength(1));
    expect(server.to('PATCH /api/v1/exercises/e1')[0]!.body).toEqual({ weightUnit: 'LB' });

    await screen.findByText(/2 earlier sets of Test press are logged in kg/);
    await user.click(screen.getByRole('button', { name: 'They were lb too', hidden: true }));
    await waitFor(() => expect(server.to('POST /api/v1/exercises/e1/relabel-sets')).toHaveLength(1));
    expect(server.to('POST /api/v1/exercises/e1/relabel-sets')[0]!.body).toEqual({ unit: 'LB' });

    await screen.findByText('2 sets now read lb.');
    await user.click(screen.getByRole('button', { name: 'Undo' }));
    await waitFor(() => expect(server.to('POST /api/v1/exercises/e1/relabel-sets')).toHaveLength(2));
    expect(server.to('POST /api/v1/exercises/e1/relabel-sets')[1]!.body).toEqual({
      unit: 'KG',
      setIds: ['s1', 's2'],
    });
  });
});
