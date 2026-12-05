import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import HistoryPage from './HistoryPage';

// History on the web (FR-WEB-09, FR-HIST-01, FR-HIST-02): every change, newest first, with Undo, and
// a question when an undo would overwrite later changes. Made-up figures.
const lunch = {
  id: 'c1',
  description: 'Logged lunch',
  origin: 'CHAT',
  createdAt: '2026-12-01T02:15:00Z',
  changes: [{ action: 'CREATED', description: 'Chicken salad, 420 kcal', occurredOn: '2026-12-01' }],
  changeCount: 1,
};
const weight = {
  id: 'c2',
  description: 'Logged a weight',
  origin: 'FORM',
  createdAt: '2026-12-02T21:30:00Z',
  changes: [{ action: 'CREATED', description: 'Weight 80.5 kg', occurredOn: '2026-12-03' }],
  changeCount: 1,
};
// The list comes without what each change changed; opening one reads it.
const listed = (c: typeof lunch) => ({ ...c, changes: [] });

let server: FakeApi;

afterEach(() => server.restore());

async function open(path = '/you/history', routes: Record<string, Handler> = {}) {
  server = await signedInApi({
    'GET /api/v1/history': () => ({ changesets: [listed(lunch), listed(weight)] }),
    'GET /api/v1/changesets/:id': (call) => (call.params.id === 'c1' ? lunch : weight),
    ...routes,
  });
  const router = createMemoryRouter([{ path: '/you/history', element: <HistoryPage /> }], {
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

describe('History', () => {
  it('lists changes newest first and shows the newest', async () => {
    await open();

    const list = await screen.findByRole('navigation', { name: 'Changes' });
    const buttons = await within(list).findAllByRole('button');
    expect(buttons.map((b) => b.textContent)).toEqual([
      expect.stringContaining('Logged a weight'),
      expect.stringContaining('Logged lunch'),
    ]);
    expect(screen.getByRole('heading', { level: 2, name: 'Logged a weight' })).toBeInTheDocument();
    // What it changed is read once the change is open.
    expect(await screen.findByText('Weight 80.5 kg')).toBeInTheDocument();
  });

  it('asks for the chosen span', async () => {
    await open('/you/history?span=30');

    await screen.findByRole('navigation', { name: 'Changes' });
    const [call] = server.to('GET /api/v1/history');
    expect(call!.query.get('changes')).toBe('false');
    const from = new Date(`${call!.query.get('from')}T00:00:00`);
    const to = new Date(`${call!.query.get('to')}T00:00:00`);
    expect(Math.round((to.getTime() - from.getTime()) / 86_400_000)).toBe(29);
  });

  it('undoes the chosen change', async () => {
    const user = userEvent.setup();
    await open('/you/history', { 'POST /api/v1/changesets/:id/undo': () => ({ changesetId: 'u1' }) });

    await user.click(await screen.findByRole('button', { name: /Logged lunch/ }));
    await user.click(screen.getByRole('button', { name: 'Undo' }));

    await expect.poll(() => server.to('POST /api/v1/changesets/c1/undo')).toHaveLength(1);
    expect(server.to('POST /api/v1/changesets/c1/undo')[0]!.body).toEqual({});
    // The list is read again, so the change shows as undone.
    await expect.poll(() => server.to('GET /api/v1/history').length).toBeGreaterThan(1);
  });

  it('asks before overwriting later changes, and sends the answer', async () => {
    const user = userEvent.setup();
    await open('/you/history', {
      'POST /api/v1/changesets/:id/undo': (call) =>
        (call.body as { conflictMode?: string }).conflictMode
          ? { changesetId: 'u2' }
          : json(409, { conflicts: [{ action: 'CHANGED', description: 'Weight 80.1 kg' }] }),
    });

    await user.click(await screen.findByRole('button', { name: 'Undo' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Changed Weight 80.1 kg');
    expect(screen.getByRole('button', { name: 'Undo' })).toBeDisabled();

    await user.click(within(alert).getByRole('button', { name: 'Keep them' }));
    await expect.poll(() => server.to('POST /api/v1/changesets/c2/undo')).toHaveLength(2);
    expect(server.to('POST /api/v1/changesets/c2/undo')[1]!.body).toEqual({ conflictMode: 'KEEP_LATER' });
    await expect.poll(() => screen.queryByRole('alert')).toBeNull();
  });

  it('shows a change that was undone without an Undo button', async () => {
    server = await signedInApi({
      'GET /api/v1/history': () => ({ changesets: [{ ...weight, revertedAt: '2026-12-02T22:00:00Z' }] }),
    });
    const router = createMemoryRouter([{ path: '/', element: <HistoryPage /> }]);
    render(
      <QueryClientProvider client={testClient()}>
        <PanelProvider>
          <RouterProvider router={router} />
        </PanelProvider>
      </QueryClientProvider>,
    );

    expect(await screen.findByText('Undone')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Undo' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Logged a weight/ })).toHaveTextContent('undone');
  });

  it('says when nothing changed', async () => {
    await open('/you/history', { 'GET /api/v1/history': () => ({ changesets: [] }) });
    expect(await screen.findByText('No changes in this span.')).toBeInTheDocument();
  });

  it('says when the list can’t load', async () => {
    await open('/you/history', { 'GET /api/v1/history': () => json(500, { title: 'Down' }) });
    expect(await screen.findByText('Your history couldn’t load.')).toBeInTheDocument();
  });
});
