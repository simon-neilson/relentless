import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider, usePanel } from '../../shell/panel';
import { signedInApi, testClient, type FakeApi } from '../../test/fakeApi';
import { SessionsTable } from './SessionsTable';

// Made-up sessions.
let server: FakeApi | undefined;
afterEach(() => server?.restore());

function Details() {
  return <aside aria-label="Panel">{usePanel().details?.label}</aside>;
}

describe('the sessions table', () => {
  it('opens a session from anywhere on its row, and marks the row', async () => {
    server = await signedInApi({
      'GET /api/v1/workouts': () => ({
        workouts: [
          { id: 'w1', name: 'Kite flying', occurredOn: '2026-11-30', startedAt: '2026-11-30T09:00:00Z' },
          { id: 'w2', name: 'Kite mending', occurredOn: '2026-11-29', startedAt: '2026-11-29T09:00:00Z' },
        ],
      }),
      'GET /api/v1/session-categories': () => ({ categories: [] }),
      'GET /api/v1/workouts/:id': (call) => ({ id: call.params.id, name: 'Kite mending', exercises: [] }),
    });
    render(
      <QueryClientProvider client={testClient()}>
        <PanelProvider>
          <SessionsTable />
          <Details />
        </PanelProvider>
      </QueryClientProvider>,
    );

    const row = (await screen.findByText('Kite mending')).closest('tr')!;
    await userEvent.click(row.cells[row.cells.length - 1]!);

    expect(
      within(screen.getByRole('complementary', { name: 'Panel' })).getByText('Kite mending'),
    ).toBeTruthy();
    expect(row).toHaveAttribute('aria-current', 'true');
    expect(screen.getByText('Kite flying').closest('tr')).not.toHaveAttribute('aria-current');
  });
});
