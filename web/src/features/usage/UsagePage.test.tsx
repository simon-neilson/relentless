import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { signedInApi, testClient, type FakeApi } from '../../test/fakeApi';
import UsagePage from './UsagePage';

// AI usage on the web against a fake API, as on the phone (FR-AI-05). Made-up figures.
const usage = {
  month: null,
  budget: {
    limitAud: 20,
    spentAud: 4.5,
    percentUsed: 23,
    state: 'OK',
    monthStart: '2026-12-01',
    resetsOn: '2027-01-01',
  },
  months: [
    { month: '2026-12', calls: 40, costAud: 4.5, savedAud: 1.2 },
    { month: '2026-11', calls: 100, costAud: 9, savedAud: 3 },
  ],
  tasks: [
    {
      task: 'nutritionist',
      calls: 30,
      averageLatencyMs: 2100,
      costAud: 3,
      escalationRate: 0.1,
      estimatesReused: 12,
    },
    {
      task: 'briefing',
      calls: 10,
      averageLatencyMs: 4000,
      costAud: 1.5,
      escalationRate: 0,
      estimatesReused: 0,
    },
  ],
  totalCostAud: 4.5,
  cache: [{ task: 'nutritionist', hits: 12, misses: 30, hitRate: 0.29, savedAud: 1.2, tokensSaved: 24000 }],
  ownAi: [
    {
      provider: 'test',
      providerLabel: 'Test provider',
      model: 'test-model',
      calls: 3,
      inputTokens: 1500,
      outputTokens: 400,
    },
  ],
};

let server: FakeApi;
afterEach(() => server.restore());

async function open() {
  server = await signedInApi({
    'GET /api/v1/usage': () => usage,
    'PATCH /api/v1/settings': () => [],
  });
  const router = createMemoryRouter([{ path: '/you/usage', element: <UsagePage /> }], {
    initialEntries: ['/you/usage'],
  });
  render(
    <QueryClientProvider client={testClient()}>
      <PanelProvider>
        <RouterProvider router={router} />
      </PanelProvider>
    </QueryClientProvider>,
  );
}

describe('the AI usage page', () => {
  it('shows the budget, the months, each task, what reuse saved and your own AI', async () => {
    await open();
    expect(await screen.findByText('A$4.50 of A$20.00')).toBeInTheDocument();
    expect(screen.getByText('Nutritionist')).toBeInTheDocument();
    expect(screen.getByText('Daily briefing')).toBeInTheDocument();
    expect(screen.getByText('A$1.20 saved')).toBeInTheDocument();
    expect(screen.getByText('Test provider · test-model')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /All time/ })).toBeInTheDocument();
  });

  it('asks for a month or all time, and changes the budget', async () => {
    await open();
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: /November 2026/ }));
    await waitFor(() =>
      expect(server.to('GET /api/v1/usage').some((c) => c.query.get('month') === '2026-11')).toBe(true),
    );
    await user.click(screen.getByRole('button', { name: /All time/ }));
    await waitFor(() =>
      expect(server.to('GET /api/v1/usage').some((c) => c.query.get('allTime') === 'true')).toBe(true),
    );

    await user.click(screen.getByRole('button', { name: 'Change budget' }));
    const amount = screen.getByLabelText('Monthly budget (A$)');
    await user.clear(amount);
    await user.type(amount, '5000');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Between A$0 and A$1,000');
    await user.clear(amount);
    await user.type(amount, '30');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(server.to('PATCH /api/v1/settings')).toHaveLength(1));
    expect(server.to('PATCH /api/v1/settings')[0]!.body).toEqual({ 'ai.monthlyBudgetAud': 30 });
  });
});
