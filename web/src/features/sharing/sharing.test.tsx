import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import { codeLink, lastSessionWords, sortPeople, weekWords, type PersonSummary } from './data';
import { SharingCard } from './SharingCard';
import PersonPage from './PersonPage';
import { PanelProvider } from '../../shell/panel';

// Sharing with a manager on the web (SPEC §4.26). Made-up people and codes.

function person(name: string, day: string | null, ended = false): PersonSummary {
  return {
    shareId: name,
    name,
    since: '2026-11-01T00:00:00Z',
    shares: ['Workout'],
    privateAccount: false,
    endedAt: ended ? '2026-12-01T00:00:00Z' : null,
    lastViewedAt: null,
    lastSession: day ? { day, name: 'Push', startedAt: null } : null,
    sessionsThisWeek: 1,
    weeklyTarget: null,
    recordsThisWeek: 0,
    newSinceLook: false,
  } as PersonSummary;
}

describe('People in words and order', () => {
  const now = new Date(2026, 11, 10, 12);

  it('speaks kindly of a gap, never of a miss (D56)', () => {
    expect(lastSessionWords('2026-12-10', now)).toBe('Today');
    expect(lastSessionWords('2026-12-09', now)).toBe('Yesterday');
    expect(lastSessionWords('2026-12-01', now)).toBe('Last session 9 days ago');
    expect(lastSessionWords(null, now)).toBe('No sessions yet');
  });

  it('counts the week against a shared goal when there is one', () => {
    expect(weekWords(3, 4)).toBe('3 of 4');
    expect(weekWords(3, null)).toBe('3 this week');
  });

  it('sorts by recent, longest since a session, or name, with ended shares last', () => {
    const people = [
      person('Bo', '2026-12-08'),
      person('Al', '2026-12-01'),
      person('Cy', '2026-12-09', true),
      person('Di', '2026-12-09'),
    ];
    expect(sortPeople(people, 'recent').map((p) => p.name)).toEqual(['Di', 'Bo', 'Al', 'Cy']);
    expect(sortPeople(people, 'longest').map((p) => p.name)).toEqual(['Al', 'Bo', 'Di', 'Cy']);
    expect(sortPeople(people, 'name').map((p) => p.name)).toEqual(['Al', 'Bo', 'Di', 'Cy']);
  });

  it('makes a link that opens Sharing with the code', () => {
    expect(codeLink('7KQ2-M9XD-4TPA', 'https://example.test')).toBe(
      'https://example.test/share/7KQ2-M9XD-4TPA',
    );
  });
});

let server: FakeApi | undefined;

afterEach(() => server?.restore());

async function open(routes: Record<string, Handler>, path = '/you/settings') {
  server = await signedInApi(routes);
  render(
    <QueryClientProvider client={testClient()}>
      <MemoryRouter initialEntries={[path]}>
        <SharingCard />
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return userEvent.setup();
}

const workout = { id: 'c1', key: 'workout', name: 'Workout', icon: 'dumbbell' };
const manager = { displayName: 'Alex Rivera', title: 'Personal trainer' };

describe('Sharing', () => {
  it('is hidden while sharing is switched off', async () => {
    await open({ 'GET /api/v1/me/shares': () => json(404, {}) });
    await expect.poll(() => server!.to('GET /api/v1/me/shares').length).toBe(1);
    expect(screen.queryByText('Sharing')).toBeNull();
  });

  it('asks before sharing, with what is never shared, and shares the chosen areas', async () => {
    const shares: object[] = [];
    const user = await open(
      {
        'GET /api/v1/me/shares': () => ({
          shares,
          categories: [workout],
          available: true,
          unavailableReason: null,
          maxManagers: 5,
        }),
        'POST /api/v1/me/shares/preview': () => ({
          manager,
          categories: [{ ...workout, asked: true }],
          bodyAsked: false,
          askedNotRecorded: [],
          existingShareId: null,
        }),
        'POST /api/v1/me/shares': () => {
          shares.push({
            id: 's1',
            manager,
            categories: [workout],
            body: false,
            since: '2026-12-04T00:00:00Z',
            lastViewedAt: null,
          });
          return shares[0];
        },
      },
      '/you/settings?shareCode=7KQ2-M9XD-4TPA',
    );

    expect(await screen.findByText(/would like to see/)).toBeInTheDocument();
    expect(screen.getByText(/never see your food, sleep, heart/)).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: 'Workout' })).toBeChecked();
    expect(screen.getByRole('checkbox', { name: /Body measurements/ })).not.toBeChecked();
    await user.click(screen.getByRole('button', { name: 'Share' }));

    expect(await screen.findByText('Sees Workout')).toBeInTheDocument();
    expect(screen.getByText(/Hasn’t looked yet/)).toBeInTheDocument();
    expect(server!.to('POST /api/v1/me/shares')[0]!.body).toEqual({
      code: '7KQ2-M9XD-4TPA',
      categoryIds: ['c1'],
      body: false,
    });
  });
});

describe('A person’s page, for their manager', () => {
  it('shows volumes in the unit they lift in, and keeps the manager’s own label', async () => {
    server = await signedInApi({
      'GET /api/v1/people': () => ({
        people: [{ ...person('Riley', '2026-12-01'), shareId: 'p1', label: 'Tuesday 6am' }],
        code: null,
        joined: 1,
      }),
      'GET /api/v1/people/p1/sessions': () => ({
        from: '2026-09-17',
        to: '2026-12-10',
        weightUnit: 'LB',
        sessions: [
          {
            id: 's1',
            day: '2026-12-01',
            name: 'Push',
            type: null,
            startedAt: null,
            endedAt: null,
            weekNo: null,
            volume: 1000,
            previousVolume: null,
            bodyweightLeftOut: false,
          },
        ],
      }),
      'PATCH /api/v1/people/p1': () => json(204, null),
    });
    render(
      <QueryClientProvider client={testClient()}>
        <MemoryRouter initialEntries={['/people/p1/sessions']}>
          <PanelProvider>
            <Routes>
              <Route path="/people/:shareId/:tab" element={<PersonPage />} />
            </Routes>
          </PanelProvider>
        </MemoryRouter>
      </QueryClientProvider>,
    );
    const user = userEvent.setup();

    // 1,000 kg is 2,205 lb (FR-TRN-49).
    expect(await screen.findByText(/1 session · 2,205 lb/)).toBeInTheDocument();
    expect(screen.getByText(/Tuesday 6am/)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Change your label' }));
    const input = screen.getByRole('textbox', { name: 'Your label' });
    await user.clear(input);
    await user.type(input, 'Mornings');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await expect.poll(() => server!.to('PATCH /api/v1/people/p1').length).toBe(1);
    expect(server!.to('PATCH /api/v1/people/p1')[0]!.body).toEqual({ label: 'Mornings' });
  });
});
