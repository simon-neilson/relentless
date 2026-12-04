// An entry's class and kind (NFR-UX-09, DESIGN.md §1 Entry classes): the phone's entry_class.dart,
// so Today, the Log and the day views agree on the web too.

import type { LucideIcon } from 'lucide-react';
import {
  Activity,
  Apple,
  CupSoda,
  Dumbbell,
  Footprints,
  Gauge,
  HeartPulse,
  Ruler,
  Scale,
  StickyNote,
  Utensils,
  Wine,
} from 'lucide-react';
import type { Entry } from '../../api/types';
import { readingIn } from '../settings/bodyUnits';
import type { WeightUnit } from '../train/units';
import { oneDp, whole } from '../../lib/format';

export type EntryClass = 'in' | 'out' | 'estimated' | 'other';

export const CLASS_LABEL: Record<EntryClass, string> = {
  in: 'Calories in',
  out: 'Calories out',
  estimated: 'Estimated',
  other: 'Other',
};

export interface EntryKind {
  name: string;
  icon: LucideIcon;
}

const KINDS = {
  meal: { name: 'food', icon: Utensils },
  snack: { name: 'snack', icon: Apple },
  drink: { name: 'drink', icon: CupSoda },
  alcohol: { name: 'alcohol', icon: Wine },
  workout: { name: 'workout', icon: Dumbbell },
  cardio: { name: 'cardio', icon: HeartPulse },
  steps: { name: 'steps', icon: Footprints },
  activity: { name: 'activity', icon: Activity },
  weight: { name: 'weight', icon: Scale },
  waist: { name: 'waist', icon: Ruler },
  measurement: { name: 'measurement', icon: Gauge },
  note: { name: 'note', icon: StickyNote },
} satisfies Record<string, EntryKind>;

/** Workout activity types, as the server's stats.workout-activity-types less the cardio ones. */
const WORKOUT_TYPES = new Set([
  'gym',
  'workout',
  'strength',
  'strength_training',
  'weights',
  'weightlifting',
  'hiit',
  'high_intensity_interval_training',
  'class',
  'sport',
  'crossfit',
  'calisthenics',
  'pilates',
  'yoga',
  'boxing',
  'martial_arts',
]);

const CARDIO_TYPES = new Set([
  'run',
  'running',
  'running_treadmill',
  'jog',
  'jogging',
  'cycle',
  'cycling',
  'biking',
  'biking_stationary',
  'ride',
  'swim',
  'swimming',
  'swimming_pool',
  'swimming_open_water',
  'rowing',
  'rowing_machine',
  'walk',
  'walking',
  'hike',
  'hiking',
  'elliptical',
  'stair_climbing',
  'stair_climbing_machine',
  'skiing',
  'skating',
  'dancing',
  'cardio',
]);

const key = (value: string | null | undefined) => (value ?? '').toLowerCase().replace(/[^a-z0-9]+/g, '_');

/** Reconstructed rather than logged: back-fills, gap estimates and anything marked so. */
export function isEstimated(entry: Entry): boolean {
  return entry.provenance === 'RECONSTRUCTED' || entry.source === 'BACKFILL' || entry.source === 'ESTIMATE';
}

export function classOf(entry: Entry): EntryClass {
  if (isEstimated(entry)) return 'estimated';
  return energyClassOf(entry);
}

/** The class it would have if it weren't estimated. */
export function energyClassOf(entry: Entry): EntryClass {
  return entry.kind === 'FOOD' ? 'in' : entry.kind === 'ACTIVITY' ? 'out' : 'other';
}

export function kindOf(entry: Entry): EntryKind {
  switch (entry.kind) {
    case 'FOOD': {
      const food = entry.food;
      if ((food?.alcoholStd ?? 0) > 0) return KINDS.alcohol;
      if (food?.mealSlot === 'DRINK') return KINDS.drink;
      if (food?.mealSlot === 'SNACK') return KINDS.snack;
      return KINDS.meal;
    }
    case 'ACTIVITY': {
      const activity = entry.activity;
      const type = key(activity?.type);
      if (WORKOUT_TYPES.has(type)) return KINDS.workout;
      if (CARDIO_TYPES.has(type)) return KINDS.cardio;
      if (type === 'steps' || (activity?.steps != null && activity.durationMin == null)) return KINDS.steps;
      return KINDS.activity;
    }
    case 'MEASUREMENT': {
      const measurement = entry.measurement;
      const type = key(measurement?.typeKey);
      if (type === 'weight' || type.startsWith('weight_')) return KINDS.weight;
      if (type === 'waist' || type.startsWith('waist_')) return KINDS.waist;
      if (measurement?.value == null && measurement?.text) return KINDS.note;
      return KINDS.measurement;
    }
    default:
      return KINDS.note;
  }
}

/**
 * The figure on an entry's row: kcal in, kcal out (or steps), or the measurement, a weight in the
 * body-weight unit [body] (FR-MEAS-02).
 */
export function entryAmount(entry: Entry, body: WeightUnit = 'KG'): string {
  switch (entry.kind) {
    case 'FOOD':
      return `${whole(entry.food?.kcal)} kcal`;
    case 'ACTIVITY': {
      const activity = entry.activity;
      if (activity?.activeKcal != null) return `−${whole(activity.activeKcal)} kcal`;
      return activity?.steps != null ? `${whole(activity.steps)} steps` : '';
    }
    case 'MEASUREMENT': {
      const m = entry.measurement;
      if (m?.valueKind === 'TEXT') return '';
      if (m?.valueKind === 'PAIR') return `${oneDp(m.value)}/${oneDp(m.value2)} ${m.unit ?? ''}`.trim();
      const reading = m ? readingIn(m, body) : null;
      return `${oneDp(reading?.value)} ${reading?.unit ?? ''}`.trim();
    }
    default:
      return '';
  }
}

export const SOURCE_LABEL: Record<string, string> = {
  CHAT: 'from Log',
  PHOTO: 'from a photo',
  FORM: 'entered by hand',
  IMPORT: 'imported',
  BACKFILL: 'filled in later',
  ESTIMATE: 'estimated for a gap',
  HEALTH_CONNECT: 'from your phone or watch',
  WORKOUT: 'from a gym session',
};

export const MEAL_SLOT: Record<string, string> = {
  BREAKFAST: 'breakfast',
  LUNCH: 'lunch',
  DINNER: 'dinner',
  SNACK: 'snack',
  DRINK: 'drink',
};
