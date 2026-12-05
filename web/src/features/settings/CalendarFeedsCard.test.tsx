import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClientProvider } from '@tanstack/react-query';
import { afterEach, describe, expect, it } from 'vitest';
import { json, signedInApi, testClient, type FakeApi, type Handler } from '../../test/fakeApi';
import { ComingUpCard } from '../today/ComingUpCard';
import { CalendarFeedsCard } from './CalendarFeedsCard';

// Calendar feeds and Coming up on the web (SPEC FR-SRC-08). A made-up calendar.
const feed = {
  id: 'f1',
  name: 'School',
  host: 'example.test',
  categoryId: null,
  leaveOutRepeats: true,
  onlyWords: [],
  leaveOutWords: [],
  status: 'OK',
  lastReadAt: '2026-12-03T05:00:00Z',
  lastError: null,
  itemCount: 2,
};

let server: FakeApi;

afterEach(() => server.restore());

async function open(ui: React.ReactNode, routes: Record<string, Handler>) {
  server = await signedInApi(routes);
  render(<QueryClientProvider client={testClient()}>{ui}</QueryClientProvider>);
  return userEvent.setup();
}

describe('Calendar feeds', () => {
  it('says nothing on a calendar becomes a session, and adds a calendar once it reads', async () => {
    const feeds: object[] = [];
    const user = await open(<CalendarFeedsCard />, {
      'GET /api/v1/calendar-feeds': () => ({ feeds, maxFeeds: 10 }),
      'POST /api/v1/calendar-feeds': () => {
        feeds.push(feed);
        return { feeds, maxFeeds: 10 };
      },
    });

    expect(await screen.findByText(/Nothing on a calendar becomes a session/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Add a calendar' }));
    await user.type(
      screen.getByRole('textbox', { name: /Calendar link/ }),
      'webcal://example.test/made-up.ics',
    );
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'School');
    await user.type(screen.getByRole('textbox', { name: 'Only items with these words' }), 'test, due');
    await user.click(screen.getByRole('button', { name: 'Read and add' }));

    expect(await screen.findByText('example.test · 2 items coming up')).toBeInTheDocument();
    expect(server.to('POST /api/v1/calendar-feeds')[0]!.body).toEqual({
      name: 'School',
      link: 'webcal://example.test/made-up.ics',
      leaveOutRepeats: true,
      onlyWords: ['test', 'due'],
      leaveOutWords: [],
    });
  });

  it('shows why a link could not be read', async () => {
    const user = await open(<CalendarFeedsCard />, {
      'GET /api/v1/calendar-feeds': () => ({ feeds: [], maxFeeds: 10 }),
      'POST /api/v1/calendar-feeds': () => json(422, { detail: 'That link isn’t a calendar.' }),
    });
    await user.click(await screen.findByRole('button', { name: 'Add a calendar' }));
    await user.type(screen.getByRole('textbox', { name: /Calendar link/ }), 'https://example.test/page');
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'School');
    await user.click(screen.getByRole('button', { name: 'Read and add' }));
    expect(await screen.findByText('That link isn’t a calendar.')).toBeInTheDocument();
  });
});

describe('Coming up', () => {
  it('lists what is coming up, and hides an item', async () => {
    let hidden = false;
    const user = await open(<ComingUpCard />, {
      'GET /api/v1/coming-up': () => ({
        items: hidden
          ? []
          : [
              {
                id: 'i1',
                feedId: 'f1',
                feedName: 'School',
                categoryId: null,
                title: 'Maths test',
                day: '2026-12-08',
                at: null,
                hidden: false,
              },
            ],
        hasFeeds: true,
        failingFeeds: 0,
      }),
      'PUT /api/v1/coming-up/i1/hidden': () => {
        hidden = true;
        return json(204);
      },
    });

    expect(await screen.findByText('Maths test')).toBeInTheDocument();
    expect(screen.getByText(/8 Dec · School/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Hide Maths test' }));
    await expect.poll(() => screen.queryByText('Maths test')).toBeNull();
  });
});
