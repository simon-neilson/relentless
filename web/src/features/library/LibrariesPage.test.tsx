import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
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
  const router = createMemoryRouter([{ path: '/you/libraries', element: <LibrariesPage /> }], {
    initialEntries: [path],
  });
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
      aliases: null,
      provenance: 'ESTIMATED',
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

  it('offers exercises that look alike as a merge, keeping the one picked (FR-TRN-02)', async () => {
    const exercises = [
      { id: 'e1', name: 'Test slope press', equipment: 'MACHINE', records: ['WEIGHT', 'REPS'] },
      { id: 'e2', name: 'Test press slope', equipment: 'MACHINE', records: ['WEIGHT', 'REPS'] },
    ];
    await open('/you/libraries?tab=exercises', {
      'GET /api/v1/exercises': () => ({ exercises }),
      'GET /api/v1/exercises/duplicates': () => ({ groups: [{ exercises }] }),
      'POST /api/v1/exercises/:id/merge': () => exercises[0],
    });
    const user = userEvent.setup();

    expect(await screen.findByText('Test slope press · Test press slope')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Keep Test slope press' }));
    const dialog = screen.getByRole('dialog', { hidden: true });
    expect(
      within(dialog).getByText(
        'Test press slope becomes an alias of Test slope press. Its sets, history and records move there, and it’s archived.',
      ),
    ).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Merge', hidden: true }));

    await waitFor(() => expect(server.to('POST /api/v1/exercises/e2/merge')).toHaveLength(1));
    expect(server.to('POST /api/v1/exercises/e2/merge')[0]!.body).toEqual({ intoId: 'e1' });
  });

  it('merges any two exercises picked by hand (FR-TRN-02)', async () => {
    const exercises = [
      { id: 'e1', name: 'Test row', equipment: 'CABLE', records: ['WEIGHT', 'REPS'] },
      { id: 'e2', name: 'Test pull', equipment: 'CABLE', records: ['WEIGHT', 'REPS'] },
    ];
    await open('/you/libraries?tab=exercises', {
      'GET /api/v1/exercises': () => ({ exercises }),
      'GET /api/v1/exercises/duplicates': () => ({ groups: [] }),
      'POST /api/v1/exercises/:id/merge': () => exercises[0],
    });
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Merge two exercises…' }));
    await user.selectOptions(screen.getByLabelText('Merge'), 'e2');
    await user.selectOptions(screen.getByLabelText('into'), 'e1');
    await user.click(screen.getByRole('button', { name: 'Merge…' }));
    await user.click(
      within(screen.getByRole('dialog', { hidden: true })).getByRole('button', {
        name: 'Merge',
        hidden: true,
      }),
    );

    await waitFor(() => expect(server.to('POST /api/v1/exercises/e2/merge')).toHaveLength(1));
    expect(server.to('POST /api/v1/exercises/e2/merge')[0]!.body).toEqual({ intoId: 'e1' });
  });
});
