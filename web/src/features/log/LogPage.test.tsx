import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, Outlet, RouterProvider } from 'react-router';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { CoachConversationProvider } from '../coach/conversation';
import { LogChatProvider } from './sharedChat';
import { signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import type { AgentEvent } from './data';
import LogPage from './LogPage';

// The Log page against a fake API: the day's chat, a streamed turn, questions, a message with no
// reply, favourites and photos. Made-up meals.

/** A streamed turn, as the backend sends it. */
function stream(events: AgentEvent[]): Response {
  const body = events.map((event) => `event: ${event.type}\ndata: ${JSON.stringify(event)}\n\n`).join('');
  return new Response(body, { status: 200, headers: { 'Content-Type': 'text/event-stream' } });
}

function view(patch: Record<string, unknown> = {}) {
  return { id: 'a1', task: 'assistant', status: 'ACTIVE', day: '2025-03-03', messages: [], ...patch };
}

let server: FakeApi;
const created: string[] = [];

beforeEach(() => {
  URL.createObjectURL = (() => {
    created.push('x');
    return `blob:photo-${created.length}`;
  }) as typeof URL.createObjectURL;
  URL.revokeObjectURL = () => undefined;
});
afterEach(() => server.restore());

async function open(routes: Record<string, Handler>, path = '/log?day=2025-03-03') {
  server = await signedInApi({
    'POST /api/v1/conversations': () => view(),
    'GET /api/v1/library/chips': () => ({ meals: [], foods: [], activities: [] }),
    'GET /api/v1/days/:date': (call) => ({ date: call.params.date, entries: [] }),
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
          { path: '/log', element: <LogPage /> },
          { path: '/trends', element: <p>Trends</p> },
          { path: '/you/imports/drafts/:id', element: <p>Draft</p> },
        ],
      },
    ],
    { initialEntries: [path] },
  );
  render(
    <QueryClientProvider client={testClient()}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  );
  return router;
}

