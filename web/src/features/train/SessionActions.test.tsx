import { fixture } from '../../test/fixture';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { signedInApi, testClient, type FakeApi } from '../../test/fakeApi';
import { PanelProvider, usePanel } from '../../shell/panel';
import { liveTypes, sessionFromForm } from './SessionActions';
import type { SessionCategoryView } from './sessionMenu';
import TrainPage from './TrainPage';

// Made-up categories and types: nothing here names one a person might have.
const category = (types: { id: string; name: string; archived?: boolean }[]): SessionCategoryView =>
  fixture({
    id: 'cat-kite',
    key: 'kitecraft',
    name: 'Kitecraft',
    burnsEnergy: false,
    exercise: false,
    types: types.map((t) => ({ ...t, key: t.id, setRecords: [] })),
  });

let server: FakeApi | undefined;
afterEach(() => server?.restore());

function Details() {
  return <aside aria-label="Panel">{usePanel().details?.content}</aside>;
}

async function renderPage(view: SessionCategoryView, mainTypeId: string | null) {
  server = await signedInApi({
    'GET /api/v1/session-categories/menu': () => ({
      categories: [{ categoryId: view.id, key: view.key, name: view.name, icon: 'star', mainTypeId }],
      arranged: true,
    }),
    'GET /api/v1/session-categories': () => ({ categories: [view] }),
    'GET /api/v1/workouts': () => ({ workouts: [] }),
    'POST /api/v1/workouts': (call) => ({ id: (call.body as { id: string }).id, status: 'ACTIVE' }),
    'POST /api/v1/workouts/:id/finish': (call) => ({ id: call.params.id, status: 'FINISHED' }),
    'GET /api/v1/workouts/:id': (call) => ({ id: call.params.id, name: 'Logged', exercises: [] }),
    'POST /api/v1/session-categories/:categoryId/types': () => ({}),
  });
  const router = createMemoryRouter(
    [
      {
        path: '/train',
        element: (
          <>
            <TrainPage />
            <Details />
          </>
        ),
      },
    ],
    { initialEntries: [`/train?category=${view.key}`] },
  );
  render(
    <QueryClientProvider client={testClient()}>
      <PanelProvider>
        <RouterProvider router={router} />
      </PanelProvider>
    </QueryClientProvider>,
  );
}

describe('a category’s actions on the web (FR-TRN-46)', () => {
  it('logs a done session of the main type', async () => {
    await renderPage(
      category([
        { id: 'type-a', name: 'Kite flying' },
        { id: 'type-b', name: 'Kite mending' },
      ]),
      'type-b',
    );

    await userEvent.click(await screen.findByRole('button', { name: 'Log a session' }));
    const minutes = await screen.findByLabelText('Minutes');
    await userEvent.clear(minutes);
    await userEvent.type(minutes, '20');
    await userEvent.click(screen.getByRole('button', { name: 'Log Kite mending' }));

    const isFinish = (c: { method: string; path: string }) =>
      c.method === 'POST' && c.path.endsWith('/finish');
    await waitFor(() => expect(server!.calls.filter(isFinish)).toHaveLength(1));
    const started = server!.to('POST /api/v1/workouts');
    expect(started).toHaveLength(1);
    expect(started[0]!.body).toMatchObject({ sessionTypeId: 'type-b', name: 'Kite mending' });
    const finished = server!.calls.filter(isFinish);
    const { startedAt } = started[0]!.body as { startedAt: string };
    const { endedAt } = finished[0]!.body as { endedAt: string };
    expect(Date.parse(endedAt) - Date.parse(startedAt)).toBe(20 * 60_000);
  });

  it('offers Add a type when the category has none, and adds it', async () => {
    await renderPage(category([{ id: 'type-old', name: 'Old kite', archived: true }]), null);

    expect(screen.queryByRole('button', { name: 'Log a session' })).toBeNull();
    await userEvent.click(await screen.findByRole('button', { name: 'Add a type' }));
    await userEvent.type(await screen.findByLabelText('Name'), 'Kite racing');
    await userEvent.click(screen.getByRole('button', { name: 'Add' }));

    await screen.findByText('Added Kite racing. You can log a session of it now.');
    const added = server!.to('POST /api/v1/session-categories/cat-kite/types');
    expect(added[0]!.body).toEqual({ name: 'Kite racing' });
  });
});

describe('sessionFromForm', () => {
  const now = new Date('2026-12-03T12:00:00');
  const input = { typeId: 't', name: 'T', date: '2026-12-03', start: '10:00', minutes: '45', notes: ' ' };

  it('works out the start and end', () => {
    const session = sessionFromForm(input, now);
    expect(session).toMatchObject({ typeId: 't', notes: null });
    if (typeof session === 'string') throw new Error(session);
    expect(session.endedAt.getTime() - session.startedAt.getTime()).toBe(45 * 60_000);
  });

  it('logs only what was done: nothing that ends after now', () => {
    expect(sessionFromForm({ ...input, start: '11:30' }, now)).toMatch(/after now/);
  });

  it('needs whole minutes', () => {
    expect(sessionFromForm({ ...input, minutes: '0' }, now)).toMatch(/minutes/);
    expect(sessionFromForm({ ...input, minutes: 'abc' }, now)).toMatch(/minutes/);
  });
});

describe('liveTypes', () => {
  it('puts the main type first and leaves archived ones out', () => {
    const view = category([
      { id: 'a', name: 'A' },
      { id: 'b', name: 'B', archived: true },
      { id: 'c', name: 'C' },
    ]);
    expect(liveTypes(view, 'c').map((t) => t.id)).toEqual(['c', 'a']);
  });
});
