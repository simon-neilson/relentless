import { act, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import BlockBuilderPage from './BlockBuilderPage';

// The block builder screen against a fake API (FR-TRN-04 to FR-TRN-06): what it sends when saved.
// Made-up exercises and blocks.
const exercises = [
  {
    id: 'bench',
    name: 'Bench press',
    equipment: 'BARBELL',
    defaultRestSeconds: 120,
    muscles: [{ groupKey: 'chest', key: 'mid_chest', name: 'Mid chest', role: 'PRIMARY' }],
  },
  {
    id: 'row',
    name: 'Seated cable row',
    equipment: 'CABLE',
    defaultRestSeconds: 90,
    muscles: [{ groupKey: 'back', key: 'mid_back', name: 'Mid back', role: 'PRIMARY' }],
  },
];
const running = {
  id: 'b1',
  name: 'Autumn block',
  weeks: 4,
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
          sets: 3,
          repMin: 6,
          repMax: 8,
          restSeconds: 120,
          restIsDefault: true,
        },
      ],
    },
  ],
};

let server: FakeApi;

afterEach(() => server.restore());

async function open(path: string, routes: Record<string, Handler> = {}) {
  server = await signedInApi({
    'GET /api/v1/blocks': () => ({ blocks: [running] }),
    'GET /api/v1/exercises': () => ({ exercises }),
    'GET /api/v1/blocks/templates': () => ({
      templates: [{ key: 'ppl', name: 'Push, pull, legs', sessions: [{ name: 'Push' }, { name: 'Pull' }] }],
    }),
    ...routes,
  });
  const router = createMemoryRouter(
    [
      { path: '/train/blocks/new', element: <BlockBuilderPage /> },
      { path: '/train/blocks/:id/edit', element: <BlockBuilderPage /> },
      { path: '/train', element: <p>Train</p> },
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

describe('the block builder screen', () => {
  it('builds a block from scratch and saves it, leaving the running block alone unless asked', async () => {
    const router = await open('/train/blocks/new', { 'POST /api/v1/blocks': () => ({ id: 'b9' }) });
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Start from scratch' }));
    const library = await screen.findByRole('complementary', { name: 'Exercise library' });
    await user.click(await within(library).findByRole('button', { name: /Bench press/ }));
    await user.click(within(library).getByRole('button', { name: /Seated cable row/ }));
    await user.click(screen.getByRole('button', { name: 'Save block' }));

    await waitFor(() => expect(router.state.location.pathname).toBe('/train'));
    expect(router.state.location.search).toBe('?block=b9');
    const body = server.to('POST /api/v1/blocks')[0]!.body as {
      name: string;
      weeks: number;
      activate?: boolean;
      sessions: { name: string; exercises: { exerciseId: string; sets: number }[] }[];
    };
    expect(body.name).toBe('New block');
    expect(body.weeks).toBe(4);
    expect(body.activate).toBe(true);
    expect(body.sessions).toHaveLength(1);
    expect(body.sessions[0]!.exercises.map((e) => e.exerciseId)).toEqual(['bench', 'row']);
    expect(body.sessions[0]!.exercises[0]!).not.toHaveProperty('restSeconds');
  });

  it('fills the builder from a split', async () => {
    await open('/train/blocks/new', {
      'POST /api/v1/blocks/templates/:key/draft': () => ({
        name: 'Push, pull, legs',
        weeks: 6,
        sessions: [
          { name: 'Push', exercises: [{ exerciseId: 'bench', exerciseName: 'Bench press', sets: 3 }] },
          { name: 'Pull', exercises: [{ exerciseId: 'row', exerciseName: 'Seated cable row', sets: 3 }] },
        ],
      }),
    });
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: /Push, pull, legs/ }));

    expect(await screen.findByText('Not saved yet')).toBeInTheDocument();
    expect(server.to('POST /api/v1/blocks/templates/ppl/draft')).toHaveLength(1);
    expect(screen.getByDisplayValue('Push')).toBeInTheDocument();
    expect(screen.getByDisplayValue('Pull')).toBeInTheDocument();
  });

  it('edits a saved block in place, keeping its rows’ ids', async () => {
    const router = await open('/train/blocks/b1/edit', { 'PUT /api/v1/blocks/:id': () => ({ id: 'b1' }) });
    const user = userEvent.setup();

    const library = await screen.findByRole('complementary', { name: 'Exercise library' });
    await screen.findByDisplayValue('Upper');
    expect(screen.getByRole('button', { name: 'Save block' })).toBeDisabled();
    await user.click(await within(library).findByRole('button', { name: /Seated cable row/ }));
    await user.click(screen.getByRole('button', { name: 'Save block' }));

    await waitFor(() => expect(router.state.location.search).toBe('?block=b1'));
    const body = server.to('PUT /api/v1/blocks/b1')[0]!.body as {
      activate?: boolean;
      sessions: { id?: string; exercises: { id?: string; exerciseId: string }[] }[];
    };
    expect(body.activate).toBeUndefined();
    expect(body.sessions[0]!.id).toBe('s1');
    expect(body.sessions[0]!.exercises.map((e) => [e.id, e.exerciseId])).toEqual([
      ['t1', 'bench'],
      [undefined, 'row'],
    ]);
  });

  it('says so when the block to edit isn’t there', async () => {
    await open('/train/blocks/nope/edit');

    expect(await screen.findByText('That block couldn’t be found.')).toBeInTheDocument();
  });

  it('keeps the edits and says why when saving fails', async () => {
    await open('/train/blocks/new', {
      'POST /api/v1/blocks': () =>
        new Response(JSON.stringify({ detail: 'A block needs at least one exercise.' }), {
          status: 422,
          headers: { 'Content-Type': 'application/problem+json' },
        }),
    });
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Start from scratch' }));
    const library = await screen.findByRole('complementary', { name: 'Exercise library' });
    await user.click(await within(library).findByRole('button', { name: /Bench press/ }));
    await act(async () => user.click(screen.getByRole('button', { name: 'Save block' })));

    expect(await screen.findByText(/at least one exercise/)).toBeInTheDocument();
    expect(screen.getByText('Not saved yet')).toBeInTheDocument();
  });
});
