import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';

type Schemas = components['schemas'];
export type Usage = Schemas['UsageResponse'];
export type UsageMonth = Schemas['UsageMonth'];
export type TaskSpend = Schemas['TaskSpend'];
export type CacheSaving = Schemas['CacheSaving'];
export type OwnAiSpend = Schemas['OwnAiSpend'];

/** Every call kept, rather than one month. */
export const ALL_TIME = 'all';

/** A yyyy-MM month in the browser's clock, as the phone does. */
export function monthKey(date: Date): string {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`;
}

export function lastMonthKey(now: Date = new Date()): string {
  return monthKey(new Date(now.getFullYear(), now.getMonth() - 1, 1));
}

/** AI use for a period: a yyyy-MM month, {@link ALL_TIME}, or null for this month (FR-AI-05). */
export function useUsage(period: string | null) {
  return useQuery({
    queryKey: ['usage', period ?? 'this'],
    queryFn: async () =>
      data(
        await api.GET('/api/v1/usage', {
          params: {
            query: period === ALL_TIME ? { allTime: true } : period ? { month: period } : {},
          },
        }),
      ),
    placeholderData: keepPreviousData,
  });
}

/** "12.34", to two places. */
export function aud(value: number | undefined | null): string {
  return (value ?? 0).toFixed(2);
}

/** "1.2k", "3.4M" or the plain count. */
export function tokens(count: number): string {
  if (count >= 1_000_000) return `${(count / 1_000_000).toFixed(1)}M`;
  if (count >= 1_000) return `${(count / 1_000).toFixed(1)}k`;
  return String(count);
}

/** A yyyy-MM month as "November 2026". */
export function monthName(month: string): string {
  const [year, number] = month.split('-').map(Number);
  if (!year || !number) return month;
  return new Date(year, number - 1, 1).toLocaleDateString('en-AU', { month: 'long', year: 'numeric' });
}

/** "3 Dec 2026" from a yyyy-MM-dd date. */
export function dayName(date: string | undefined): string {
  if (!date) return '';
  const [y, m, d] = date.split('-').map(Number);
  if (!y || !m || !d) return date;
  return new Date(y, m - 1, d).toLocaleDateString('en-AU', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  });
}

const TASKS: Record<string, string> = {
  assistant: 'Logging by chat or voice',
  photo: 'Photo logging',
  nutritionist: 'Nutritionist',
  backfill: 'Filling in past days',
  import_map: 'File imports',
  interview: 'Guided interview',
  context_extract: 'Reading your uploads',
  briefing: 'Daily briefing',
  session_review: 'Session reviews',
  session_burn: 'Session burns',
  block_interview: 'Block interviews',
  block_draft: 'Block drafts',
  weekly_review: 'Weekly review',
  ask: 'Your questions',
  working_suggest: 'Suggestions on Show the working',
  working_ask: 'Questions about one figure',
  post_log_feedback: 'Reactions after logs',
};

/** A task's plain name, or the task itself for one added since. */
export function taskName(task: string | undefined): string {
  return TASKS[task ?? ''] ?? task ?? '';
}

/** What a reused estimate saved, by its task. */
export function savingName(task: string | undefined): string {
  if (task === 'nutritionist') return 'Food';
  if (task === 'session_burn') return 'Session burns';
  return taskName(task);
}
