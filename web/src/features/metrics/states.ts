import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';

type Schemas = components['schemas'];
export type MetricStateView = Schemas['MetricStateView'];
export type MetricStates = Schemas['MetricStates'];

/**
 * Where each metric comes from, and whether it's arriving (SPEC §4.28). The server works out each
 * metric's state once; every page reads it from here.
 */
export const metricStateKeys = {
  all: ['metric-states'] as const,
  of: (metrics: string[]) => ['metric-states', 'of', metrics.join(',')] as const,
  key: ['metric-states', 'key'] as const,
};

/** The states of [metrics], by metric, and the hub the phone reads. */
export function useMetricStates(metrics: string[]) {
  return useQuery({
    queryKey: metricStateKeys.of(metrics),
    queryFn: async () =>
      data(
        await api.GET('/api/v1/metrics/states', {
          params: { query: { metrics } },
          querySerializer: { array: { style: 'form', explode: false } },
        }),
      ),
    select: (states) => ({ hub: hubName(states), byMetric: byMetric(states) }),
    enabled: metrics.length > 0,
    staleTime: 5 * 60_000,
  });
}

/** The person's key metrics and what's coming in (FR-MET-05). */
export function useKeyMetrics() {
  return useQuery({
    queryKey: metricStateKeys.key,
    queryFn: async () => data(await api.GET('/api/v1/metrics/key')),
    staleTime: 5 * 60_000,
  });
}

export function byMetric(states: MetricStates | undefined): Record<string, MetricStateView> {
  const out: Record<string, MetricStateView> = {};
  for (const s of states?.states ?? []) if (s.metric) out[s.metric] = s;
  return out;
}

/** Ignore a late metric until it comes back (FR-MET-04). */
export function useIgnoreMetric() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (metric: string) =>
      data(await api.POST('/api/v1/metrics/ignored', { body: { metric } })),
    onSuccess: () => client.invalidateQueries({ queryKey: metricStateKeys.all }),
  });
}

/** Stop ignoring a metric. */
export function useStopIgnoringMetric() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (metric: string) =>
      data(await api.DELETE('/api/v1/metrics/ignored/{metric}', { params: { path: { metric } } })),
    onSuccess: () => client.invalidateQueries({ queryKey: metricStateKeys.all }),
  });
}

/** Mark a key metric I don't track this, or put it back (FR-MET-05). */
export function useNotTracked() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async ({ metric, notTracked }: { metric: string; notTracked: boolean }) =>
      data(
        await api.PUT('/api/v1/metrics/{metric}/not-tracked', {
          params: { path: { metric } },
          body: { notTracked },
        }),
      ),
    onSuccess: () => client.invalidateQueries({ queryKey: metricStateKeys.all }),
  });
}

/** Coming in or Late: shown and used. No source and Ignored are hidden (FR-MET-03). */
export function isShown(view: MetricStateView | undefined): boolean {
  return !view || view.state === 'COMING_IN' || view.state === 'LATE';
}

/** A figure outside the metric's plausible range (FR-MET-06), in the metric's own unit. */
export function looksWrong(view: MetricStateView | undefined, value: number | null | undefined): boolean {
  if (!view || value == null) return false;
  return (
    (view.plausibleMin != null && value < view.plausibleMin) ||
    (view.plausibleMax != null && value > view.plausibleMax)
  );
}

export function hubName(states: { hub?: string | null } | undefined): string {
  return states?.hub === 'APPLE_HEALTH' ? 'Apple Health' : 'Health Connect';
}

const dayMonth = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });

function day(iso: string | null | undefined): string {
  return iso ? dayMonth.format(new Date(`${iso}T00:00:00`)) : '';
}

/** A sync type's key as words: restingHeartRate is "Resting heart rate". */
export function typeName(key: string): string {
  const words = key.replace(/([A-Z])/g, ' $1').toLowerCase();
  return words.charAt(0).toUpperCase() + words.slice(1);
}

export function typeNames(view: MetricStateView): string {
  return [...new Set((view.types ?? []).map((t) => typeName(t.key ?? '')).filter(Boolean))].join(', ');
}

