import { render, screen, waitFor } from '@testing-library/react';
import { QueryClientProvider } from '@tanstack/react-query';
import { afterEach, describe, expect, it } from 'vitest';
import { signedInApi, testClient, type FakeApi } from '../test/fakeApi';
import { SimulatedAiBanner } from './SimulatedAiBanner';

// Every environment but production simulates Claude, and says so (TEST-STRATEGY §4.2).
let server: FakeApi;

afterEach(() => server.restore());

function banner() {
  render(
    <QueryClientProvider client={testClient()}>
      <SimulatedAiBanner />
    </QueryClientProvider>,
  );
}

describe('the simulated AI banner', () => {
  it('shows when Claude is simulated', async () => {
    server = await signedInApi({ 'GET /api/v1/ai/status': () => ({ simulated: true }) });

    banner();

    expect(await screen.findByRole('note')).toHaveTextContent('Simulated AI');
  });

  it('stays away when Claude is real', async () => {
    server = await signedInApi({ 'GET /api/v1/ai/status': () => ({ simulated: false }) });

    banner();

    await waitFor(() => expect(server.to('GET /api/v1/ai/status')).toHaveLength(1));
    expect(screen.queryByRole('note')).not.toBeInTheDocument();
  });
});
