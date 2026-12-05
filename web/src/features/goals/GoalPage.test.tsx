import { render, screen } from '@testing-library/react';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, Outlet, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { CoachConversationProvider } from '../coach/conversation';
import { signedInApi, testClient, type FakeApi } from '../../test/fakeApi';
import GoalPage from './GoalPage';

// A made-up goal and figures.
const goal = {
  id: 'goal-a',
  name: 'Lighter by spring',
  kind: 'MEASURED',
  metric: 'weight.trend',
  comparator: 'AT_MOST',
  target: 80,
  unit: 'kg',
  value: 84.2,
  status: 'ON_TRACK',
  severity: 0,
  expected: 84.5,
  start: 87,
  due: '2026-09-30',
  summary: 'Lighter by spring: weight at most 80 kg',
};

let server: FakeApi | undefined;
afterEach(() => server?.restore());

async function renderPage(moving: object[], status = 'ON_TRACK') {
  server = await signedInApi({
    'GET /api/v1/goals/goal-a/page': () => ({ date: '2026-06-15', goal: { ...goal, status }, moving }),
    'GET /api/v1/trends': () => ({ label: 'Weight trend', unit: 'kg', series: [] }),
    'POST /api/v1/goals/goal-a/lifecycle': () => ({ date: '2026-06-15', goals: [] }),
  });
  const router = createMemoryRouter(
    [
      {
        element: (
          <CoachConversationProvider>
            <Outlet />
          </CoachConversationProvider>
        ),
        children: [{ path: '/goals/:id', element: <GoalPage /> }],
      },
    ],
    { initialEntries: ['/goals/goal-a'] },
  );
  render(
    <QueryClientProvider client={testClient()}>
      <PanelProvider>
        <RouterProvider router={router} />
      </PanelProvider>
    </QueryClientProvider>,
  );
}

describe("a goal's page at desk width (FR-GOAL-16, FR-WEB-14)", () => {
  it('shows the headline, figures and what is moving with it', async () => {
    await renderPage([
      {
        metric: 'activity.steps',
        label: 'Steps',
        unit: 'steps',
        recent: 9100,
        usual: 7400,
        verdict: 'HELPING',
        size: 0.6,
      },
    ]);

    expect(await screen.findByTestId('goal-figure')).toHaveTextContent('84.2');
    expect(screen.getByText('Target 80.0 kg')).toBeInTheDocument();
    expect(screen.getByText('Steps')).toBeInTheDocument();
    expect(screen.getByText('Helping')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Ask about this goal' })).toBeInTheDocument();
  });

  it('says what it needs with nothing to compare yet', async () => {
    await renderPage([]);

    expect(await screen.findByText(/Nothing to compare yet/)).toBeInTheDocument();
  });

  it('pauses the goal', async () => {
    await renderPage([]);
    (await screen.findByRole('button', { name: 'Pause' })).click();

    await screen.findByRole('button', { name: 'Pause' });
    expect(server!.to('POST /api/v1/goals/goal-a/lifecycle')).toHaveLength(1);
  });

  it('offers to move the dates back when a paused goal resumes', async () => {
    await renderPage([], 'PAUSED');

    expect(await screen.findByRole('button', { name: 'Resume and move the dates back' })).toBeInTheDocument();
  });
});
