import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ApiError, api, data } from '../../api/client';
import type { components } from '../../api/schema';

type Schemas = components['schemas'];
export type CalendarFeed = Schemas['CalendarFeedView'];
export type ComingUpItem = Schemas['ComingUpItemView'];
export type AddCalendarFeed = Schemas['AddCalendarFeedRequest'];

const feedsKey = ['calendar-feeds'] as const;
const comingUpKey = ['coming-up'] as const;

/** Your calendar feeds (SPEC FR-SRC-08). The link is never sent back, only its site. */
export function useCalendarFeeds() {
  return useQuery({
    queryKey: feedsKey,
    queryFn: async () => data(await api.GET('/api/v1/calendar-feeds')),
  });
}

/** The next week's dates from your calendars. A feed not read for a while is read first. */
export function useComingUp() {
  return useQuery({
    queryKey: comingUpKey,
    queryFn: async () => data(await api.GET('/api/v1/coming-up', { params: { query: { days: 7 } } })),
    staleTime: 5 * 60_000,
  });
}

function useRefresh() {
  const client = useQueryClient();
  return () => {
    void client.invalidateQueries({ queryKey: feedsKey });
    void client.invalidateQueries({ queryKey: comingUpKey });
  };
}

/** Reads the calendar, and adds it only once it reads. */
export function useAddCalendarFeed() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async (body: AddCalendarFeed) => data(await api.POST('/api/v1/calendar-feeds', { body })),
    onSuccess: refresh,
  });
}

export function useReadCalendarFeed() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async (id: string) =>
      data(await api.POST('/api/v1/calendar-feeds/{id}/read', { params: { path: { id } } })),
    onSuccess: refresh,
  });
}

/** Forgets the link and everything the calendar brought in. */
export function useRemoveCalendarFeed() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async (id: string) =>
      data(await api.DELETE('/api/v1/calendar-feeds/{id}', { params: { path: { id } } })),
    onSuccess: refresh,
  });
}

export function useHideComingUp() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async (id: string) => {
      const result = await api.PUT('/api/v1/coming-up/{id}/hidden', {
        params: { path: { id } },
        body: { hidden: true },
      });
      if (!result.response.ok) throw new ApiError(result.response.status, result.error);
    },
    onSuccess: refresh,
  });
}

/** Words typed with commas between them. */
export function words(text: string): string[] {
  return text
    .split(',')
    .map((w) => w.trim())
    .filter(Boolean);
}

/** Why a calendar couldn't be read, in the server's words when it gave them. */
export function calendarProblem(error: unknown): string {
  if (error instanceof ApiError) {
    const detail = (error.body as { detail?: unknown } | undefined)?.detail;
    if (typeof detail === 'string') return detail;
  }
  return 'That didn’t work. Try again.';
}

const FAILURES: Record<string, string> = {
  NOT_FOUND: 'There’s no calendar at that link any more. Copy it again from where you got it.',
  UNREACHABLE: 'Its site couldn’t be reached last time. It will try again.',
  TIMEOUT: 'Its site couldn’t be reached last time. It will try again.',
  NOT_A_CALENDAR: 'That link isn’t a calendar any more.',
  TOO_BIG: 'That calendar is too big to read.',
};

/** One line on where a feed stands. */
export function feedStatus(feed: CalendarFeed): string {
  if (feed.status === 'FAILING') {
    return (
      FAILURES[feed.lastError ?? ''] ??
      'Its site wouldn’t share it last time. Copy the link again from where you got it.'
    );
  }
  const count = feed.itemCount ?? 0;
  return `${feed.host} · ${count === 0 ? 'nothing' : count === 1 ? '1 item' : `${count} items`} coming up`;
}
