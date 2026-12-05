import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { DemoChooser, SLOW_AFTER_MS } from './DemoChooser';
import { resetSessionForTests, session } from './session';

const PROFILES = {
  enabled: true,
  profiles: [
    { id: 'a1', name: 'Made-up one', summary: 'Wears a watch and never logs food' },
    { id: 'b2', name: 'Made-up two', summary: 'Lifts and runs' },
  ],
};

function respond(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
}

describe('try a demo', () => {
  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
    resetSessionForTests();
  });

  it('offers the made-up people and opens the one chosen, with no password', async () => {
    const fetch = vi.fn((input: RequestInfo | URL) =>
      Promise.resolve(
        String(input).endsWith('/api/v1/auth/demo')
          ? respond(PROFILES)
          : respond({ accessToken: 'demo-token', expiresIn: 900, tokenType: 'Bearer' }),
      ),
    );
    vi.stubGlobal('fetch', fetch);
    render(<DemoChooser sharedComputer={false} initiallyOpen={false} />);

    fireEvent.click(await screen.findByRole('button', { name: /Try a demo/ }));
    fireEvent.click(screen.getByRole('button', { name: /Made-up two/ }));

    await waitFor(() => expect(session.getState().status).toBe('signedIn'));
    const [url, init] = fetch.mock.calls[1] as unknown as [string, RequestInit];
    expect(url).toBe('/api/v1/auth/web/demo');
    expect(JSON.parse(String(init.body))).toMatchObject({ profileId: 'b2', sharedComputer: false });
  });

  it('says why it is waiting when a demo takes a while to open', async () => {
    const fetch = vi.fn((input: RequestInfo | URL) =>
      String(input).endsWith('/api/v1/auth/demo')
        ? Promise.resolve(respond(PROFILES))
        : new Promise<Response>(() => {}),
    );
    vi.stubGlobal('fetch', fetch);
    render(<DemoChooser sharedComputer={false} initiallyOpen />);
    const two = await screen.findByRole('button', { name: /Made-up two/ });

    vi.useFakeTimers();
    fireEvent.click(two);
    expect(screen.queryByRole('status')).toBeNull();
    act(() => vi.advanceTimersByTime(SLOW_AFTER_MS));

    expect(screen.getByRole('status')).toHaveTextContent('Getting Made-up two’s data ready');
  });

  it('shows nothing when the server offers no demos', async () => {
    const fetch = vi.fn(() => Promise.resolve(respond({ enabled: false, profiles: [] })));
    vi.stubGlobal('fetch', fetch);
    const { container } = render(<DemoChooser sharedComputer={false} initiallyOpen />);

    await waitFor(() => expect(fetch).toHaveBeenCalled());
    expect(container).toBeEmptyDOMElement();
  });
});