describe('the Log page', () => {
  it('shows the day’s chat and undoes what the coach saved', async () => {
    await open({
      'POST /api/v1/conversations': () =>
        view({
          messages: [
            { seq: 1, from: 'person', text: 'two slices of toast', events: [], failed: false },
            {
              seq: 2,
              from: 'coach',
              text: null,
              events: [
                {
                  type: 'APPLIED',
                  applied: { kind: 'entries_logged', summary: 'Logged 2 slices of toast', changesetId: 'c1' },
                },
              ],
              failed: false,
            },
          ],
        }),
      'POST /api/v1/changesets/:id/undo': () => ({}),
    });
    const user = userEvent.setup();

    expect(await screen.findByText('two slices of toast')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Undo' }));

    expect(await screen.findByText('Undone')).toBeInTheDocument();
    expect(server.to('POST /api/v1/changesets/c1/undo')).toHaveLength(1);
    expect(server.to('POST /api/v1/conversations')[0]!.body).toEqual({ task: 'assistant' });
  });

  it('streams a reply, with the day being looked at', async () => {
    await open({
      'POST /api/v1/conversations/:id/messages': () =>
        stream([
          { type: 'STATUS', text: 'working' },
          { type: 'DELTA', text: 'Logged ' },
          { type: 'TEXT', text: 'Logged a flat white.' },
          {
            type: 'APPLIED',
            applied: { kind: 'entries_logged', summary: 'Logged 1 flat white', changesetId: 'c2' },
          },
          { type: 'DONE', text: 'ACTIVE' },
        ]),
    });
    const user = userEvent.setup();

    const input = await screen.findByRole('textbox', { name: 'Log or ask' });
    await waitFor(() => expect(input).not.toBeDisabled());
    await user.type(input, 'a flat white{Enter}');

    expect(await screen.findByText('Logged a flat white.')).toBeInTheDocument();
    expect(screen.getByText('Logged 1 flat white')).toBeInTheDocument();
    const call = server.to('POST /api/v1/conversations/a1/messages')[0]!;
    expect(call.body).toMatchObject({ text: 'a flat white', screen: { screen: 'log', date: '2025-03-03' } });
    expect(call.headers.get('Accept')).toBe('text/event-stream');
  });

  it('takes another message while the coach works, and sends it next', async () => {
    let release: () => void = () => undefined;
    const first = new Promise<void>((resolve) => {
      release = resolve;
    });
    let calls = 0;
    await open({
      'POST /api/v1/conversations/:id/messages': async (call) => {
        calls++;
        if (calls === 1) await first;
        const text = (call.body as { text: string }).text;
        return stream([
          { type: 'TEXT', text: `Logged ${text}.` },
          { type: 'DONE', text: 'ACTIVE' },
        ]);
      },
    });
    const user = userEvent.setup();

    const input = await screen.findByRole('textbox', { name: 'Log or ask' });
    await waitFor(() => expect(input).not.toBeDisabled());
    await user.type(input, 'a flat white{Enter}');
    await waitFor(() => expect(server.to('POST /api/v1/conversations/a1/messages')).toHaveLength(1));

    // The coach is still on the flat white: the banana is taken, and waits its turn.
    await user.type(input, 'a banana{Enter}');
    expect(screen.getByText('a banana')).toBeInTheDocument();
    expect(screen.getByText('Goes next')).toBeInTheDocument();
    expect(server.to('POST /api/v1/conversations/a1/messages')).toHaveLength(1);

    release();
    expect(await screen.findByText('Logged a banana.')).toBeInTheDocument();
    expect(screen.getByText('Logged a flat white.')).toBeInTheDocument();
    expect(screen.queryByText('Goes next')).not.toBeInTheDocument();
    expect(
      server.to('POST /api/v1/conversations/a1/messages').map((c) => (c.body as { text: string }).text),
    ).toEqual(['a flat white', 'a banana']);
    // Each reply sits under its own message, in the order things were said.
    const said = ['a flat white', 'Logged a flat white.', 'a banana', 'Logged a banana.'].map((text) =>
      screen.getByText(text),
    );
    for (const [earlier, later] of said.slice(0, -1).map((el, i) => [el, said[i + 1]!] as const)) {
      expect(earlier.compareDocumentPosition(later) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    }
  });

  it('asks a question with its controls and sends the answer', async () => {
    await open({
      'POST /api/v1/conversations/:id/messages': () =>
        stream([
          {
            type: 'QUESTION',
            question: {
              toolUseId: 't1',
              type: 'single_choice',
              prompt: 'What size?',
              options: [
                { value: 's', label: 'Small' },
                { value: 'l', label: 'Large' },
              ],
              allowSkip: true,
            },
          },
          { type: 'DONE', text: 'WAITING' },
        ]),
      'POST /api/v1/conversations/:id/answers': () =>
        stream([
          { type: 'TEXT', text: 'Logged a large one.' },
          { type: 'DONE', text: 'ACTIVE' },
        ]),
    });
    const user = userEvent.setup();

    await user.type(await screen.findByRole('textbox', { name: 'Log or ask' }), 'a latte{Enter}');
    const card = await screen.findByRole('region', { name: 'A question from your coach' });
    await user.click(within(card).getByRole('button', { name: 'Large' }));

    expect(await screen.findByText('Logged a large one.')).toBeInTheDocument();
    expect(within(card).getByText('Large')).toBeInTheDocument();
    expect(within(card).queryByRole('button', { name: 'Skip' })).not.toBeInTheDocument();
    expect(server.to('POST /api/v1/conversations/a1/answers')[0]!.body).toEqual({
      toolUseId: 't1',
      value: 'l',
    });
  });

  it('marks a message that got no reply, and removes it', async () => {
    await open({
      'POST /api/v1/conversations/:id/messages': () =>
        stream([
          { type: 'ERROR', text: 'Your coach couldn’t finish this.' },
          { type: 'DONE', text: 'ACTIVE' },
        ]),
      'DELETE /api/v1/conversations/:id/failure': () => new Response(null, { status: 204 }),
    });
    const user = userEvent.setup();

    await user.type(await screen.findByRole('textbox', { name: 'Log or ask' }), 'soup{Enter}');

    expect(await screen.findByText('Your coach couldn’t finish this.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Remove' }));
    expect(screen.queryByText('soup')).not.toBeInTheDocument();
  });

  it('logs a meal in one click on the day being looked at', async () => {
    await open({
      'GET /api/v1/library/chips': () => ({
        meals: [{ id: 'm1', name: 'Usual breakfast' }],
        foods: [],
        activities: [],
      }),
      'POST /api/v1/library/meals/:id/log': () => ({ changesetId: 'c3', entries: [] }),
    });
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Usual breakfast' }));

    expect(await screen.findByText('Logged Usual breakfast')).toBeInTheDocument();
    expect(server.to('POST /api/v1/library/meals/m1/log')[0]!.body).toEqual({ occurredOn: '2025-03-03' });
  });

  it('adds a serve with each click, and shows the day’s count on the chip (D76)', async () => {
    let serves = 0;
    await open({
      'GET /api/v1/library/chips': () => ({
        meals: [],
        foods: [{ id: 'f1', name: 'Test bun', basis: 'PER_PIECE' }],
        activities: [],
      }),
      'GET /api/v1/library/foods/day': () => ({
        date: '2025-03-03',
        foods: serves ? [{ foodItemId: 'f1', entryId: 'e1', serves }] : [],
      }),
      'POST /api/v1/library/foods/:id/tap': () => {
        serves += 1;
        return {
          changesetId: `c${serves}`,
          entries: [{ description: serves === 1 ? 'Test bun' : `${serves} × Test bun` }],
        };
      },
    });
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: /Test bun/ }));
    expect(await screen.findByText('Logged Test bun')).toBeInTheDocument();
    await user.click(await screen.findByRole('button', { name: /Test bun.*1 today/ }));
    expect(await screen.findByText('Logged 2 × Test bun')).toBeInTheDocument();
    expect(await screen.findByLabelText('2 today')).toBeInTheDocument();
    expect(server.to('POST /api/v1/library/foods/f1/tap').map((c) => c.body)).toEqual([
      { occurredOn: '2025-03-03' },
      { occurredOn: '2025-03-03' },
    ]);
  });

  it('right-click sets how many with − and +, or deletes the day’s entry (D76)', async () => {
    await open({
      'GET /api/v1/library/chips': () => ({
        meals: [],
        foods: [{ id: 'f3', name: 'Test drink', basis: 'PER_100ML', servingNote: '1 cup', serveSize: 250 }],
        activities: [],
      }),
      'GET /api/v1/library/foods/day': () => ({
        date: '2025-03-03',
        foods: [{ foodItemId: 'f3', entryId: 'e3', serves: 2 }],
      }),
      'PUT /api/v1/library/foods/:id/day': () => ({
        changesetId: 'c5',
        entries: [{ description: '3 × Test drink' }],
      }),
      'DELETE /api/v1/entries/:id': () => ({ changesetId: 'c6', entries: [] }),
    });
    const user = userEvent.setup();

    const chip = await screen.findByRole('button', { name: /Test drink.*2 today/ });
    await user.pointer({ keys: '[MouseRight]', target: chip });
    await user.click(screen.getByRole('menuitem', { name: 'Set how many…' }));
    expect(screen.getByText(/1 serve is 1 cup, 250 ml/)).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: /How many\?/ })).toHaveValue('2');
    await user.click(screen.getByRole('button', { name: 'One more' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText('Logged 3 × Test drink')).toBeInTheDocument();
    expect(server.to('PUT /api/v1/library/foods/f3/day')[0]!.body).toEqual({
      occurredOn: '2025-03-03',
      quantity: 3,
      unit: 'serve',
    });

    await user.pointer({ keys: '[MouseRight]', target: screen.getByRole('button', { name: /Test drink/ }) });
    await user.click(screen.getByRole('menuitem', { name: 'Set how many…' }));
    await user.click(screen.getByRole('radio', { name: 'ml' }));
    await user.type(screen.getByRole('textbox', { name: /How much Test drink/ }), '450');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(server.to('PUT /api/v1/library/foods/f3/day')).toHaveLength(2));
    expect(server.to('PUT /api/v1/library/foods/f3/day')[1]!.body).toMatchObject({
      quantity: 450,
      unit: 'ml',
    });

    await user.pointer({ keys: '[MouseRight]', target: screen.getByRole('button', { name: /Test drink/ }) });
    await user.click(screen.getByRole('menuitem', { name: 'Delete today’s test drink' }));
    await waitFor(() => expect(server.to('DELETE /api/v1/entries/e3')).toHaveLength(1));
  });

  it('asks how much of a food in ml with no serve yet, on its first click', async () => {
    await open({
      'GET /api/v1/library/chips': () => ({
        meals: [],
        foods: [{ id: 'f2', name: 'Latte', basis: 'PER_100ML' }],
        activities: [],
      }),
      'GET /api/v1/library/foods/day': () => ({ date: '2025-03-03', foods: [] }),
      'PUT /api/v1/library/foods/:id/day': () => ({
        changesetId: 'c4',
        entries: [{ description: 'Latte, 250 ml' }],
      }),
    });
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: /Latte/ }));
    await user.type(screen.getByRole('textbox', { name: /How much Latte/ }), '250');
    await user.click(screen.getByRole('button', { name: 'Save' }));

    expect(await screen.findByText('Logged Latte, 250 ml')).toBeInTheDocument();
    expect(server.to('PUT /api/v1/library/foods/f2/day')[0]!.body).toEqual({
      occurredOn: '2025-03-03',
      quantity: 250,
      unit: 'ml',
    });
  });

  it('sends photos in a photo conversation and offers the draft it proposes', async () => {
    await open({
      'POST /api/v1/conversations': (call) =>
        (call.body as { task: string }).task === 'photo' ? view({ id: 'p1', task: 'photo' }) : view(),
      'POST /api/v1/conversations/:id/photos': () => ({
        conversationId: 'p1',
        status: 'ACTIVE',
        events: [
          {
            type: 'APPLIED',
            applied: { kind: 'draft_proposed', summary: 'Lunch from your photo', detail: { draftId: 'd1' } },
          },
        ],
      }),
    });
    const user = userEvent.setup();

    await screen.findByRole('textbox', { name: 'Log or ask' });
    await user.upload(
      screen.getByTestId('photo-picker'),
      new File(['x'], 'lunch.jpg', { type: 'image/jpeg' }),
    );
    expect(screen.getByRole('list', { name: 'Photos to send' })).toBeInTheDocument();
    await user.type(screen.getByRole('textbox', { name: 'Log or ask' }), 'my lunch{Enter}');

    expect(await screen.findByText('Lunch from your photo')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Review it' })).toHaveAttribute('href', '/you/imports/drafts/d1');
    expect(server.to('POST /api/v1/conversations').map((c) => c.body)).toEqual([
      { task: 'assistant' },
      { task: 'photo', fresh: true },
    ]);
    expect(server.to('POST /api/v1/conversations/p1/photos')).toHaveLength(1);
  });

  it('refuses a file that isn’t a photo', async () => {
    await open({});
    const user = userEvent.setup({ applyAccept: false });

    await screen.findByRole('textbox', { name: 'Log or ask' });
    await user.upload(
      screen.getByTestId('photo-picker'),
      new File(['x'], 'notes.txt', { type: 'text/plain' }),
    );

    expect(screen.getByText('Only JPEG and PNG photos can be sent.')).toBeInTheDocument();
    expect(screen.queryByRole('list', { name: 'Photos to send' })).not.toBeInTheDocument();
  });
});
