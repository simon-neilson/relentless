import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, data } from '../../api/client';

export const briefingKey = ['briefing', 'today'] as const;

/** Today's briefing as it stands: ready, being written, failed or not yet asked for. */
export function useTodaysBriefing() {
  return useQuery({
    queryKey: briefingKey,
    queryFn: async () => data(await api.GET('/api/v1/briefings/today')),
  });
}

export function useRefreshBriefing() {
  const client = useQueryClient();
  return () => client.invalidateQueries({ queryKey: briefingKey });
}

export const coachKeys = {
  reviews: ['coach', 'reviews'] as const,
  questions: ['coach', 'questions'] as const,
  output: (kind: OutputKind, id: string) => ['coach', kind, id] as const,
  proposals: ['coach', 'proposals'] as const,
};

/** Where a coach output is read: reviews (weekly and session) or answers to questions. */
export type OutputKind = 'reviews' | 'questions';

/** Weekly and session reviews, newest first. */
export function useReviews() {
  return useQuery({
    queryKey: coachKeys.reviews,
    queryFn: async () =>
      data(await api.GET('/api/v1/reviews', { params: { query: { limit: 30 } } })).outputs ?? [],
  });
}

/** Your questions and the coach's answers, newest first. */
export function useQuestions() {
  return useQuery({
    queryKey: coachKeys.questions,
    queryFn: async () =>
      data(await api.GET('/api/v1/coach/questions', { params: { query: { limit: 30 } } })).outputs ?? [],
  });
}

/** One review or answer. While it's being written it's looked at again every few seconds. */
export function useOutput(kind: OutputKind, id: string) {
  return useQuery({
    queryKey: coachKeys.output(kind, id),
    queryFn: async () =>
      kind === 'reviews'
        ? data(await api.GET('/api/v1/reviews/{id}', { params: { path: { id } } }))
        : data(await api.GET('/api/v1/coach/questions/{id}', { params: { path: { id } } })),
    refetchInterval: (query) => (query.state.data?.status === 'GENERATING' ? 4000 : false),
  });
}

/** Changes the coach has suggested to what it knows about you (FR-CTX-08), waiting for a decision. */
export function useProposals() {
  return useQuery({
    queryKey: coachKeys.proposals,
    queryFn: async () =>
      data(await api.GET('/api/v1/context/proposals', { params: { query: { status: 'PENDING' } } }))
        .proposals ?? [],
  });
}
