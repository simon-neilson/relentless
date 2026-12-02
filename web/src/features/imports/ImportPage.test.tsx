import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import ImportPage from './ImportPage';
import ImportsPage from './ImportsPage';

// One import against a fake API: mapping it, choosing how its days come in, running it, and a
// file dropped or chosen on Imports. Made-up headers and rows.
const headers = ['Day', 'Energy', 'Diary', 'Body weight', 'Gym'];
function job(patch: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    id: 'i1',
    fileName: 'test.csv',
    kind: 'CSV',
    status: 'NEEDS_MAPPING',
    sheets: [{ name: 'Sheet1', headers, rows: 2, gymGrid: false, sessions: [] }],
    sheet: 'Sheet1',
    headers,
    preview: [['3/03/2025', '2000', 'Toast; soup', '80.1', 'x']],
    rows: 2,
    mapping: null,
    mode: null,
    notes: [],
    progress: { daysTotal: 0, daysDone: 0 },
    estimate: { days: 2, costAud: 0.04, model: 'm', inputTokens: 1, outputTokens: 1 },
    ...patch,
  };
}
const mapping = {
  sheet: 'Sheet1',
  dateColumn: 'Day',
  kcal: 'Energy',
  notes: 'Diary',
  measurements: [{ column: 'Body weight', typeKey: 'weight', unit: null }],
  activities: [],
};

let server: FakeApi;
afterEach(() => server.restore());

