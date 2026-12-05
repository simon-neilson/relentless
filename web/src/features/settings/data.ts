import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, ApiError, data } from '../../api/client';
import type { components } from '../../api/schema';

type Schemas = components['schemas'];
export type Profile = Schemas['ProfileResponse'];
export type ProfileChanges = Schemas['UpdateProfileRequest'];
export type Setting = Schemas['SettingValue'];
export type SignedInDevice = Schemas['SignedInDevice'];

export const settingsKeys = {
  me: ['me'] as const,
  settings: ['settings'] as const,
  devices: ['signed-in-devices'] as const,
};

export function useProfile() {
  return useQuery({
    queryKey: settingsKeys.me,
    queryFn: async () => data(await api.GET('/api/v1/me')),
    staleTime: 5 * 60_000,
  });
}

export function useSettings() {
  return useQuery({
    queryKey: settingsKeys.settings,
    queryFn: async () => data(await api.GET('/api/v1/settings')),
    staleTime: 5 * 60_000,
  });
}

export function useDevices() {
  return useQuery({
    queryKey: settingsKeys.devices,
    queryFn: async () => data(await api.GET('/api/v1/me/sessions')),
  });
}

/** Saves only what changed on the profile. */
export function useSaveProfile() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (changes: ProfileChanges) => data(await api.PATCH('/api/v1/me', { body: changes })),
    onSuccess: (profile) => {
      client.setQueryData(settingsKeys.me, profile);
      // The day, the week and every figure can move with the time zone, units or week start.
      void client.invalidateQueries({ predicate: (q) => q.queryKey[0] !== 'me' });
    },
  });
}

/** Changes one setting, or resets it to its default with null. */
export function useSaveSetting() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async ({ key, value }: { key: string; value: unknown }) =>
      data(await api.PATCH('/api/v1/settings', { body: { [key]: value } as Record<string, never> })),
    onSuccess: (settings) => {
      client.setQueryData(settingsKeys.settings, settings);
      // Engine settings change figures everywhere.
      void client.invalidateQueries({
        predicate: (q) => !['me', 'settings', 'signed-in-devices'].includes(String(q.queryKey[0])),
      });
    },
  });
}

/** Signs out the given sessions, one after another. */
export function useSignOutDevices() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (ids: string[]) => {
      for (const id of ids) {
        const result = await api.DELETE('/api/v1/me/sessions/{id}', { params: { path: { id } } });
        // Already signed out elsewhere is as good as done.
        if (!result.response.ok && result.response.status !== 404) {
          throw new ApiError(result.response.status, result.error);
        }
      }
    },
    onSettled: () => client.invalidateQueries({ queryKey: settingsKeys.devices }),
  });
}

