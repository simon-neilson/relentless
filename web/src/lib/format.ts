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

/** A value in the unit it's measured in: whole numbers for counts and kcal, else one place. */
export function inUnit(value: Num, unit: string | null | undefined): string {
  switch (unit) {
    case 'kcal':
    case 'steps':
    case 'workouts':
    case 'days':
    case 'meals':
    case 'runs':
    case 'min':
    case 'hours':
      return whole(value);
    case 'min/km':
      return pace(value);
    default:
      return oneDp(value);
  }
}
