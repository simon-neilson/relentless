// Every metric Trends can chart, grouped as on the phone (FR-TRD-02, FR-TRD-09), with each
// measurement type in use under Body.

import type { components } from '../../api/schema';

type MeasurementType = components['schemas']['MeasurementTypeView'];

export type MetricGroup = 'Body' | 'Activity' | 'Food and drink' | 'Energy' | 'Sleep' | 'Heart';

export interface Metric {
  metric: string;
  label: string;
  group: MetricGroup;
}

const FIXED: Metric[] = [
  { metric: 'activity.steps', label: 'Steps', group: 'Activity' },
  { metric: 'activity.activeKcal', label: 'Active burn', group: 'Activity' },
  { metric: 'workouts.count', label: 'Workouts', group: 'Activity' },
  { metric: 'activity.activeMinutes', label: 'Active minutes', group: 'Activity' },
  { metric: 'activity.activeHours', label: 'Active hours', group: 'Activity' },
  { metric: 'activity.longestStillHours', label: 'Longest without moving', group: 'Activity' },
  { metric: 'runs.count', label: 'Runs', group: 'Activity' },
  { metric: 'runs.distanceKm', label: 'Run distance', group: 'Activity' },
  { metric: 'runs.minutes', label: 'Running time', group: 'Activity' },
  { metric: 'runs.longestKm', label: 'Longest run', group: 'Activity' },
  { metric: 'runs.paceMinPerKm', label: 'Running pace', group: 'Activity' },
  { metric: 'sport.minutes', label: 'Sport', group: 'Activity' },
  { metric: 'meals.count', label: 'Meals', group: 'Food and drink' },
  { metric: 'intake.kcal', label: 'Energy in', group: 'Food and drink' },
  { metric: 'intake.protein', label: 'Protein', group: 'Food and drink' },
  { metric: 'intake.carbs', label: 'Carbs', group: 'Food and drink' },
  { metric: 'intake.fat', label: 'Fat', group: 'Food and drink' },
  { metric: 'intake.fibre', label: 'Fibre', group: 'Food and drink' },
  { metric: 'intake.sugar', label: 'Sugar', group: 'Food and drink' },
  { metric: 'alcohol.stdDrinks', label: 'Alcohol', group: 'Food and drink' },
  { metric: 'bmr.estimate', label: 'Resting burn', group: 'Energy' },
  { metric: 'energy.out', label: 'Energy out', group: 'Energy' },
  { metric: 'energy.balance', label: 'Energy balance', group: 'Energy' },
  { metric: 'sleep.duration', label: 'Sleep', group: 'Sleep' },
  { metric: 'sleep.inBed', label: 'Time in bed', group: 'Sleep' },
  { metric: 'sleep.deep', label: 'Deep sleep', group: 'Sleep' },
  { metric: 'sleep.light', label: 'Light sleep', group: 'Sleep' },
  { metric: 'sleep.rem', label: 'REM sleep', group: 'Sleep' },
  { metric: 'sleep.awake', label: 'Awake', group: 'Sleep' },
  { metric: 'heart.resting', label: 'Resting heart rate', group: 'Heart' },
  { metric: 'heart.avg', label: 'Average heart rate', group: 'Heart' },
  { metric: 'heart.min', label: 'Lowest heart rate', group: 'Heart' },
  { metric: 'heart.max', label: 'Highest heart rate', group: 'Heart' },
];

export const GROUPS: MetricGroup[] = ['Body', 'Activity', 'Food and drink', 'Energy', 'Sleep', 'Heart'];

export function catalog(types: readonly MeasurementType[] = []): Metric[] {
  const body: Metric[] = [
    { metric: 'measurement.weight', label: 'Weight', group: 'Body' },
    { metric: 'measurement.waist', label: 'Waist', group: 'Body' },
  ];
  for (const type of types) {
    if (!type.key || type.archivedAt || type.valueKind === 'TEXT') continue;
    if (type.key === 'weight' || type.key === 'waist') continue;
    body.push({ metric: `measurement.${type.key}`, label: type.label ?? type.key, group: 'Body' });
  }
  return [...body, ...FIXED];
}

export function labelOf(metric: string, all: readonly Metric[]): string {
  return (
    all.find((m) => m.metric === metric)?.label ?? metric.replace(/^measurement\./, '').replace(/[._]/g, ' ')
  );
}

/** The most metrics on the chart at once (WEB.md §4). */
export const MAX_METRICS = 4;

/** Each slot's colour and dash, so a metric reads the same in the chart, its axis and its chip. */
export const SLOTS = [
  { colour: 'var(--color-chart-weight)', dash: '' },
  { colour: 'var(--color-chart-deficit)', dash: '7 4' },
  { colour: 'var(--color-chart-waist)', dash: '2 4' },
  { colour: 'var(--color-chart-bmr)', dash: '10 4 2 4' },
] as const;

/**
 * Resting burn: a rate for the day, not a tally of it, so its figure reads "kcal a day"; and its
 * working leads with its own answer, which says where the figure comes from (FR-TRD-06).
 */
export const RESTING_BURN = 'bmr.estimate';

/** The figure whose working explains a metric's value on a day, when there is one. */
export function workingFigure(metric: string): string | null {
  if (metric === 'measurement.weight') return 'weight.trend';
  if (metric.startsWith('measurement.')) return `${metric}.trend`;
  switch (metric) {
    case 'intake.kcal':
      return 'energy.intake';
    case 'activity.activeKcal':
      return 'energy.active';
    case 'energy.balance':
      return 'energy.balance';
    case 'bmr.estimate':
      return 'bmr.estimate';
    default:
      return null;
  }
}
