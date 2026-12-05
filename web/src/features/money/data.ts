import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';
import { MISSING } from '../../lib/format';

type Schemas = components['schemas'];
export type MoneySettings = Schemas['MoneySettingsView'];
export type MoneySummary = Schemas['MoneySummaryResponse'];
export type MoneyAccount = Schemas['MoneyAccountView'];
export type MoneyCategory = Schemas['MoneyCategoryView'];
export type MoneyRecord = Schemas['MoneyTransactionView'];
export type MoneyCategoryFigure = Schemas['MoneyCategoryFigure'];

export const moneyKeys = {
  settings: ['money', 'settings'] as const,
  summary: (day: string) => ['money', 'summary', day] as const,
  accounts: ['money', 'accounts'] as const,
  categories: ['money', 'categories'] as const,
  records: (from: string, to: string) => ['money', 'records', from, to] as const,
};

export function useMoneySettings() {
  return useQuery({
    queryKey: moneyKeys.settings,
    queryFn: async () => data(await api.GET('/api/v1/money/settings')),
  });
}

export function useMoneySummary(day: string, enabled: boolean) {
  return useQuery({
    queryKey: moneyKeys.summary(day),
    queryFn: async () => data(await api.GET('/api/v1/money/summary', { params: { query: { day } } })),
    enabled,
  });
}

export function useMoneyCategories(enabled: boolean) {
  return useQuery({
    queryKey: moneyKeys.categories,
    queryFn: async () => data(await api.GET('/api/v1/money/categories')),
    enabled,
  });
}

export function useMoneyRecords(from: string, to: string, enabled: boolean) {
  return useQuery({
    queryKey: moneyKeys.records(from, to),
    queryFn: async () =>
      data(await api.GET('/api/v1/money/transactions', { params: { query: { from, to } } })),
    enabled,
  });
}

/** Everything Money shows, and the goals that read it, after a change. */
function useRefresh() {
  const client = useQueryClient();
  return () =>
    client.invalidateQueries({
      predicate: (q) =>
        q.queryKey[0] === 'money' ||
        q.queryKey[0] === 'goals' ||
        q.queryKey[0] === 'day' ||
        q.queryKey[0] === 'history',
    });
}

/** Turns Money on, as the phone's Settings switch does (FR-MON-01). */
export function useTurnMoneyOn() {
  const refresh = useRefresh();
  const client = useQueryClient();
  return useMutation({
    mutationFn: async () => data(await api.PUT('/api/v1/money/settings', { body: { enabled: true } })),
    onSuccess: async () => {
      await refresh();
      // Turning it on adds the Money session category (FR-MON-13).
      await client.invalidateQueries({ queryKey: ['session-menu'] });
      await client.invalidateQueries({ queryKey: ['session-categories'] });
    },
  });
}

export type BatchAction = { categoryId: string } | { confirm: true } | { delete: true };

/** Places, confirms or deletes many records as one change Undo takes back (FR-WEB-09). */
export function useMoneyBatch() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async ({ ids, action }: { ids: string[]; action: BatchAction }) =>
      data(await api.POST('/api/v1/money/transactions/batch', { body: { ids, ...action } })),
    onSuccess: refresh,
  });
}

/** Takes a change back whole. */
export function useUndoMoney() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async (changesetId: string) =>
      data(
        await api.POST('/api/v1/changesets/{id}/undo', { params: { path: { id: changesetId } }, body: {} }),
      ),
    onSuccess: refresh,
  });
}

/** A record still to review: no category, or one nobody has confirmed. Transfers aren't spending. */
export function toReview(record: MoneyRecord): boolean {
  return record.categoryConfirmed !== true && record.transfer !== true;
}

/** Cents as the home currency, with a true minus sign: −$12.50. */
export function money(cents: number | null | undefined, currency = 'AUD', whole = false): string {
  if (cents == null) return MISSING;
  const format = new Intl.NumberFormat('en-AU', {
    style: 'currency',
    currency,
    minimumFractionDigits: whole ? 0 : 2,
    maximumFractionDigits: whole ? 0 : 2,
  });
  return format.format(cents / 100).replace('-', '−');
}

/** How far through the money month a day is, from 0 to 1, for the pace on a bar. */
export function monthGone(from: string | undefined, to: string | undefined, day: string): number {
  if (!from || !to) return 1;
  const start = Date.parse(`${from}T00:00:00Z`);
  const end = Date.parse(`${to}T00:00:00Z`);
  const now = Date.parse(`${day}T00:00:00Z`);
  const days = (end - start) / 86_400_000 + 1;
  return Math.min(1, Math.max(0, ((now - start) / 86_400_000 + 1) / days));
}

/** A category's bar: this month against its usual, orange once ahead of the month's pace. */
export function categoryBar(figure: MoneyCategoryFigure, biggest: number, gone: number) {
  const spent = figure.spentCents ?? 0;
  const usual = figure.usualCents ?? null;
  const scale = usual != null && usual > 0 ? Math.max(usual, spent) : Math.max(biggest, 1);
  return { value: scale <= 0 ? 0 : spent / scale, ahead: usual != null && usual > 0 && spent > usual * gone };
}

