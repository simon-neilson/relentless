import { useQuery } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { SyncStatus, TodayLayout, TypeStatus } from '../../api/types';
import { goalsIn, tilesIn, useBodyUnit } from '../settings/bodyUnits';

/** The phone's default card order and tiles (TodayLayouts.DEFAULT_ORDER, defaultTodayMetrics). */
export const DEFAULT_CARDS = [
  'recap',
  'budget',
  'coach',
  'energy',
  'macros',
  'metrics',
  'session',
  'timeline',
];

/** Your week's card (FR-COACH-11): first when a layout doesn't name it yet, as the server does. */
export const RECAP_CARD = 'recap';
export const DEFAULT_METRICS = [
  'measurement.weight',
  'measurement.waist',
  'activity.steps',
  'sleep.duration',
  'heart.resting',
];

/**
 * Today's food cards. The server shows them only while food is part of how the person uses the
 * app, unless they've set them themselves (FR-TRD-12).
 */
export const FOOD_CARDS = ['budget', 'energy', 'macros'];

/**
 * The standard cards that show, in your order; ones not saved yet show in their default place.
 * Until the layout loads, the food cards wait for it, since most people don't log food.
 */
export function shownCards(layout: TodayLayout | undefined): string[] {
  const cards = layout?.cards ?? [];
  const named = new Set(cards.map((card) => card.key));
  return [
    ...(named.has(RECAP_CARD) ? [] : [RECAP_CARD]),
    ...cards
      .filter((card) => card.key && DEFAULT_CARDS.includes(card.key) && card.shown !== false)
      .map((c) => c.key!),
    ...DEFAULT_CARDS.filter(
      (key) => key !== RECAP_CARD && !named.has(key) && (layout || !FOOD_CARDS.includes(key)),
    ),
  ];
}

export function todayMetrics(layout: TodayLayout | undefined): string[] {
  return layout?.metrics ?? DEFAULT_METRICS;
}

export function useTodayLayout() {
  return useQuery({
    queryKey: ['today', 'layout'],
    queryFn: async () => data(await api.GET('/api/v1/today/layout')),
    staleTime: 5 * 60_000,
  });
}

export const dayKeys = {
  stats: (date: string) => ['day', date, 'stats'] as const,
  entries: (date: string) => ['day', date, 'entries'] as const,
  goals: (date: string) => ['day', date, 'goals'] as const,
  tiles: (date: string, metrics: string[]) => ['day', date, 'tiles', metrics.join(',')] as const,
};

export function useDayStats(date: string) {
  return useQuery({
    queryKey: dayKeys.stats(date),
    queryFn: async () => data(await api.GET('/api/v1/stats/days/{date}', { params: { path: { date } } })),
    placeholderData: (previous) => previous,
  });
}

export function useDayEntries(date: string) {
  return useQuery({
    queryKey: dayKeys.entries(date),
    queryFn: async () => data(await api.GET('/api/v1/days/{date}', { params: { path: { date } } })),
  });
}

export function useGoals(date: string) {
  const body = useBodyUnit();
  return useQuery({
    queryKey: dayKeys.goals(date),
    queryFn: async () => data(await api.GET('/api/v1/goals', { params: { query: { date } } })),
    // Goals in kg show in the body-weight unit (FR-MEAS-02).
    select: (goals) => goalsIn(goals, body),
  });
}

export function useTiles(date: string, metrics: string[]) {
  const body = useBodyUnit();
  return useQuery({
    queryKey: dayKeys.tiles(date, metrics),
    queryFn: async () =>
      data(
        await api.GET('/api/v1/stats/days/{date}/tiles', {
          params: { path: { date }, query: { metrics } },
          querySerializer: { array: { style: 'form', explode: false } },
        }),
      ),
    select: (tiles) => tilesIn(tiles, body),
    enabled: metrics.length > 0,
  });
}

/**
 * The phone sync type a tile's figure comes from (SPEC §4.14): sleep and heart rate are only ever
 * synced from the phone's health app, so an empty tile can say why from where syncing stands.
 */
export function syncTypeOf(metric: string | undefined): string | null {
  if (!metric) return null;
  if (metric.startsWith('sleep.')) return 'sleep';
  if (metric === 'heart.resting') return 'restingHeartRate';
  if (metric.startsWith('heart.')) return 'heartRate';
  return null;
}

/** Where phone syncing stands, for the tiles that come only from it. */
export function useSyncStatus(enabled: boolean) {
  return useQuery({
    queryKey: ['sync', 'status'],
    queryFn: async () => data(await api.GET('/api/v1/sync/status')),
    staleTime: 5 * 60_000,
    enabled,
  });
}

/**
 * Why a tile synced from the phone has no figure, in a few words, or null when syncing is fine and
 * there's just none for the day yet.
 */
export function emptyTileReason(type: string | null, status: SyncStatus | undefined): string | null {
  if (!type || !status) return null;
  const app = status.hub === 'APPLE_HEALTH' ? 'Apple Health' : 'Health Connect';
  if (!status.lastSyncedAt) return 'Your phone hasn’t synced yet';
  const found: TypeStatus | undefined = status.types?.find((t) => t.key === type);
  if (!found) return null;
  switch (found.health) {
    case 'OFF':
      return 'Off in the phone app’s sync settings';
    case 'WAITING':
    case 'NO_DATA':
      return `None in ${app} on your phone yet`;
    case 'ERROR':
      return `Your phone couldn’t read it from ${app}`;
    case 'STALE':
      return found.lastArrivedAt ? `Last from your phone ${shortDay(found.lastArrivedAt)}` : null;
    default:
      return null;
  }
}

function shortDay(instant: string): string {
  return new Date(instant).toLocaleDateString('en-AU', { day: 'numeric', month: 'short' });
}
