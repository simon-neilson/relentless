import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import DraftReviewPage from './DraftReviewPage';
import ImportsPage from './ImportsPage';

// Draft review against a fake API: the file's rows beside the draft, and what each action sends.
// Made-up rows and figures.
type Item = {
  id: string;
  sourceRef: string | null;
  status: string;
  note?: string | null;
  entry: Record<string, unknown>;
};
const food = (id: string, ref: string, date: string, kcal: number): Item => ({
  id,
  sourceRef: ref,
  status: 'INCLUDED',
  entry: { kind: 'FOOD', occurredOn: date, description: `Total ${id}`, food: { kcal, proteinG: 100 } },
});
const weight = (id: string, ref: string, date: string, value: number): Item => ({
  id,
  sourceRef: ref,
  status: 'INCLUDED',
  entry: {
    kind: 'MEASUREMENT',
    occurredOn: date,
    description: `Weight ${id}`,
    measurement: { typeKey: 'weight', value, unit: 'kg' },
  },
});

function makeDraft() {
  return {
    id: 'd1',
    title: 'Test sheet',
    origin: 'IMPORT',
    status: 'OPEN',
    importJobId: 'i1',
    proposals: [
      { id: 'p1', kind: 'CONTEXT_EVENT', title: 'A trip', body: 'Away for a week', status: 'PROPOSED' },
    ],
    days: [
      {
        date: '2025-03-03',
        kcal: 2000,
        committed: false,
        items: [food('a', 'r1', '2025-03-03', 2000), weight('w', 'r1', '2025-03-03', 80)],
      },
      { date: '2025-03-04', kcal: 1800, committed: false, items: [food('b', 'r2', '2025-03-04', 1800)] },
    ],
  };
}

let server: FakeApi;
afterEach(() => server.restore());