/** The records as a table, for Copy and Download CSV (FR-WEB-10). */
export function recordsText(
  records: MoneyRecord[],
  accounts: Map<string, string>,
  categories: Map<string, string>,
  separator: '\t' | ',',
): string {
  const cell = (text: string) =>
    separator === ',' && /[",\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text.replace(/[\t\n]/g, ' ');
  const rows = [['Day', 'Account', 'What it was', 'Category', 'Confirmed', 'Amount']];
  for (const r of records) {
    rows.push([
      r.occurredOn ?? '',
      accounts.get(r.accountId ?? '') ?? '',
      r.description ?? '',
      r.transfer ? 'Transfer' : (categories.get(r.categoryId ?? '') ?? ''),
      r.categoryConfirmed ? 'yes' : 'no',
      ((r.amountCents ?? 0) / 100).toFixed(2),
    ]);
  }
  return rows.map((row) => row.map(cell).join(separator)).join('\n');
}

export type MoneyImport = Schemas['MoneyImportView'];
export type MoneyCsvMapping = Schemas['MoneyCsvMapping'];
export type MoneyAccountKind = Schemas['MoneyAccountKindView'];

/** A bank file is at most 5 MB (FR-MON-06). */
export const MAX_FILE_BYTES = 5 * 1024 * 1024;

/** Reads a bank file into a draft. Nothing is saved until the draft is. */
export async function uploadMoneyFile(file: File, accountId: string | null): Promise<MoneyImport> {
  const form = new FormData();
  form.append('file', file, file.name);
  return data(
    await api.POST('/api/v1/money/imports', {
      params: { query: accountId ? { accountId } : {} },
      body: form as unknown as { file: string },
      bodySerializer: (body) => body as unknown as FormData,
    }),
  );
}

/** Chooses a draft's account, or corrects a CSV's mapping; the counts are worked out again. */
export async function patchMoneyFile(
  id: string,
  change: { accountId?: string; mapping?: MoneyCsvMapping },
): Promise<MoneyImport> {
  return data(await api.PATCH('/api/v1/money/imports/{id}', { params: { path: { id } }, body: change }));
}

export function useSaveMoneyFile() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async (id: string) =>
      data(await api.POST('/api/v1/money/imports/{id}/commit', { params: { path: { id } } })),
    onSuccess: refresh,
  });
}

export async function discardMoneyFile(id: string): Promise<void> {
  const result = await api.DELETE('/api/v1/money/imports/{id}', { params: { path: { id } } });
  if (!result.response.ok) throw new Error(`The server answered ${result.response.status}`);
}

export function useAddMoneyAccount() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async (account: { name: string; kind: string; last4?: string }) =>
      data(await api.POST('/api/v1/money/accounts', { body: account })),
    onSuccess: refresh,
  });
}

/** Whether a draft can be saved: an account, a way to read a CSV, and something new in it. */
export function canSave(draft: MoneyImport): boolean {
  return (
    draft.status === 'DRAFT' &&
    draft.accountId != null &&
    (draft.format !== 'CSV' || draft.mapping != null) &&
    (draft.newRecords ?? 0) > 0
  );
}

/** A CSV's column names: its header row, or Column 1, Column 2 … from the sample. */
export function columnNames(draft: MoneyImport): string[] {
  const width = Math.max(draft.headers?.length ?? 0, ...(draft.sample ?? []).map((row) => row.length));
  return Array.from({ length: width }, (_, i) => draft.headers?.[i] || `Column ${i + 1}`);
}

export type MoneyBudget = Schemas['MoneyBudgetView'];
export type MoneyBudgetLimit = Schemas['MoneyBudgetLimitView'];

/** The context section that holds goals, where a new budget's goal goes. */
export const GOALS_SECTION_TYPE = 'goals_phases';

export function useMoneyBudgets(enabled: boolean) {
  return useQuery({
    queryKey: ['money', 'budgets'] as const,
    queryFn: async () => data(await api.GET('/api/v1/money/budgets')),
    enabled,
  });
}

/** Makes a monthly budget, or changes the limits of one (FR-MON-11). */
export function useSaveBudget() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async ({
      budgetId,
      name,
      limits,
    }: {
      budgetId: string | null;
      name: string;
      limits: MoneyBudgetLimit[];
    }) => {
      if (budgetId) {
        return data(
          await api.PUT('/api/v1/money/budgets/{id}/limits', {
            params: { path: { id: budgetId } },
            body: { limits },
          }),
        );
      }
      const sections = data(await api.GET('/api/v1/context/sections')).sections ?? [];
      const goals = sections.find((s) => s.type === GOALS_SECTION_TYPE && s.status !== 'ARCHIVED');
      if (!goals?.id) throw new NoGoalsSection();
      return data(
        await api.POST('/api/v1/money/budgets', {
          body: { sectionId: goals.id, name, cadence: 'MONTHLY', limits },
        }),
      );
    },
    onSuccess: refresh,
  });
}

/** A budget's goal goes too; records stay as they are. */
export function useRemoveBudget() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async (budgetId: string) => {
      const result = await api.DELETE('/api/v1/money/budgets/{id}', { params: { path: { id: budgetId } } });
      if (!result.response.ok) throw new Error(`The server answered ${result.response.status}`);
    },
    onSuccess: refresh,
  });
}

export class NoGoalsSection extends Error {
  constructor() {
    super('No goals section yet');
  }
}

/** Dollars as typed, "45" or "45.50", in cents; null when it isn't an amount above zero. */
export function typedCents(text: string): number | null {
  const clean = text.replace(/[$,\s]/g, '');
  if (!/^\d+(\.\d{1,2})?$/.test(clean)) return null;
  const cents = Math.round(Number(clean) * 100);
  return cents > 0 ? cents : null;
}

/** Cents as someone would type them: 4500 is "45", 4550 is "45.50". */
export function typedAmount(cents: number | undefined): string {
  if (!cents) return '';
  return cents % 100 === 0 ? String(cents / 100) : (cents / 100).toFixed(2);
}
