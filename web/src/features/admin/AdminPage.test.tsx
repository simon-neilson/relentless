import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { PanelProvider } from '../../shell/panel';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import AdminPage from './AdminPage';
import { sinceText } from './AdminViews';
import { aud, latency, minutesText, periodOf, share, tableText, tokens } from './data';

// The admin console against a fake API: made-up labels and figures, never anyone's own.
const overview = {
  from: '2026-11-05',
  to: '2026-12-02',
  people: 4,
  activeInPeriod: 4,
  activeToday: 3,
  active7: 4,
  active28: 4,
  stickinessPercent: 74,
  retention: { eligible: 3, activeWeek4: 3, goalCheckWeek4: 2 },
  ai: {
    monthToDateAud: 7,
    projectedMonthAud: 43,
    costPerActivePersonMonthAud: 10.7,
    highestPersonMonthAud: 2.1,
    ceilingAud: 150,
  },
  days: [
    { day: '2026-12-01', activePeople: 3, aiCostAud: 1.2 },
    { day: '2026-12-02', activePeople: 4, aiCostAud: 0.8 },
  ],
};
const people = {
  people: [
    {
      key: 'you',
      label: 'You',
      joinedOn: '2026-11-02',
      lastActiveDay: null,
      activeDays7: 7,
      activeDays28: 26,
      weeksActive: 5,
      goalChecks28: 25,
      clients: ['android', 'web'],
      aiMonthAud: 2.1,
      budgetAud: 150,
      aiPaused: false,
    },
    {
      key: 'member-3',
      label: 'Member 3',
      joinedOn: '2026-11-10',
      lastActiveDay: '2026-12-01',
      activeDays7: 4,
      activeDays28: 13,
      weeksActive: 3,
      goalChecks28: 12,
      clients: ['ios'],
      aiMonthAud: 9,
      budgetAud: 10,
      aiPaused: false,
      ownAi: 'Made-up AI',
    },
  ],
};
const retention = {
  rows: [
    {
      key: 'you',
      label: 'You',
      joinedOn: '2026-11-02',
      weeks: [
        { week: 1, activeDays: 6, goalCheck: false, fromSavedChanges: true },
        { week: 2, activeDays: 7, goalCheck: true, fromSavedChanges: false },
      ],
    },
  ],
};
const engagement = {
  from: '2026-11-05',
  to: '2026-12-02',
  functions: [
    {
      key: 'log',
      label: 'Log',
      people: 4,
      requests: 1200,
      activeDaySharePercent: 90,
      previousRequests: 1000,
    },
    {
      key: 'trends',
      label: 'Trends',
      people: 2,
      requests: 40,
      activeDaySharePercent: 20,
      previousRequests: 0,
    },
  ],
  clients: [{ key: 'android', people: 4, requests: 1100 }],
};
const figures = {
  calls: 10,
  inputTokens: 5_400_000,
  outputTokens: 666_000,
  cacheReadTokens: 0,
  cacheWriteTokens: 0,
  costAud: 1.5,
  costPerCallAud: 0.15,
  meanLatencyMs: 900,
  p95LatencyMs: 7800,
  escalated: 1,
  refused: 0,
  estimatesReused: 2,
};
const ai = {
  from: '2026-11-05',
  to: '2026-12-02',
  by: 'function',
  then: 'agent',
  total: figures,
  people: 2,
  costPerPersonMonthAud: 0.8,
  groups: [
    {
      key: 'log',
      label: 'Log',
      figures,
      groups: [{ key: 'assistant', label: 'assistant', figures, groups: [] }],
    },
  ],
  ownAi: [
    { key: 'made-up', label: 'Made-up AI', people: 1, calls: 42, inputTokens: 90_000, outputTokens: 7_000 },
  ],
};

let server: FakeApi;
afterEach(() => server.restore());

