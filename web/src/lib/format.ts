// Numbers as the app shows them (DESIGN.md §2): tabular figures, a true minus sign, and an en
// dash for a missing value, never zero (P3). The same rules as the phone's StatsFormat.

export const MISSING = '–';

const wholeFormat = new Intl.NumberFormat('en-AU', { maximumFractionDigits: 0 });
const oneDpFormat = new Intl.NumberFormat('en-AU', {
  minimumFractionDigits: 1,
  maximumFractionDigits: 1,
});

const twoDpFormat = new Intl.NumberFormat('en-AU', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});
const toFourDpFormat = new Intl.NumberFormat('en-AU', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 4,
});
const oneOrTwoDpFormat = new Intl.NumberFormat('en-AU', {
  minimumFractionDigits: 1,
  maximumFractionDigits: 2,
});

const minus = (text: string) => text.replace(/-/g, '−');

type Num = number | null | undefined;

/** To the nearest whole number, a half going away from zero, as the phone and the server round. */
export function nearest(value: number): number {
  return Math.sign(value) * Math.round(Math.abs(value)) || 0;
}

/** 1,954, or −1,052. */
export function whole(value: Num): string {
  return value == null ? MISSING : minus(wholeFormat.format(nearest(value)));
}

/** 100.3 */
export function oneDp(value: Num): string {
  return value == null ? MISSING : minus(oneDpFormat.format(value));
}

/** 1.93 */
export function twoDp(value: Num): string {
  return value == null ? MISSING : minus(twoDpFormat.format(value));
}

/**
 * A number in a table of working: whole when it is one (21, not 21.00), else to two places, and up
 * to four for a share under 1 (0.0394).
 */
export function tidy(value: Num): string {
  if (value == null) return MISSING;
  if (Number.isInteger(value)) return whole(value);
  return Math.abs(value) < 1 ? minus(toFourDpFormat.format(value)) : twoDp(value);
}

/** A weigh-in as it was entered: 89.4, or 8.95 when it has a hundredth. */
export function weighIn(kg: Num): string {
  return kg == null ? MISSING : minus(oneOrTwoDpFormat.format(kg));
}

/** +0.4 or −15.1: a change, with its sign. */
export function change(value: Num, places: 0 | 1 | 2 = 1): string {
  if (value == null) return MISSING;
  const text = places === 0 ? whole(value) : places === 2 ? twoDp(value) : oneDp(value);
  return value > 0 ? `+${text}` : text;
}

/** 7.25 hours as "7 h 15 m". */
export function hoursAndMinutes(hours: number): string {
  const minutes = Math.round(hours * 60);
  return `${Math.floor(minutes / 60)} h ${minutes % 60} m`;
}

/** A running pace in minutes per km as minutes and seconds: 5:42. */
export function pace(minutesPerKm: Num): string {
  if (minutesPerKm == null) return MISSING;
  const seconds = Math.round(minutesPerKm * 60);
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
}

/** Counts said without their unit: "1 to go", not "1 sessions to go". */
const COUNT_UNITS = new Set(['sessions', 'times', 'days', 'workouts']);

/**
 * Units whose figures are whole numbers; every other unit shows one decimal place. The one list for
 * the web: the phone's StatsFormat matches it, and both run testdata/unit_places.json (docs/RULES.md).
 */
const WHOLE_UNITS = new Set([
  'kcal',
  'kcal/day',
  'steps',
  'g',
  'min',
  'bpm',
  'ms',
  'count',
  'records',
  'meals',
  'runs',
  ...COUNT_UNITS,
]);

/** How many decimal places a figure in this unit shows: 0 or 1. */
export function places(unit: string | null | undefined): 0 | 1 {
  return unit != null && WHOLE_UNITS.has(unit) ? 0 : 1;
}

/** Whether the unit is a count, said without its unit. */
export function isCount(unit: string | null | undefined): boolean {
  return unit != null && COUNT_UNITS.has(unit);
}

/** A value in the unit it's measured in, to its places; a pace in min/km as minutes and seconds. */
export function inUnit(value: Num, unit: string | null | undefined): string {
  if (unit === 'min/km') return pace(value);
  return places(unit) === 0 ? whole(value) : oneDp(value);
}
