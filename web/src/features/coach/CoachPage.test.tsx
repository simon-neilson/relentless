import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import CoachPage, { periodText, shortDate } from './CoachPage';

// The Coach page against a fake API: the list, a review written again, a question asked, and a
// suggested change decided. Made-up reviews and answers.
const reviews = [
  {
    id: 'r1',
    task: 'weekly_review',
    title: 'A steady week',
    periodStart: '2025-03-03',
    periodEnd: '2025-03-09',
  },
  { id: 'r2', task: 'session_review', title: 'Upper body', periodStart: '2025-03-05', hasAlert: true },
];
const questions = [
  { id: 'q1', task: 'ask', title: 'Is my protein enough?', startedAt: '2025-03-06T09:00:00Z' },
];

function stream(events: [string, unknown][]): Response {
  const body = events.map(([name, value]) => `event: ${name}\ndata: ${JSON.stringify(value)}\n\n`).join('');
  return new Response(body, { status: 200, headers: { 'Content-Type': 'text/event-stream' } });
}

let server: FakeApi;
afterEach(() => server.restore());

async function open(path: string, routes: Record<string, Handler> = {}) {
  server = await signedInApi({
    'GET /api/v1/reviews': () => ({ outputs: reviews }),
    'GET /api/v1/coach/questions': () => ({ outputs: questions }),
    'GET /api/v1/context/proposals': () => ({ proposals: [] }),
    'GET /api/v1/briefings/today': () => ({
      availability: 'AVAILABLE',
      briefing: { id: 'b1', status: 'READY', bodyMd: 'Today looks like a rest day.' },
    }),
    ...routes,
  });
  const router = createMemoryRouter(
    [
      { path: '/coach', element: <CoachPage /> },
      { path: '/coach/ask', element: <CoachPage /> },
      { path: '/coach/weekly', element: <CoachPage /> },
      { path: '/coach/suggestions', element: <CoachPage /> },
      { path: '/coach/:kind/:id', element: <CoachPage /> },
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

describe('the Coach page', () => {
  it('lists the reviews and questions beside today’s briefing', async () => {
    await open('/coach');

    expect(await screen.findByText('Today looks like a rest day.')).toBeInTheDocument();
    const list = screen.getByRole('navigation', { name: 'From your coach' });
    expect(within(list).getByRole('link', { name: /A steady week/ })).toHaveAttribute(
      'href',
      '/coach/reviews/r1',
    );
    expect(await within(list).findByRole('link', { name: /Is my protein enough/ })).toHaveAttribute(
      'href',
      '/coach/questions/q1',
    );
    expect(within(list).getByText(/A warning sign/)).toBeInTheDocument();
    expect(within(list).queryByText('Suggested changes')).not.toBeInTheDocument();
  });

  it('writes a weekly review again for its own week', async () => {
    await open('/coach/reviews/r1', {
      'GET /api/v1/reviews/:id': () => ({
        id: 'r1',
        task: 'weekly_review',
        status: 'READY',
        periodStart: '2025-03-03',
        bodyMd: 'You trained four times.',
      }),
      'POST /api/v1/reviews/weekly': () =>
        stream([
          ['text', { delta: 'You trained ' }],
          ['done', { id: 'r1', task: 'weekly_review', status: 'READY', bodyMd: 'You trained five times.' }],
        ]),
    });
    const user = userEvent.setup();

    expect(await screen.findByText('You trained four times.')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Week of 3 Mar 2025' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Write again' }));

    await waitFor(() => expect(server.to('POST /api/v1/reviews/weekly')).toHaveLength(1));
    const query = server.to('POST /api/v1/reviews/weekly')[0]!.query;
    expect(query.get('regenerate')).toBe('true');
    expect(query.get('weekStart')).toBe('2025-03-03');
  });

  it('asks a question and opens the answer', async () => {
    const router = await open('/coach/ask', {
      'POST /api/v1/coach/questions': () =>
        stream([
          ['text', { delta: 'About right.' }],
          ['done', { id: 'q9', task: 'ask', status: 'READY', bodyMd: 'About right.' }],
        ]),
      'GET /api/v1/coach/questions/:id': () => ({
        id: 'q9',
        task: 'ask',
        status: 'READY',
        question: 'Am I eating enough?',
        bodyMd: 'About right.',
      }),
    });
    const user = userEvent.setup();

    await user.type(screen.getByRole('textbox', { name: /Ask about your progress/ }), 'Am I eating enough?');
    await user.click(screen.getByRole('button', { name: 'Ask' }));

    await waitFor(() => expect(router.state.location.pathname).toBe('/coach/questions/q9'));
    expect(server.to('POST /api/v1/coach/questions')[0]!.body).toEqual({
      question: 'Am I eating enough?',
      followUpOf: null,
    });
    expect(await screen.findByText('Am I eating enough?')).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'Ask a follow-up' })).toBeInTheDocument();
  });

  it('says so when a review isn’t there', async () => {
    await open('/coach/reviews/nope', { 'GET /api/v1/reviews/:id': () => json(404, { title: 'Not found' }) });

    expect(await screen.findByText('That couldn’t be found.')).toBeInTheDocument();
  });

  it('accepts a suggested change, and holds back one whose section has changed since', async () => {
    let decided = false;
    await open('/coach/suggestions', {
      'GET /api/v1/context/proposals': () => ({
        proposals: decided
          ? []
          : [
              {
                id: 'p1',
                sectionId: 's1',
                sectionTitle: 'Goals',
                reason: 'You said you want to run a 10 km race.',
                currentBodyMd: 'Lose 5 kg',
                proposedBodyMd: 'Lose 5 kg\nRun a 10 km race',
                baseVersion: 2,
                currentVersion: 2,
              },
              {
                id: 'p2',
                sectionId: 's2',
                sectionTitle: 'Training',
                reason: 'You train on Saturdays now.',
                currentBodyMd: 'Gym on Mondays',
                proposedBodyMd: 'Gym on Saturdays',
                baseVersion: 1,
                currentVersion: 3,
              },
            ],
      }),
      'POST /api/v1/context/proposals/:id/accept': () => {
        decided = true;
        return { id: 'p1', status: 'ACCEPTED' };
      },
    });
    const user = userEvent.setup();

    expect(await screen.findByText('Run a 10 km race')).toBeInTheDocument();
    const [first, second] = screen.getAllByRole('button', { name: 'Accept' });
    expect(second).toBeDisabled();
    expect(screen.getByText(/has changed since your coach suggested this/)).toBeInTheDocument();
    await user.click(first!);

    await waitFor(() => expect(server.to('POST /api/v1/context/proposals/p1/accept')).toHaveLength(1));
    expect(await screen.findByText(/Nothing waiting/)).toBeInTheDocument();
  });
});

describe('dates on the Coach page', () => {
  it('leave out this year', () => {
    const now = new Date(2025, 5, 1);
    expect(shortDate('2025-03-03', now)).toBe('3 Mar');
    expect(shortDate('2024-03-03', now)).toBe('3 Mar 2024');
    expect(shortDate(null, now)).toBe('');
    expect(periodText({ task: 'session_review', startedAt: '2025-03-05T09:00:00Z' })).toContain('Mar');
  });
});