/** Device model codes by family, as the phone shows them; anything else as the hub named it. */
const DEVICE_FAMILIES: [string, string][] = [
  ['SM-R8', 'Galaxy Watch'],
  ['SM-R9', 'Galaxy Watch'],
  ['SM-L', 'Galaxy Watch'],
  ['SM-Q5', 'Galaxy Ring'],
  ['SM-S', 'Galaxy phone'],
  ['SM-G', 'Galaxy phone'],
  ['SM-N', 'Galaxy phone'],
  ['SM-A', 'Galaxy phone'],
  ['SM-F', 'Galaxy phone'],
];

function deviceName(model: string): string {
  const m = model.trim().toUpperCase();
  return DEVICE_FAMILIES.find(([prefix]) => m.startsWith(prefix))?.[1] ?? model.trim();
}

function who(view: MetricStateView): string | null {
  if (view.lastDevice?.trim()) return deviceName(view.lastDevice);
  if (view.lastApp?.trim()) return view.lastApp.trim();
  return null;
}

/**
 * Where a metric's figures come from, in a line (Simon, 5 Dec 2026): the device or app that sent the
 * newest, the hub, your own logging, or the figures it's worked out from.
 */
export function sourceLine(view: MetricStateView, hub: string, labels: Record<string, string> = {}): string {
  const from = view.from ?? [];
  if (from.length > 0) return `Worked out from ${from.map((m) => labels[m] ?? m).join(', ')}`;
  const sender = who(view);
  const devices = (view.types ?? []).length > 0;
  const logged = view.logged ?? false;
  if (devices && sender) return `From ${sender} through ${hub}${logged ? ', or logged by you' : ''}`;
  if (devices) return `From ${hub}${logged ? ', or logged by you' : ''}`;
  if (logged) return 'Logged by you';
  return 'Recorded in Relentless';
}

/** The one line that says what's wrong with a Late metric (FR-MET-04). */
export function lateLine(view: MetricStateView, hub: string): string {
  const name = view.label ?? view.metric ?? '';
  const last = day(view.lastOn);
  const sender = who(view);
  switch (view.cause) {
    case 'PHONE_NOT_SYNCED':
      return `${name} hasn’t come in because your phone hasn’t synced lately. Open Relentless on it with a connection to catch up.`;
    case 'READ_FAILED':
      return `${hub} wouldn’t give us ${name} the last time your phone asked.`;
    case 'NOT_ALLOWED':
      return `${hub} no longer lets Relentless read ${name}. Allow it on your phone.`;
    case 'NOT_LOGGED':
      return `You haven’t logged ${name} since ${last}.`;
    default:
      return sender
        ? `Nothing new for ${name} since ${last}. It last came from ${sender}.`
        : `Nothing new for ${name} since ${last}.`;
  }
}

/** Why a metric with no source isn't coming in, and how it would (FR-MET-03, FR-MET-05). */
export function noSourceLine(view: MetricStateView, hub: string): string {
  const types = typeNames(view);
  const logged = view.logged ?? false;
  switch (view.cause) {
    case 'IGNORED':
      return 'Ignored until it comes back';
    case 'SWITCHED_OFF':
      return `Turned off. Turn on ${types} in the phone app to bring it in.`;
    case 'NOT_ALLOWED':
      return `Allow ${types} in ${hub} on your phone to bring it in.`;
    case 'GONE':
      return `Nothing since ${day(view.lastOn)}`;
    case 'INPUTS':
      return 'Needs figures that aren’t coming in yet';
    case 'NOT_IN_USE':
      return 'Starts once you use it';
    default:
      if (types && logged)
        return `Nothing yet. A watch, scales or app needs to share it with ${hub}, or you can log it.`;
      if (types) return `Nothing yet. A watch, ring or app that records it needs to share it with ${hub}.`;
      return view.about ?? 'Nothing yet. Log it to start.';
  }
}

/** How many key metrics have arrived, of those the person tracks (FR-MET-05). */
export function keyCount(states: MetricStates | undefined): { arrived: number; total: number } {
  let arrived = 0;
  let total = 0;
  for (const s of states?.states ?? []) {
    if (s.notTracked) continue;
    total++;
    if (isShown(s)) arrived++;
  }
  return { arrived, total };
}
