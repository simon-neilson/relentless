import { useQuery } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';

type Schemas = components['schemas'];
export type Section = Schemas['Section'];
export type SectionVersion = Schemas['SectionVersion'];
export type SectionCoverage = Schemas['SectionCoverage'];
export type UpdateSectionRequest = Schemas['UpdateSectionRequest'];

export const contextKeys = {
  sections: ['context', 'sections'] as const,
  coverage: ['context', 'coverage'] as const,
  versions: (id: string) => ['context', 'versions', id] as const,
};

export function useSections() {
  return useQuery({
    queryKey: contextKeys.sections,
    queryFn: async () => data(await api.GET('/api/v1/context/sections')),
  });
}

export function useCoverage() {
  return useQuery({
    queryKey: contextKeys.coverage,
    queryFn: async () => data(await api.GET('/api/v1/context/coverage')),
  });
}

export function useVersions(id: string) {
  return useQuery({
    queryKey: contextKeys.versions(id),
    queryFn: async () =>
      data(await api.GET('/api/v1/context/sections/{id}/versions', { params: { path: { id } } })),
  });
}

/** How a section's status reads, as on the phone: a draft with no text hasn't been started. */
export function statusOf(section: Pick<Section, 'status' | 'bodyMd'>): {
  label: string;
  tone: 'good' | 'muted' | 'warn';
} {
  if (section.status === 'ACTIVE') return { label: 'In use', tone: 'good' };
  if (section.status === 'ARCHIVED') return { label: 'Archived', tone: 'muted' };
  if (!section.bodyMd?.trim()) return { label: 'Not started', tone: 'muted' };
  return { label: 'Not in use', tone: 'warn' };
}

export const CHANGED_BY: Record<string, string> = {
  USER: 'You',
  COACH_APPROVED: 'Your coach, approved by you',
  INTERVIEW: 'From your interview',
};

/** Sections whose title or text has every word searched for. */
export function searchSections(sections: Section[], query: string): Section[] {
  const words = query.trim().toLowerCase().split(/\s+/).filter(Boolean);
  if (!words.length) return sections;
  return sections.filter((s) => {
    const text = `${s.title ?? ''}\n${s.bodyMd ?? ''}`.toLowerCase();
    return words.every((w) => text.includes(w));
  });
}
