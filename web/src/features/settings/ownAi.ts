import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';

type Schemas = components['schemas'];
export type OwnAiStatus = Schemas['OwnAiStatus'];
export type OwnAiProvider = Schemas['OwnAiProvider'];
export type OwnAiConnection = Schemas['OwnAiConnection'];
export type OwnAiConnectRequest = Schemas['OwnAiConnectRequest'];
export type OwnAiModels = Schemas['OwnAiModels'];
export type OwnAiModelAbilities = Schemas['OwnAiModelAbilities'];

const ownAiKey = ['own-ai'] as const;

/** Your own AI (SPEC §4.24): whether it can be connected here, the providers and the connection. */
export function useOwnAi() {
  return useQuery({
    queryKey: ownAiKey,
    queryFn: async () => data(await api.GET('/api/v1/ai/own')),
    staleTime: 60_000,
  });
}

/** Checks the models, then saves the connection (FR-OWN-03). Nothing is saved if the check fails. */
export function useConnectOwnAi() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (body: OwnAiConnectRequest) => data(await api.PUT('/api/v1/ai/own', { body })),
    onSuccess: () => client.invalidateQueries({ queryKey: ownAiKey }),
  });
}

/**
 * Stops an attempt to connect while its check runs, so it never saves (FR-OWN-03). 'saved' when the
 * check had already passed and saved the connection first.
 */
export function useCancelOwnAiAttempt() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (attemptId: string): Promise<'cancelled' | 'saved'> => {
      const result = await api.POST('/api/v1/ai/own/attempts/{attemptId}/cancel', {
        params: { path: { attemptId } },
      });
      if (result.response.status === 409) return 'saved';
      if (!result.response.ok) throw new Error(`The server answered ${result.response.status}`);
      return 'cancelled';
    },
    onSettled: () => client.invalidateQueries({ queryKey: ownAiKey }),
  });
}

export function useRecheckOwnAi() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async () => data(await api.POST('/api/v1/ai/own/check')),
    onSuccess: () => client.invalidateQueries({ queryKey: ownAiKey }),
  });
}

/** Erases the key at once and withdraws the consent (FR-OWN-06, FR-OWN-08). */
export function useDisconnectOwnAi() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async () => {
      const result = await api.DELETE('/api/v1/ai/own');
      if (!result.response.ok) throw new Error(`The server answered ${result.response.status}`);
    },
    onSuccess: () => client.invalidateQueries({ queryKey: ownAiKey }),
  });
}

/** The provider's model list for a key, for the pickers (FR-OWN-02). */
export async function listModels(
  provider: string,
  baseUrl: string | null,
  apiKey: string | null,
): Promise<string[]> {
  const list = data(await api.POST('/api/v1/ai/own/models', { body: { provider, baseUrl, apiKey } }));
  return list.models ?? [];
}

export const TIERS = ['quick', 'everyday', 'strongest'] as const;
export type Tier = (typeof TIERS)[number];

export const TIER_NAMES: Record<Tier, { name: string; use: string }> = {
  quick: { name: 'Quick', use: 'Reading what you type or say in Log' },
  everyday: { name: 'Everyday', use: 'Photos, interviews and imports' },
  strongest: {
    name: 'Strongest',
    use: 'Briefings, reviews, Ask, nutrition, and anything the others can’t finish',
  },
};

/** What a group of features needs from a model (FR-OWN-04). */
export type Need = 'nothingSpecial' | 'tools' | 'images' | 'documents';
export type Where = 'yours' | 'partly' | 'relentless' | 'off';

export const FEATURE_GROUPS: { need: Need; features: string }[] = [
  { need: 'tools', features: 'Chat, Ask, interviews and block drafts' },
  { need: 'images', features: 'Meal photos and body photos' },
  { need: 'documents', features: 'Reading PDFs you upload' },
  { need: 'nothingSpecial', features: 'Everything else' },
];

/**
 * Where features with this need run (FR-OWN-04), as the server decides each request by its tier's
 * model: on the person's AI when every tier's model showed it can, partly when some did, and
 * otherwise as they chose.
 */
export function whereItRuns(need: Need, connection: OwnAiConnection, readsDocuments: boolean): Where {
  const fallback: Where = connection.whenUnable === 'OFF' ? 'off' : 'relentless';
  const checks = connection.checks;
  if (!checks) return fallback;
  const can = (a: OwnAiModelAbilities | undefined) =>
    !!a?.answers &&
    (need === 'nothingSpecial' ||
      (need === 'tools' && !!a.tools) ||
      (need === 'images' && !!a.images) ||
      (need === 'documents' && readsDocuments));
  const met = TIERS.map((tier) => can(checks[tier]));
  if (met.every(Boolean)) return 'yours';
  if (met.some(Boolean)) return 'partly';
  return fallback;
}

export function whereWords(where: Where, provider: string): string {
  switch (where) {
    case 'yours':
      return `On ${provider}`;
    case 'partly':
      return `Partly on ${provider}: a model that can’t, hands these on`;
    case 'relentless':
      return 'On Relentless’s AI';
    case 'off':
      return 'Turned off';
  }
}

/** Why the last call failed, in words (FR-OWN-05). */
export function failureWords(reason: OwnAiConnection['lastFailure']): string {
  switch (reason) {
    case 'KEY_REFUSED':
      return 'the key was refused';
    case 'NOT_ALLOWED':
      return 'the key isn’t allowed to use that model, or has no credit';
    case 'UNKNOWN_MODEL':
      return 'the model isn’t offered';
    case 'RATE_LIMITED':
      return 'too many requests';
    case 'TIMEOUT':
      return 'it didn’t answer in time';
    case 'BAD_ADDRESS':
      return 'the address can’t be used';
    case 'UNAVAILABLE':
      return 'it couldn’t be reached';
    default:
      return 'it answered with an error';
  }
}
