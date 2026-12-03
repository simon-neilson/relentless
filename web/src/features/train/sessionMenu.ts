import { useQuery } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { components } from '../../api/schema';

export type SessionMenuItem = components['schemas']['SessionMenuItem'];
export type SessionCategoryView = components['schemas']['SessionCategoryView'];

/**
 * Your session categories in the menu, in order, each with its main type (FR-TRN-46). Names and
 * icons are your data, never the app's.
 */
export function useSessionMenu() {
  return useQuery({
    queryKey: ['session-menu'],
    queryFn: async () => data(await api.GET('/api/v1/session-categories/menu')),
    staleTime: 5 * 60_000,
  });
}

/** Your session categories with their types. */
export function useSessionCatalog() {
  return useQuery({
    queryKey: ['session-categories'],
    queryFn: async () => data(await api.GET('/api/v1/session-categories')),
    staleTime: 5 * 60_000,
  });
}

/** Where a category's screen is. */
export function categoryPath(key: string | undefined): string {
  return key ? `/train?category=${encodeURIComponent(key)}` : '/train';
}

/**
 * The categories that show in a narrow navigation (the rail and the compact menu), and the rest,
 * which More holds: the phone's rule, up to two each, else the first and More.
 */
export function splitMenu<T>(items: T[]): { shown: T[]; more: T[] } {
  return items.length <= 2 ? { shown: items, more: [] } : { shown: items.slice(0, 1), more: items.slice(1) };
}

/**
 * Whether a category's live types record weight and reps, so blocks, the grid and reports apply.
 * The server sends what a set records in lower case ("weight", "reps"); any case is read the same.
 */
export function usesBlocks(category: SessionCategoryView | undefined): boolean {
  if (!category) return true;
  return (category.types ?? []).some((t) => {
    if (t.archived) return false;
    const records = (t.setRecords ?? []).map((r) => r.toLowerCase());
    return records.includes('weight') && records.includes('reps');
  });
}

export type SessionCategoriesResponse = components['schemas']['SessionCategoriesResponse'];

/**
 * Whether a session of the type [typeId] is weights (FR-TRN-40): its sets record a weight, so it's
 * counted in volume, in kg, against last time. A session with no type, or one whose type isn't
 * known yet, is taken to be one, as every session was before types.
 */
export function recordsWeight(
  catalog: SessionCategoriesResponse | undefined,
  typeId: string | null | undefined,
): boolean {
  if (!typeId || !catalog) return true;
  for (const category of catalog.categories ?? []) {
    const type = (category.types ?? []).find((t) => t.id === typeId);
    // The server names quantities in lower case; case doesn't count.
    if (type) return (type.setRecords ?? []).some((r) => r.toUpperCase() === 'WEIGHT');
  }
  return true;
}