/** Saves the export the server builds as a file, without keeping it anywhere (FR-DATA-01, FR-WEB-11). */
export async function downloadExport(now: Date = new Date()): Promise<void> {
  const bundle = data(await api.POST('/api/v1/me/export'));
  const blob = new Blob([JSON.stringify(bundle, null, 2)], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  try {
    const link = document.createElement('a');
    link.href = url;
    link.download = `relentless-export-${now.toISOString().slice(0, 10)}.json`;
    link.click();
  } finally {
    URL.revokeObjectURL(url);
  }
}

/** A setting's value in effect, by key. */
export function settingValue<T>(settings: Setting[] | undefined, key: string, fallback: T): T {
  const found = settings?.find((s) => s.key === key);
  return found?.value == null ? fallback : (found.value as T);
}

/** Settings whose key or description has every word searched for. */
export function searchSettings(settings: Setting[], query: string): Setting[] {
  const words = query.trim().toLowerCase().split(/\s+/).filter(Boolean);
  if (!words.length) return settings;
  return settings.filter((s) => {
    const text = `${s.key ?? ''} ${s.description ?? ''}`.toLowerCase();
    return words.every((w) => text.includes(w));
  });
}

/** The part of a key before its first dot, which groups the full list: "day", "trend", "ai". */
export function groupOf(key: string): string {
  const dot = key.indexOf('.');
  return dot < 0 ? key : key.slice(0, dot);
}

/** Checks a typed number against the setting's kind and range; returns the problem, or null. */
export function numberProblem(setting: Setting, raw: string): string | null {
  if (raw.trim() === '') return setting.nullable ? null : 'Enter a number.';
  const value = Number(raw);
  if (!Number.isFinite(value)) return 'Enter a number.';
  if (setting.type === 'INTEGER' && !Number.isInteger(value)) return 'Enter a whole number.';
  if (setting.min != null && value < setting.min) return `At least ${setting.min}.`;
  if (setting.max != null && value > setting.max) return `At most ${setting.max}.`;
  return null;
}

/** A step of a ramp setting: a share of a weight, 0 for the empty bar, and its reps. */
export type RampStep = { percent: number; reps: number };

/** A list setting as text: "25, 20, 15" for numbers, "bar × 10, 50% × 5" for steps. */
export function listText(setting: Setting, value: unknown): string {
  if (!Array.isArray(value)) return '';
  if (setting.type === 'STEPS') {
    return (value as RampStep[])
      .map((s) => `${s.percent === 0 ? 'bar' : `${s.percent}%`} × ${s.reps}`)
      .join(', ');
  }
  return value.map(String).join(', ');
}

/**
 * Reads a list setting typed as text, as {@link listText} writes it: the list, or the problem with
 * it. Each number is checked against the setting's range.
 */
export function parseList(
  setting: Setting,
  raw: string,
): { value: number[] | RampStep[] } | { problem: string } {
  const parts = raw
    .split(',')
    .map((p) => p.trim())
    .filter((p) => p !== '');
  const inRange = (n: number) =>
    Number.isFinite(n) &&
    (setting.min == null || n >= setting.min) &&
    (setting.max == null || n <= setting.max);
  if (parts.length > 20) return { problem: 'At most 20.' };
  if (setting.type === 'STEPS') {
    const steps: RampStep[] = [];
    for (const part of parts) {
      const match = /^(bar|\d+(?:\.\d+)?\s*%)\s*[×x*]\s*(\d+)$/i.exec(part);
      const [, share = '', count = ''] = match ?? [];
      if (!match) return { problem: 'Write each as 50% × 5, or bar × 10.' };
      const percent = /^bar$/i.test(share) ? 0 : Number(share.replace('%', ''));
      const reps = Number(count);
      if (!inRange(percent))
        return { problem: `Each share from ${setting.min ?? 0}% to ${setting.max ?? 100}%.` };
      if (reps < 1 || reps > 100) return { problem: 'Reps from 1 to 100.' };
      steps.push({ percent, reps });
    }
    return { value: steps };
  }
  const numbers = parts.map(Number);
  if (numbers.some((n) => !inRange(n))) {
    return { problem: `Numbers from ${setting.min ?? 0} to ${setting.max ?? '∞'}.` };
  }
  return { value: numbers };
}

const relative = new Intl.RelativeTimeFormat('en-AU', { numeric: 'auto' });
const shortDate = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short' });

/** "just now", "5 minutes ago", "3 hours ago", "yesterday", "4 days ago", then a date. */
export function ago(at: Date, now: Date = new Date()): string {
  const minutes = Math.round((now.getTime() - at.getTime()) / 60_000);
  if (minutes < 1) return 'just now';
  if (minutes < 60) return relative.format(-minutes, 'minute');
  const hours = Math.round(minutes / 60);
  if (hours < 24) return relative.format(-hours, 'hour');
  const days = Math.round(hours / 24);
  if (days < 14) return relative.format(-days, 'day');
  return `on ${shortDate.format(at)}`;
}

/** "Signed in 2 Dec · used 5 minutes ago" (WEB.md §7). */
export function deviceLine(device: SignedInDevice, now: Date = new Date()): string {
  const signedIn = device.signedInAt ? `Signed in ${shortDate.format(new Date(device.signedInAt))}` : '';
  const used = device.lastUsedAt ? `used ${ago(new Date(device.lastUsedAt), now)}` : '';
  return [signedIn, used].filter(Boolean).join(' · ');
}
