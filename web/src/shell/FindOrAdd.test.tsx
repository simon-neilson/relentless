import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, Outlet, RouterProvider } from 'react-router';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';
import { CoachConversationProvider } from '../features/coach/conversation';
import { LogChatProvider } from '../features/log/sharedChat';
import { signedInApi, testClient, type FakeApi, type Handler } from '../test/fakeApi';
import { FindOrAdd } from './FindOrAdd';
import { PanelProvider, usePanel } from './panel';

// Find or add logging from the box without leaving the page (FR-WEB-15, D77). Made-up food.

function stream(events: object[]): Response {
  const body = events
    .map((event) => `event: ${(event as { type: string }).type}\ndata: ${JSON.stringify(event)}\n\n`)
    .join('');
  return new Response(body, { status: 200, headers: { 'Content-Type': 'text/event-stream' } });
}

function Host() {
  const panel = usePanel();
  return (
    <>
      <h1>A chart</h1>
      {panel.finding ? (
        <FindOrAdd />
      ) : (
        <button type="button" onClick={() => panel.setFinding(true)}>
          Open
        </button>
      )}
    </>
  );
}

let server: FakeApi;
afterEach(() => server.restore());
// jsdom has no modal dialogs: open and close it as a browser would.
beforeAll(() => {
  HTMLDialogElement.prototype.showModal ??= function (this: HTMLDialogElement) {
    this.setAttribute('open', '');
  };
  HTMLDialogElement.prototype.close ??= function (this: HTMLDialogElement) {
    this.removeAttribute('open');
  };
});

async function open(routes: Record<string, Handler> = {}) {
  server = await signedInApi({
    'POST /api/v1/conversations': () => ({ id: 'a1', task: 'assistant', status: 'ACTIVE', messages: [] }),
    'POST /api/v1/conversations/:id/messages': () =>
      stream([
        {
          type: 'APPLIED',
          applied: { kind: 'entries_logged', summary: 'Logged 1 oat bar', changesetId: 'c1' },
        },
        { type: 'DONE', text: 'ACTIVE' },
      ]),
    ...routes,
  });
  const router = createMemoryRouter(
    [
      {
        element: (
          <PanelProvider>
            <CoachConversationProvider>
              <LogChatProvider>
                <Outlet />
              </LogChatProvider>
            </CoachConversationProvider>
          </PanelProvider>
        ),
        children: [
          { path: '/trends', element: <Host /> },
          { path: '/log', element: <h1>Log page</h1> },
          { path: '/coach/ask', element: <h1>Ask your coach</h1> },
        ],
      },
    ],
    { initialEntries: ['/trends'] },
  );
  render(
    <QueryClientProvider client={testClient()}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  );
  const user = userEvent.setup();
  await user.click(await screen.findByRole('button', { name: 'Open' }));
  return { router, user };
}

describe('Find or add', () => {
  it('logs from the box with Undo, and the page stays put', async () => {
    const { router, user } = await open();

    await user.type(screen.getByRole('combobox'), 'an oat bar{Enter}');

    const result = await screen.findByRole('region', { name: 'Logged from here' });
    expect(await within(result).findByText('Logged 1 oat bar')).toBeInTheDocument();
    expect(within(result).getByRole('button', { name: 'Undo' })).toBeInTheDocument();
    expect(server.to('POST /api/v1/conversations/a1/messages')[0]!.body).toMatchObject({
      text: 'an oat bar',
    });
    expect(router.state.location.pathname).toBe('/trends');
    expect(screen.getByRole('heading', { name: 'A chart' })).toBeInTheDocument();
  });

  it('carries on in Log with the same conversation', async () => {
    const { router, user } = await open();

    await user.type(screen.getByRole('combobox'), 'an oat bar{Enter}');
    await user.click(await screen.findByRole('button', { name: 'Carry on in Log' }));

    await waitFor(() => expect(router.state.location.pathname).toBe('/log'));
    expect(screen.queryByRole('combobox')).toBeNull();
  });

  it('asks the coach a question on its page', async () => {
    const { router, user } = await open({
      'POST /api/v1/coach/questions': () => new Response('', { status: 200 }),
    });

    await user.type(screen.getByRole('combobox'), 'how is my week going?{Enter}');

    await waitFor(() => expect(router.state.location.pathname).toBe('/coach/ask'));
    expect(server.to('POST /api/v1/coach/questions')[0]!.body).toMatchObject({
      question: 'how is my week going?',
    });
  });
});