async function open(path: string, routes: Record<string, Handler> = {}) {
  const draft = makeDraft();
  server = await signedInApi({
    'GET /api/v1/drafts': () => ({
      drafts: [{ id: 'd1', title: 'Test sheet', origin: 'IMPORT', status: 'OPEN', days: 2, items: 3 }],
    }),
    'GET /api/v1/imports': () => ({
      imports: [{ id: 'i1', fileName: 'test.csv', kind: 'CSV', status: 'READY', draftId: 'd1' }],
    }),
    'GET /api/v1/drafts/:id': () => draft,
    'GET /api/v1/imports/:id/rows': () => ({
      sheet: 'Sheet1',
      headers: ['Date', 'Calories'],
      more: false,
      rows: [
        { number: 1, cells: ['3/03/2025', '2000'], sourceRef: 'r1' },
        { number: 2, cells: ['', 'stray'], sourceRef: null },
        { number: 3, cells: ['4/03/2025', '1800'], sourceRef: 'r2' },
      ],
    }),
    'PATCH /api/v1/drafts/:id': () => draft,
    'GET /api/v1/progress/:token': () => ({ done: 1, total: 3, finished: false }),
    ...routes,
  });
  const router = createMemoryRouter(
    [
      { path: '/you/imports', element: <ImportsPage /> },
      { path: '/you/imports/drafts/:draftId', element: <DraftReviewPage /> },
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

describe('imports and draft review', () => {
  it('lists drafts waiting and files, each leading to its draft', async () => {
    const router = await open('/you/imports');
    const user = userEvent.setup();
    expect(await screen.findByText('test.csv')).toBeInTheDocument();
    await user.click(screen.getByRole('link', { name: /Test sheet/ }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/you/imports/drafts/d1'));
  });

  it('shows the file beside the draft, and a file row points at its entries', async () => {
    await open('/you/imports/drafts/d1');
    const user = userEvent.setup();
    const file = await screen.findByRole('region', { name: 'The file' });
    expect(await within(file).findByText('stray')).toBeInTheDocument();
    expect(screen.getByText('Mon 3 Mar 2025')).toBeInTheDocument();

    await user.click(within(file).getByText('1800'));
    expect(screen.getByText('Total b').closest('tr')!.className).toMatch(/focused/);
  });

  it('ticks a run with shift and scales it together, leaving measurements as they are', async () => {
    await open('/you/imports/drafts/d1');
    const user = userEvent.setup();
    await user.click(await screen.findByLabelText('Tick Total a'));
    await user.keyboard('{Shift>}');
    await user.click(screen.getByLabelText('Tick Total b'));
    await user.keyboard('{/Shift}');
    expect(screen.getByText('3 ticked')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Edit ticked' }));
    await user.clear(screen.getByLabelText('Amounts, %'));
    await user.type(screen.getByLabelText('Amounts, %'), '50');
    await user.click(screen.getByRole('button', { name: 'Apply' }));

    await waitFor(() => expect(server.to('PATCH /api/v1/drafts/d1')).toHaveLength(1));
    const body = server.to('PATCH /api/v1/drafts/d1')[0]!.body as {
      items: { id: string; entry: { food: { kcal: number } } }[];
    };
    expect(body.items.map((i) => i.id)).toEqual(['a', 'b']);
    expect(body.items.map((i) => i.entry.food.kcal)).toEqual([1000, 900]);
  });

  it('leaves one out, edits one in place and decides a proposal', async () => {
    await open('/you/imports/drafts/d1');
    const user = userEvent.setup();
    const row = (await screen.findByText('Weight w')).closest('tr')!;
    await user.click(within(row).getByRole('button', { name: 'Leave out' }));
    await waitFor(() => expect(server.to('PATCH /api/v1/drafts/d1')).toHaveLength(1));
    expect(server.to('PATCH /api/v1/drafts/d1')[0]!.body).toEqual({ items: [{ op: 'EXCLUDE', id: 'w' }] });

    await user.click(screen.getByRole('button', { name: 'Edit Total a' }));
    await user.clear(screen.getByLabelText('kcal'));
    await user.type(screen.getByLabelText('kcal'), '1950{Enter}');
    await waitFor(() => expect(server.to('PATCH /api/v1/drafts/d1')).toHaveLength(2));
    expect(server.to('PATCH /api/v1/drafts/d1')[1]!.body).toMatchObject({
      items: [{ op: 'UPDATE', id: 'a', entry: { food: { kcal: 1950, proteinG: 100 } } }],
    });

    await user.click(screen.getByRole('button', { name: 'Accept' }));
    await waitFor(() => expect(server.to('PATCH /api/v1/drafts/d1')).toHaveLength(3));
    expect(server.to('PATCH /api/v1/drafts/d1')[2]!.body).toEqual({
      proposalDecisions: [{ id: 'p1', status: 'ACCEPTED' }],
    });
  });

  it('saves one day with a token to follow, then offers Undo', async () => {
    await open('/you/imports/drafts/d1', {
      'POST /api/v1/drafts/:id/commit': () => ({ changesetId: 'c1', draft: makeDraft() }),
      'POST /api/v1/changesets/:id/undo': () => ({}),
    });
    const user = userEvent.setup();
    await user.click((await screen.findAllByRole('button', { name: 'Save day' }))[0]!);
    expect(await screen.findByText('Saved Mon 3 Mar 2025.')).toBeInTheDocument();
    const commit = server.to('POST /api/v1/drafts/d1/commit')[0]!;
    expect(commit.body).toEqual({ dates: ['2025-03-03'] });
    expect(commit.query.get('progress')).toMatch(/[0-9a-f-]{36}/);

    await user.click(screen.getByRole('button', { name: 'Undo' }));
    await waitFor(() => expect(server.to('POST /api/v1/changesets/c1/undo')).toHaveLength(1));
  });

  it('discards only after asking, and says when a save fails', async () => {
    const router = await open('/you/imports/drafts/d1', {
      'POST /api/v1/drafts/:id/commit': () => json(409, { detail: 'Some days changed since.' }),
      'DELETE /api/v1/drafts/:id': () => new Response(null, { status: 204 }),
    });
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Save all days' }));
    expect(await screen.findByText('Some days changed since.')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Discard draft' }));
    await user.click(screen.getByRole('button', { name: 'Discard', hidden: true }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/you/imports'));
    expect(server.to('DELETE /api/v1/drafts/d1')).toHaveLength(1);
  });
});
