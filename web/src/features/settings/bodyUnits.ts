// Body figures in the body-weight unit (FR-MEAS-02, D63), as the phone has them. The server works
// them out in kg; where body weight is in lb, a figure in kg shows in lb. A weigh-in typed in lb
// keeps the figure it was typed with. Anything in another unit stays as it is.

import type { components } from '../../api/schema';
import { fromKg, unitOf, type WeightUnit } from '../train/units';
import { useProfile } from './data';

type Schemas = components['schemas'];
type Json = Record<string, unknown>;

/** The body-weight unit from the profile: kg until it says otherwise. */
export function useBodyUnit(): WeightUnit {
  return unitOf(useProfile().data?.bodyWeightUnit);
}

/** [value], given in [unit], as shown where body weight is in [body]. */
export function bodyValue<T extends number | null | undefined>(
  value: T,
  unit: string | null | undefined,
  body: WeightUnit,
): T {
  return (value == null || unit !== 'kg' || body === 'KG' ? value : fromKg(value, body)) as T;
}

/** [unit] as shown where body weight is in [body]: lb for kg. */
export function bodyUnit<T extends string | null | undefined>(unit: T, body: WeightUnit): T {
  return (unit === 'kg' && body === 'LB' ? 'lb' : unit) as T;
}

interface Fields {
  fields?: string[];
  lists?: Record<string, string[]>;
  objects?: Record<string, string[]>;
}

function some(from: Json, keys: string[], body: WeightUnit): Json {
  const out: Json = {};
  for (const [key, value] of Object.entries(from)) {
    out[key] =
      keys.includes(key) && typeof value === 'number'
        ? fromKg(value, body)
        : key === 'unit' && value === 'kg'
          ? 'lb'
          : value;
  }
  return out;
}

/**
 * A response as the API gives it, with the figures it gives in kg converted for [body]: [fields]
 * of the object itself, [lists] by key to the fields of each of their items, and [objects] by key
 * to the fields of that object. Its `unit`, when it has one, reads lb.
 */
export function convertKg<T extends object>(json: T, body: WeightUnit, spec: Fields = {}): T {
  if (body === 'KG') return json;
  const source = json as Json;
  const out = some(source, spec.fields ?? [], body);
  for (const [name, keys] of Object.entries(spec.lists ?? {})) {
    const items = source[name];
    if (Array.isArray(items)) {
      out[name] = items.map((item: unknown) =>
        item && typeof item === 'object' ? some(item as Json, keys, body) : item,
      );
    }
  }
  for (const [name, keys] of Object.entries(spec.objects ?? {})) {
    const item = source[name];
    if (item && typeof item === 'object') out[name] = some(item as Json, keys, body);
  }
  return out as T;
}

/** Items as the API gives them, each with its own `unit`: those in kg get [fields] converted. */
export function itemsIn<T extends { unit?: string | null }>(
  items: T[],
  body: WeightUnit,
  fields: string[],
): T[];
export function itemsIn<T extends { unit?: string | null }>(
  items: T[] | undefined,
  body: WeightUnit,
  fields: string[],
): T[] | undefined;
export function itemsIn<T extends { unit?: string | null }>(
  items: T[] | undefined,
  body: WeightUnit,
  fields: string[],
) {
  return items?.map((item) => (item.unit === 'kg' ? convertKg(item, body, { fields }) : item));
}

export type Goal = Schemas['GoalProgress'];

/** A goal with its figures, milestones and parts in [body]'s unit when the goal is in kg. */
export function goalIn(goal: Goal, body: WeightUnit): Goal;
export function goalIn(goal: Goal | undefined, body: WeightUnit): Goal | undefined;
export function goalIn(goal: Goal | undefined, body: WeightUnit): Goal | undefined {
  if (!goal || body === 'KG' || goal.unit !== 'kg') return goal;
  const out = convertKg(goal, body, {
    fields: ['value', 'start', 'target', 'targetHigh', 'expected', 'neededPerWeek', 'recentChange'],
    lists: { parts: ['value', 'target', 'expected'] },
  });
  if (goal.milestones) {
    out.milestones = convertKg(goal.milestones, body, {
      fields: ['nextNeededPerWeek', 'plannedFrom', 'toGo'],
      lists: { items: ['value'] },
    });
  }
  return out;
}

export function goalsIn(response: Schemas['GoalsResponse'], body: WeightUnit): Schemas['GoalsResponse'] {
  return body === 'KG' ? response : { ...response, goals: response.goals?.map((g) => goalIn(g, body)) };
}

export function goalPageIn(page: Schemas['GoalPage'], body: WeightUnit): Schemas['GoalPage'] {
  if (body === 'KG') return page;
  return {
    ...page,
    goal: goalIn(page.goal, body),
    moving: itemsIn(page.moving, body, ['usual', 'recent']),
  };
}

export function pastGoalsIn(
  response: Schemas['PastGoalsResponse'],
  body: WeightUnit,
): Schemas['PastGoalsResponse'] {
  if (body === 'KG') return response;
  return { ...response, goals: response.goals?.map((p) => ({ ...p, goal: goalIn(p.goal, body) })) };
}

/** A metric's trend in [body]'s unit, when it's in kg. */
export function trendIn(trend: Schemas['TrendResponse'], body: WeightUnit): Schemas['TrendResponse'] {
  if (body === 'KG' || trend.unit !== 'kg') return trend;
  return convertKg(trend, body, {
    fields: ['latest', 'change', 'slopePerWeek', 'lowest', 'highest'],
    lists: { series: ['value', 'trend'] },
  });
}

export function tilesIn(tiles: Schemas['DayTiles'], body: WeightUnit): Schemas['DayTiles'] {
  return body === 'KG'
    ? tiles
    : { ...tiles, tiles: itemsIn(tiles.tiles, body, ['value', 'average7', 'trend']) };
}

export function normalsIn(normals: Schemas['MetricNormals'], body: WeightUnit): Schemas['MetricNormals'] {
  return body === 'KG'
    ? normals
    : {
        ...normals,
        normals: itemsIn(normals.normals, body, ['value', 'low', 'high', 'lowest', 'highest', 'median']),
      };
}

type Reading = Pick<Schemas['MeasurementView'], 'value' | 'unit' | 'entered' | 'enteredUnit'>;

/**
 * A reading's value and unit as shown where body weight is in [body]: a reading in kg shows in lb
 * as typed when it was typed in lb, else converted to 0.1; anything else as it is.
 */
export function readingIn(m: Reading, body: WeightUnit): { value: number | null; unit: string | null } {
  if (m.unit !== 'kg' || body === 'KG') return { value: m.value ?? null, unit: m.unit ?? null };
  if (m.entered != null && m.enteredUnit === 'lb') return { value: m.entered, unit: 'lb' };
  return { value: m.value == null ? null : Math.round(fromKg(m.value, body) * 10) / 10, unit: 'lb' };
}