async function open(path: string, routes: Record<string, Handler>) {
  server = await signedInApi({
    'GET /api/v1/measurement-types': () => ({ types: [{ key: 'weight', label: 'Weight', unit: 'kg' }] }),
    'GET /api/v1/drafts': () => ({ drafts: [] }),
    'GET /api/v1/imports': () => ({ imports: [] }),
    ...routes,
  });
  const router = createMemoryRouter(
    [
      { path: '/you/imports', element: <ImportsPage /> },
      { path: '/you/imports/:importId', element: <ImportPage /> },
      { path: '/you/imports/drafts/:draftId', element: <p>Draft</p> },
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

describe('an import', () => {
  it('is mapped by hand, its activity type kept as data, then chooses daily totals', async () => {
    await open('/you/imports/i1', {
      'GET /api/v1/imports/:id': () => job(),
      'POST /api/v1/imports/:id/mapping': (call) => {
        const body = call.body as { mapping: unknown; mode: string };
        return job({ status: 'MAPPED', mapping: body.mapping, mode: body.mode, mappingSource: 'USER' });
      },
    });
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Map it myself' }));
    await user.click(screen.getByRole('button', { name: 'Use this mapping' }));
    expect(screen.getByText('Choose the date column.')).toBeInTheDocument();

    await user.selectOptions(screen.getByRole('combobox', { name: 'Date' }), 'Day');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Calories' }), 'Energy');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Notes' }), 'Diary');
    await user.click(screen.getByRole('button', { name: 'Add a measurement column' }));
    await user.selectOptions(screen.getByLabelText('Measurement 1 column'), 'Body weight');
    await user.selectOptions(screen.getByLabelText('Measurement 1'), 'weight');
    await user.click(screen.getByRole('button', { name: 'Add an activity column' }));
    await user.selectOptions(screen.getByLabelText('Activity 1 column'), 'Gym');
    await user.type(screen.getByLabelText('Activity 1 type'), 'Strength session');
    await user.click(screen.getByRole('button', { name: 'Use this mapping' }));

    await waitFor(() => expect(server.to('POST /api/v1/imports/i1/mapping')).toHaveLength(1));
    expect(server.to('POST /api/v1/imports/i1/mapping')[0]!.body).toMatchObject({
      mode: 'DAILY_TOTALS',
      mapping: {
        sheet: 'Sheet1',
        dateColumn: 'Day',
        kcal: 'Energy',
        proteinG: null,
        notes: 'Diary',
        alcohol: null,
        measurements: [{ column: 'Body weight', typeKey: 'weight', unit: null }],
        activities: [{ column: 'Gym', type: 'strength_session' }],
      },
    });
    expect(await screen.findByText('Mapped by you.')).toBeInTheDocument();
    expect(screen.getByText(/About \$0\.04 for 2 days/)).toBeInTheDocument();
  });

  it('asks Claude to propose a mapping', async () => {
    await open('/you/imports/i1', {
      'GET /api/v1/imports/:id': () => job(),
      'POST /api/v1/imports/:id/propose-mapping': () =>
        job({ status: 'MAPPED', mapping, mode: 'DAILY_TOTALS', mappingSource: 'AI' }),
    });
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Ask Claude to map it' }));
    expect(await screen.findByText(/Proposed by Claude/)).toBeInTheDocument();
    expect(screen.getByText('Calories')).toBeInTheDocument();
  });

  it('itemises at the cost shown, then leads to its draft', async () => {
    let state = job({ status: 'MAPPED', mapping, mode: 'DAILY_TOTALS', mappingSource: 'DETECTED' });
    await open('/you/imports/i1', {
      'GET /api/v1/imports/:id': () => state,
      'POST /api/v1/imports/:id/mapping': (call) => {
        state = { ...state, mode: (call.body as { mode: string }).mode };
        return state;
      },
      'POST /api/v1/imports/:id/run': () => {
        state = { ...state, status: 'READY', draftId: 'd9' };
        return state;
      },
    });
    const user = userEvent.setup();
    await user.click(await screen.findByRole('radio', { name: /Itemised by Claude/ }));
    expect(server.to('POST /api/v1/imports/i1/mapping')[0]!.body).toMatchObject({ mode: 'ITEMISED' });
    await user.click(await screen.findByRole('button', { name: 'Run it, about $0.04' }));
    await waitFor(() => expect(server.to('POST /api/v1/imports/i1/run')).toHaveLength(1));
    expect(server.to('POST /api/v1/imports/i1/run')[0]!.query.get('progress')).toBeNull();
    expect(await screen.findByRole('link', { name: 'Review the draft' })).toHaveAttribute(
      'href',
      '/you/imports/drafts/d9',
    );
  });

  it('runs daily totals with a token to follow, and says why it failed', async () => {
    await open('/you/imports/i1', {
      'GET /api/v1/imports/:id': () => job({ status: 'MAPPED', mapping, mode: 'DAILY_TOTALS' }),
      'POST /api/v1/imports/:id/run': () => json(409, { detail: 'This import is being itemised.' }),
    });
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Run the import' }));
    expect(await screen.findByText('This import is being itemised.')).toBeInTheDocument();
    expect(server.to('POST /api/v1/imports/i1/run')[0]!.query.get('progress')).toMatch(/[0-9a-f-]{36}/);
  });

  it('adds a gym grid’s exercises to Train', async () => {
    await open('/you/imports/i1', {
      'GET /api/v1/imports/:id': () =>
        job({
          sheets: [
            { name: 'Sheet1', headers, rows: 2, gymGrid: false, sessions: [] },
            {
              name: 'Block',
              headers: [],
              rows: 5,
              gymGrid: true,
              sessions: [{ name: 'A', exercises: ['Row', 'Squat'] }],
            },
          ],
        }),
      'POST /api/v1/imports/:id/gym-grid': () => ({
        created: [{ id: 'e1' }, { id: 'e2' }],
        existing: [],
        proposedByCoach: false,
      }),
    });
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Add its 2 exercises to Train' }));
    expect(await screen.findByText(/Added 2 to Train’s library/)).toBeInTheDocument();
    expect(server.to('POST /api/v1/imports/i1/gym-grid')[0]!.body).toEqual({ sheet: 'Block' });
  });

  it('takes a chosen file, refuses one over 10 MB, and opens what it read', async () => {
    const router = await open('/you/imports', {
      'POST /api/v1/imports': () => job(),
      'GET /api/v1/imports/:id': () => job(),
    });
    const user = userEvent.setup({ applyAccept: false });
    const input = await screen.findByLabelText('Choose a file to import');
    const big = new File(['x'], 'big.csv', { type: 'text/csv' });
    Object.defineProperty(big, 'size', { value: 11 * 1024 * 1024 });
    await user.upload(input, big);
    expect(screen.getByText(/over 10 MB/)).toBeInTheDocument();
    expect(server.to('POST /api/v1/imports')).toHaveLength(0);

    await user.upload(input, new File(['Day,Energy\n3/03/2025,2000\n'], 'test.csv', { type: 'text/csv' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/you/imports/i1'));
    expect(server.to('POST /api/v1/imports')[0]!.query.get('progress')).toMatch(/[0-9a-f-]{36}/);
  });
});