async function open(path = '/admin', admin = true, routes: Record<string, Handler> = {}) {
  server = await signedInApi({
    'GET /api/v1/me/access': () => ({ admin }),
    'GET /api/v1/admin/overview': () => overview,
    'GET /api/v1/admin/people': () => people,
    'GET /api/v1/admin/retention': () => retention,
    'GET /api/v1/admin/engagement': () => engagement,
    'GET /api/v1/admin/ai': () => ai,
    ...routes,
  });
  const router = createMemoryRouter([{ path: '/admin', element: <AdminPage /> }], { initialEntries: [path] });
  render(
    <QueryClientProvider client={testClient()}>
      <PanelProvider>
        <RouterProvider router={router} />
      </PanelProvider>
    </QueryClientProvider>,
  );
  return router;
}

describe('AdminPage', () => {
  it('offers to try again when the check fails, rather than saying it is not there', async () => {
    let fail = true;
    await open('/admin', true, {
      'GET /api/v1/me/access': () => (fail ? json(503, { title: 'Starting' }) : { admin: true }),
    });
    const again = await screen.findByRole('button', { name: 'Try again' });
    expect(screen.queryByText(/nothing at this address/)).not.toBeInTheDocument();
    fail = false;
    await userEvent.click(again);
    expect(await screen.findByRole('radio', { name: 'Overview' })).toBeInTheDocument();
  });

  it('is not there for someone without the role, and asks for nothing else', async () => {
    await open('/admin', false);
    expect(await screen.findByText(/nothing at this address/)).toBeInTheDocument();
    expect(server.calls.filter((c) => c.path.startsWith('/api/v1/admin'))).toHaveLength(0);
  });

  it('shows the overview: tiles, the chart, retention and people', async () => {
    await open();
    expect(await screen.findByText('4 of 4')).toBeInTheDocument();
    expect(screen.getByText('74%')).toBeInTheDocument();
    expect(screen.getByText('3 of 3 active')).toBeInTheDocument();
    expect(screen.getByText('A$10.70 / mo')).toBeInTheDocument();
    expect(screen.getByRole('img', { name: /over 2 days/ })).toBeInTheDocument();
    expect(server.to('GET /api/v1/admin/overview')[0]?.query.get('to')).toMatch(/^\d{4}-\d{2}-\d{2}$/);

    const member = await screen.findByRole('row', { name: /Member 3/ });
    expect(within(member).getByText(/A\$9\.00 of A\$10\.00/)).toBeInTheDocument();
    expect(screen.getByRole('row', { name: /^You 2 Nov Never/ })).toBeInTheDocument();
    expect(await screen.findByLabelText('saw their goals')).toBeInTheDocument();
  });

  it('keeps the view and period in the address', async () => {
    const router = await open();
    await screen.findByText('4 of 4');
    await userEvent.click(screen.getByRole('radio', { name: 'Engagement' }));
    expect(await screen.findByRole('row', { name: /Log 4 1,200/ })).toBeInTheDocument();
    expect(screen.getByRole('row', { name: /Trends .* new/ })).toBeInTheDocument();
    expect(screen.getByRole('row', { name: /Android 4 1,100/ })).toBeInTheDocument();

    await userEvent.click(screen.getByRole('radio', { name: 'This month' }));
    await waitFor(() => expect(router.state.location.search).toContain('period=month'));
    expect(router.state.location.search).toContain('view=engagement');
    const firstOfMonth = server.to('GET /api/v1/admin/engagement').at(-1)?.query.get('from');
    expect(firstOfMonth).toMatch(/-01$/);
  });

  it('groups AI use by one dimension and splits it by another', async () => {
    await open('/admin?view=ai&then=agent');
    expect(await screen.findByRole('row', { name: /^assistant 10/ })).toBeInTheDocument();
    expect(server.to('GET /api/v1/admin/ai')[0]?.query.get('then')).toBe('agent');
    expect(screen.getAllByText('5.4M').length).toBeGreaterThan(0);

    await userEvent.click(
      within(screen.getByRole('radiogroup', { name: 'Group by' })).getByRole('radio', { name: 'Model' }),
    );
    await waitFor(() => expect(server.to('GET /api/v1/admin/ai').at(-1)?.query.get('by')).toBe('model'));
    await userEvent.click(
      within(screen.getByRole('radiogroup', { name: 'Then by' })).getByRole('radio', { name: 'None' }),
    );
    await waitFor(() => expect(server.to('GET /api/v1/admin/ai').at(-1)?.query.get('then')).toBeNull());
  });

  it("shows calls on people's own AI apart from the costs", async () => {
    await open('/admin?view=ai');
    expect(await screen.findByRole('row', { name: 'Made-up AI 1 42 90K 7K' })).toBeInTheDocument();
    expect(screen.getByText(/their provider bills them/)).toBeInTheDocument();
  });

  it('shows notes with the problems before them, then problems by kind', async () => {
    const crash = {
      key: 'member-3',
      label: 'Member 3',
      day: '2026-12-02',
      kind: 'crash',
      client: 'android',
      build: '0.1.0+7 abc1234',
      screen: '/log',
      detail: 'StateError: Bad state',
      stack: 'package:app/log.dart:12:3',
      count: 4,
      firstAt: '2026-12-02T09:00:00Z',
      lastAt: '2026-12-02T09:05:00Z',
    };
    const retry = { ...crash, kind: 'log_retry', detail: 'POST /api/v1/me/log · 503', stack: '', count: 2 };
    await open('/admin?view=problems', true, {
      'GET /api/v1/admin/problems': () => ({
        from: '2026-11-05',
        to: '2026-12-02',
        notes: [
          {
            key: 'member-3',
            label: 'Member 3',
            at: '2026-12-02T09:06:00Z',
            client: 'android',
            build: '0.1.0+7 abc1234',
            screen: '/log',
            words: 'Logging froze',
            problems: [crash],
          },
        ],
        problems: [crash, retry],
      }),
    });
    expect(await screen.findByText('Logging froze')).toBeInTheDocument();
    expect(screen.getByText(/Crash on \/log: StateError: Bad state \(4 times\)/)).toBeInTheDocument();
    expect(screen.getByText('2 problems, seen 6 times in this period')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Show' }));
    expect(screen.getByText('package:app/log.dart:12:3')).toBeInTheDocument();

    await userEvent.click(
      within(screen.getByRole('radiogroup', { name: 'Kind' })).getByRole('radio', { name: 'Logging' }),
    );
    expect(screen.getByText('1 problem, seen 2 times in this period')).toBeInTheDocument();
    expect(screen.getByText('Log retried')).toBeInTheDocument();
  });

  it('shows the first-run funnel without a period', async () => {
    await open('/admin?view=firstrun', true, {
      'GET /api/v1/admin/first-run': () => ({
        from: '2026-09-04',
        to: '2026-12-02',
        people: 2,
        steps: [
          { key: 'consent', label: 'Agreed to the terms', reached: 2, of: 2, medianMinutes: 1 },
          { key: 'device', label: 'Connected a device', reached: 1, of: 2, medianMinutes: 125 },
        ],
        rows: [
          {
            key: 'member-2',
            label: 'Member 2',
            joinedOn: '2026-12-01',
            beforeRecording: false,
            consentMinutes: 1,
            deviceMinutes: 125,
            returnedDays: 1,
          },
        ],
      }),
    });
    expect(await screen.findByText('Connected a device')).toBeInTheDocument();
    expect(screen.getByText(/1 of 2 · 50\.0%/)).toBeInTheDocument();
    expect(screen.getByRole('row', { name: /Member 2 1 Dec 1 min 2 h 5 min/ })).toBeInTheDocument();
    expect(screen.queryByRole('radiogroup', { name: 'Period' })).not.toBeInTheDocument();
  });

  it('shows the People view on its own', async () => {
    await open('/admin?view=people');
    expect(await screen.findByRole('row', { name: /Member 3.*Made-up AI/ })).toBeInTheDocument();
    expect(screen.queryByRole('radiogroup', { name: 'Period' })).not.toBeInTheDocument();
  });
});

describe('admin formats', () => {
  it('works out the preset periods', () => {
    const wed = new Date(2026, 11, 2, 15);
    expect(periodOf('week', wed)).toEqual({ from: '2026-11-30', to: '2026-12-02' });
    expect(periodOf('4weeks', wed)).toEqual({ from: '2026-11-05', to: '2026-12-02' });
    expect(periodOf('month', wed)).toEqual({ from: '2026-12-01', to: '2026-12-02' });
    expect(periodOf('lastmonth', wed)).toEqual({ from: '2026-11-01', to: '2026-11-30' });
  });

  it('writes money, tokens, shares and latency', () => {
    expect(aud(1.5)).toBe('A$1.50');
    expect(aud(0.027)).toBe('A$0.027');
    expect(aud(null)).toBe('–');
    expect(tokens(666_000)).toBe('666K');
    expect(share(1, 4)).toBe('25.0%');
    expect(share(1, 0)).toBe('–');
    expect(minutesText(4)).toBe('4 min');
    expect(minutesText(125)).toBe('2 h 5 min');
    expect(minutesText(3 * 1440)).toBe('3 d');
    expect(minutesText(null)).toBe('–');
    expect(latency(400)).toBe('400 ms');
    expect(latency(7800)).toBe('7.8 s');
    expect(sinceText('2026-12-01', new Date(2026, 11, 2))).toBe('Yesterday');
    expect(sinceText('2026-11-28', new Date(2026, 11, 2))).toBe('4 days ago');
    expect(sinceText('2026-12-02', new Date(2026, 11, 2))).toBe('Today');
  });

  it('lists the demo profiles and saves one as a new profile', async () => {
    const demo = {
      id: 'p1',
      name: 'Made-up person',
      summary: 'Wears a watch',
      builtIn: true,
      opened: true,
      fedUntil: '2026-12-02T09:00:00Z',
      fedBy: 'Made-up person',
      createdAt: '2026-12-01T00:00:00Z',
    };
    await open('/admin?view=demo', true, {
      'GET /api/v1/admin/demo-profiles': () => ({ enabled: true, profiles: [demo] }),
      'POST /api/v1/admin/demo-profiles/:id/copy': () => ({ ...demo, id: 'p2', builtIn: false }),
    });

    expect(await screen.findByText('Made-up person')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Save as a new profile' }));
    await userEvent.click(screen.getByRole('button', { name: 'Save as new' }));

    await waitFor(() => expect(server.to('POST /api/v1/admin/demo-profiles/p1/copy')).toHaveLength(1));
    expect(server.to('POST /api/v1/admin/demo-profiles/p1/copy')[0]?.body).toMatchObject({
      name: 'Made-up person, saved',
    });
  });

  it('requires the latest phone build from App versions', async () => {
    const android = {
      platform: 'android',
      latest: { build: 29412345, version: '0.1.0', commit: 'abc1234', builtAt: '2026-12-05T11:00:00Z' },
      floorBuild: 0,
      setBuild: null,
      setAt: null,
      minimumBuild: null,
    };
    await open('/admin?view=versions', true, {
      'GET /api/v1/admin/app-versions': () => ({ apps: [android] }),
      'PUT /api/v1/admin/app-versions/:platform': () => ({
        apps: [{ ...android, setBuild: 29412345, minimumBuild: 29412345 }],
      }),
    });

    expect(await screen.findByText('Phone app (Android)')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Require the latest' }));
    await userEvent.click(screen.getByRole('button', { name: 'Require it', hidden: true }));

    await waitFor(() => expect(server.to('PUT /api/v1/admin/app-versions/android')).toHaveLength(1));
    expect(server.to('PUT /api/v1/admin/app-versions/android')[0]?.body).toEqual({ minimumBuild: 29412345 });
    expect(await screen.findByRole('button', { name: 'Don’t require one' })).toBeEnabled();
  });

  it('quotes CSV cells that need it', () => {
    expect(
      tableText(
        [
          ['a', 'b,c'],
          [1, 'say "hi"'],
        ],
        ',',
      ),
    ).toBe('a,"b,c"\n1,"say ""hi"""');
    expect(tableText([['a', 'b,c']], '\t')).toBe('a\tb,c');
  });
});
