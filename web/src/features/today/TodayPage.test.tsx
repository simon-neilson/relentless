import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { addDays, formatDay, isoDate, today } from '../../lib/dates';
import { PanelProvider } from '../../shell/panel';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import TodayPage from './TodayPage';

// Today on the web (WEB.md §4): the cards in the account's order, and moving between days. Made-up
// figures.
let server: FakeApi;

afterEach(() => server.restore());

async function open(path = '/', routes: Record<string, Handler> = {}) {
  server = await signedInApi({
    'GET /api/v1/today/layout': () => ({
      cards: [{ key: 'macros' }, { key: 'energy', shown: false }],
      metrics: [],
    }),
    'GET /api/v1/stats/days/:date': (call) => ({
      date: call.params.date,
      partial: false,
      out: 2500,
      intake: { kcal: 1900, proteinG: 140, carbsG: 180, fatG: 60, fibreG: 30 },
      targets: [],
    }),
    'GET /api/v1/days/:date': (call) => ({ date: call.params.date, entries: [] }),
    'GET /api/v1/goals': () => ({ goals: [] }),
    'GET /api/v1/briefings/today': () => json(404),
    ...routes,
  });
  const router = createMemoryRouter([{ path: '/', element: <TodayPage /> }], { initialEntries: [path] });
  render(
    <QueryClientProvider client={testClient()}>
      <PanelProvider>
        <RouterProvider router={router} />
      </PanelProvider>
    </QueryClientProvider>,
  );
  return { router, user: userEvent.setup() };
}

const statsDays = () =>
  server.calls.filter((c) => c.path.startsWith('/api/v1/stats/days/')).map((c) => c.params.date);

describe('Today', () => {
  it('shows today, and Next is off', async () => {
    await open();

    expect(await screen.findByRole('heading', { level: 1 })).toHaveTextContent(formatDay(today()));
    expect(screen.getByRole('button', { name: 'Next day (→)' })).toBeDisabled();
    await expect.poll(statsDays).toContain(isoDate(today()));
  });

  it('shows the cards the account chose, and leaves out the hidden ones', async () => {
    await open();

    expect(await screen.findByText('Protein')).toBeInTheDocument();
    expect(screen.queryByText('kcal so far')).not.toBeInTheDocument();
  });

  it('goes back a day with the button or the arrow key, and back to today', async () => {
    const { router, user } = await open();
    const yesterday = isoDate(addDays(today(), -1));

    await user.click(await screen.findByRole('button', { name: 'Previous day (←)' }));
    expect(router.state.location.search).toBe(`?day=${yesterday}`);
    await expect.poll(statsDays).toContain(yesterday);

    await user.keyboard('{ArrowLeft}');
    expect(router.state.location.search).toBe(`?day=${isoDate(addDays(today(), -2))}`);

    await user.click(screen.getByRole('button', { name: 'Back to today' }));
    expect(router.state.location.search).toBe('');
  });

  it('never shows a day that hasn’t happened', async () => {
    await open(`/?day=${isoDate(addDays(today(), 3))}`);

    expect(await screen.findByRole('heading', { level: 1 })).toHaveTextContent(formatDay(today()));
  });

  it('says when the day’s figures can’t load', async () => {
    await open('/', { 'GET /api/v1/stats/days/:date': () => json(503, { title: 'Down' }) });

    expect(await screen.findByText(/figures couldn’t be loaded/)).toBeInTheDocument();
  });

  it('offers a goal suggested from About you, and Confirm sends it (D78)', async () => {
    const target = (id: string, summary: string, version: number) => ({
      id,
      sectionId: 's1',
      sectionTitle: 'Goals',
      summary,
      version,
    });
    const { user } = await open('/', {
      'GET /api/v1/today/checks': () => ({
        items: [
          {
            key: 'target:t2',
            kind: 'GOAL_TO_CONFIRM',
            since: '2026-12-05',
            actions: [],
            target: target('t2', 'Target weight: at most 80 kg by 1 March', 1),
            replaces: target('t1', 'Target weight: at most 80 kg', 3),
          },
        ],
      }),
      'PATCH /api/v1/context/targets/:id': () => target('t1', 'changed', 4),
    });

    expect(
      await screen.findByText(
        'Change a goal to Target weight: at most 80 kg by 1 March. It was Target weight: at most 80 kg.',
      ),
    ).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Confirm' }));
    await expect.poll(() => server.to('PATCH /api/v1/context/targets/t2')).toHaveLength(1);
    expect(server.to('PATCH /api/v1/context/targets/t2')[0]!.body).toEqual({
      expectedVersion: 1,
      status: 'CONFIRMED',
    });
  });
});
