import { useQuery } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import { addDays, isoDate, today } from '../../lib/dates';

export const trainKeys = {
  next: ['train', 'next'] as const,
  blocks: ['train', 'blocks'] as const,
  grid: (blockId: string | null) => ['train', 'grid', blockId] as const,
  workouts: (from: string, to: string) => ['train', 'workouts', from, to] as const,
  workout: (id: string) => ['train', 'workout', id] as const,
  sessions: (blockId: string | null) => ['train', 'report', 'sessions', blockId] as const,
  muscles: (by: MuscleBy, weeks: number) => ['train', 'report', 'muscles', by, weeks] as const,
  exercise: (id: string) => ['train', 'report', 'exercise', id] as const,
};

export type MuscleBy = 'muscle' | 'group';

/** The session to do next, or one under way, or that the block is done (FR-TRN-10). */
export function useNextSession() {
  return useQuery({
    queryKey: trainKeys.next,
    queryFn: async () => data(await api.GET('/api/v1/training/next')),
  });
}

export function useBlocks() {
  return useQuery({
    queryKey: trainKeys.blocks,
    queryFn: async () => data(await api.GET('/api/v1/blocks')),
  });
}

/** The block given, else the active one, else the latest (FR-TRN-16). A 404 means no block yet. */
export function useBlockGrid(blockId: string | null) {
  return useQuery({
    queryKey: trainKeys.grid(blockId),
    queryFn: async () =>
      data(
        await api.GET('/api/v1/training/block-grid', {
          params: { query: blockId ? { blockId } : {} },
        }),
      ),
    placeholderData: (previous) => previous,
  });
}

/** Sessions over the last [weeks] weeks, newest first. */
export function useWorkouts(weeks: number) {
  const to = isoDate(today());
  const from = isoDate(addDays(today(), -7 * weeks + 1));
  return useQuery({
    queryKey: trainKeys.workouts(from, to),
    queryFn: async () => data(await api.GET('/api/v1/workouts', { params: { query: { from, to } } })),
  });
}

export function useWorkout(id: string) {
  return useQuery({
    queryKey: trainKeys.workout(id),
    queryFn: async () => data(await api.GET('/api/v1/workouts/{id}', { params: { path: { id } } })),
  });
}

export function useSessionReport(blockId: string | null) {
  return useQuery({
    queryKey: trainKeys.sessions(blockId),
    queryFn: async () =>
      data(
        await api.GET('/api/v1/training/reports/sessions', {
          params: { query: blockId ? { blockId } : {} },
        }),
      ),
    placeholderData: (previous) => previous,
  });
}

export function useMuscleReport(by: MuscleBy, weeks: number) {
  return useQuery({
    queryKey: trainKeys.muscles(by, weeks),
    queryFn: async () =>
      data(await api.GET('/api/v1/training/reports/muscles', { params: { query: { by, weeks } } })),
    placeholderData: (previous) => previous,
  });
}

export function useExerciseReport(exerciseId: string) {
  return useQuery({
    queryKey: trainKeys.exercise(exerciseId),
    queryFn: async () =>
      data(
        await api.GET('/api/v1/training/reports/exercises/{exerciseId}', {
          params: { path: { exerciseId } },
        }),
      ),
  });
}
