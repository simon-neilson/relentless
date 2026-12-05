import { fixture } from '../../test/fixture';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it } from 'vitest';
import type { WeekRecap } from '../../api/types';
import { PanelProvider } from '../../shell/panel';
import { signedInApi, testClient, type FakeApi } from '../../test/fakeApi';
import RecapPage from './RecapPage';
import { RecapTodayCard } from './RecapTodayCard';
import { nextText, verdict } from './data';
import { shareContent, withoutNames } from './share';

// Your week at a desk (FR-WEB-16) against a fake API, with a made-up week.
const week = (values: (number | null)[], met: (boolean | null)[]) =>
  values.map((value, i) => ({ date: `2026-06-${String(8 + i).padStart(2, '0')}`, value, met: met[i] }));

const recap = {
  weekStart: '2026-06-08',
  weekEnd: '2026-06-14',
  ended: true,
  hasStory: true,
  onToday: true,
  goalsTotal: 2,
  goalsOnTrack: 1,
  goals: [
    {
      id: 'g1',
      name: 'Walk more',
      kind: 'MEASURED',
      comparator: 'AT_LEAST',
      target: 8000,
      unit: 'steps',
      cadence: 'DAILY',
      figure: 'DAYS_MET',
      status: 'ON_TRACK',
      daysMet: 6,
      daysJudged: 7,
      value: 9100,
      streak: 4,
      days: week([9400, 8600, 7100, 10200, 8300, 12400, 8900], [true, true, false, true, true, true, true]),
    },
    {
      id: 'g2',
      name: 'Workouts',
      kind: 'MEASURED',
      comparator: 'AT_LEAST',
      target: 3,
      unit: 'sessions',
      cadence: 'WEEKLY',
      figure: 'WEEK_TOTAL',
      status: 'BEHIND',
      daysJudged: 0,
      value: 2,
      streak: 0,
      days: week(Array(7).fill(null), Array(7).fill(null)),
    },
  ],
  moreGoals: 0,
  daysWithData: 7,
  moments: [{ kind: 'STREAK', goalId: 'g1', name: 'Walk more', unit: 'steps', count: 3, cadence: 'DAILY' }],
  figures: [
    {
      metric: 'sleep.duration',
      name: 'Sleep',
      unit: 'h',
      average: 7.4,
      days: 7,
      usual: 7.0,
      change: 0.4,
      against: 'ABOVE',
    },
  ],
  next: {
    kind: 'WEEK_TARGET',
    goalId: 'g2',
    name: 'Workouts',
    amount: 3,
    unit: 'sessions',
    comparator: 'AT_LEAST',
  },
  previousStart: '2026-06-01',
  nextStart: null,
  cardSeconds: 7,
};

let server: FakeApi;
afterEach(() => server.restore());

async function open(element: React.ReactNode, path = '/your-week') {
  server = await signedInApi({
    'GET /api/v1/recap/week': () => recap,
    'GET /api/v1/recap/weeks': () => [
      { weekStart: '2026-06-08', weekEnd: '2026-06-14', daysWithData: 7 },
      { weekStart: '2026-06-01', weekEnd: '2026-06-07', daysWithData: 5 },
    ],
  });
  const router = createMemoryRouter([{ path: '/your-week', element }], { initialEntries: [path] });
  render(
    <QueryClientProvider client={testClient()}>
      <PanelProvider>
        <RouterProvider router={router} />
      </PanelProvider>
    </QueryClientProvider>,
  );
}

describe('Your week on the web', () => {
  it('lays the whole week out at once, with earlier weeks beside it', async () => {
    await open(<RecapPage />);

    expect(await screen.findByText('1 of 2 goals on track')).toBeInTheDocument();
    expect(screen.getByText('6 of 7')).toBeInTheDocument();
    expect(screen.getByText('days at 8,000 steps or more')).toBeInTheDocument();
    expect(screen.getByText('4 days in a row')).toBeInTheDocument();
    expect(screen.getByText('Behind')).toBeInTheDocument();
    expect(screen.getByText('Walk more: 3 days in a row')).toBeInTheDocument();
    expect(screen.getByText('about 0.4 more than usual')).toBeInTheDocument();
    expect(screen.getByText('3 sessions keeps Workouts on pace')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Read your coach’s review' })).toHaveAttribute(
      'href',
      '/coach/weekly',
    );
    expect(screen.getByRole('link', { name: 'The week before' })).toHaveAttribute(
      'href',
      '/your-week?start=2026-06-01',
    );
    const earlier = screen.getByRole('complementary', { name: 'Earlier weeks' });
    expect(await within(earlier).findByText('1–7 Jun')).toBeInTheDocument();
    // Never guilt: no words of failure anywhere.
    expect(document.body.textContent).not.toMatch(/missed|failed/i);
  });

  it('offers last week on Today', async () => {
    await open(<RecapTodayCard />);

    expect(await screen.findByText('1 of 2 goals on track')).toBeInTheDocument();
    expect(screen.getByRole('link')).toHaveAttribute('href', '/your-week?start=2026-06-08');
  });
});

describe('the words', () => {
  it('says a week without goals by what was recorded', () => {
    expect(verdict(fixture({ goalsTotal: 0, daysWithData: 5 }))).toBe('5 days with something recorded');
  });

  it('says what next week needs without blame', () => {
    expect(nextText({ kind: 'NOTHING_JUDGED' })).not.toMatch(/missed|failed|should/i);
    expect(
      nextText({ kind: 'NEXT_MILESTONE', name: 'Weight', amount: 96, unit: 'kg', due: '2027-03-01' }),
    ).toBe('Next for Weight: 96.0 kg by 1 March');
  });
});

describe('sharing a card (FR-COACH-12)', () => {
  it('hides goal and session names by default, naming each by its kind', () => {
    const shared = shareContent(recap as never, { goal: 'g1' });
    expect(shared.label).toBe('Daily goal');
    expect(shared.hero).toBe('6 of 7');
    expect(shared.dates).toBe('8–14 Jun');
    expect(JSON.stringify(shareContent(recap as never, 'week'))).not.toContain('Workouts');
    expect(shareContent(recap as never, { goal: 'g1' }, false).label).toBe('Walk more');

    const anonymous = withoutNames({
      ...(recap as unknown as WeekRecap),
      sessions: fixture({
        count: 2,
        minutes: 90,
        categories: [
          fixture({
            key: 'k',
            name: 'A made-up kind',
            count: 2,
            minutes: 90,
            types: [fixture({ key: 't', name: 'A made-up type' })],
          }),
        ],
      }),
    });
    expect(JSON.stringify(anonymous)).not.toMatch(/made-up|Walk more|Workouts/);
    expect(anonymous.moments?.[0]?.name).toBe('Daily goal');
    expect(anonymous.next?.name).toBe('Weekly goal');
  });

  it('opens a preview with Hide names on', async () => {
    await open(<RecapPage />);
    await screen.findByText('1 of 2 goals on track');
    const user = userEvent.setup();
    await user.click(screen.getAllByRole('button', { name: 'Share this card' })[1]!);
    expect(screen.getByRole('checkbox', { name: /Hide names/, hidden: true })).toBeChecked();
    expect(screen.getByRole('img', { name: /Daily goal\. 6 of 7/, hidden: true })).toBeInTheDocument();
    await user.click(screen.getByRole('checkbox', { name: /Hide names/, hidden: true }));
    expect(screen.getByRole('img', { name: /Walk more\. 6 of 7/, hidden: true })).toBeInTheDocument();
  });
});
