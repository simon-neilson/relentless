// Days as the API names them (yyyy-MM-dd, in the browser's own time zone) and as people read them.

/** The browser's local date as the API writes it. */
export function isoDate(day: Date): string {
  const month = String(day.getMonth() + 1).padStart(2, '0');
  const date = String(day.getDate()).padStart(2, '0');
  return `${day.getFullYear()}-${month}-${date}`;
}

/** A yyyy-MM-dd date as local midnight, or null when it isn't one. */
export function parseIsoDate(text: string | null | undefined): Date | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(text ?? '');
  if (!match) return null;
  const day = new Date(Number(match[1]), Number(match[2]) - 1, Number(match[3]));
  return isoDate(day) === text ? day : null;
}

export function addDays(day: Date, days: number): Date {
  return new Date(day.getFullYear(), day.getMonth(), day.getDate() + days);
}

export function today(now: Date = new Date()): Date {
  return new Date(now.getFullYear(), now.getMonth(), now.getDate());
}

const dayTitle = new Intl.DateTimeFormat('en-AU', {
  weekday: 'short',
  day: 'numeric',
  month: 'short',
});

/** "Wed 2 Dec". */
export function formatDay(day: Date): string {
  return dayTitle.format(day).replace(',', '');
}

/** "14:05" or "14:05:00" from the API as "2:05 pm". */
export function formatTime(time: string | null | undefined): string {
  const match = /^(\d{2}):(\d{2})/.exec(time ?? '');
  if (!match) return '';
  const hours = Number(match[1]);
  const suffix = hours < 12 ? 'am' : 'pm';
  const twelve = hours % 12 === 0 ? 12 : hours % 12;
  return `${twelve}:${match[2]} ${suffix}`;
}

/** An instant as "2:05 pm" in the browser's time. */
export function formatClock(instant: string | null | undefined): string {
  if (!instant) return '';
  const at = new Date(instant);
  if (Number.isNaN(at.getTime())) return '';
  return formatTime(`${String(at.getHours()).padStart(2, '0')}:${String(at.getMinutes()).padStart(2, '0')}`);
}

/** How far through the day `now` is, from 0 at midnight to 1 at the next (for the resting burn). */
export function dayShareAt(day: Date, now: Date): number {
  const start = day.getTime();
  const end = addDays(day, 1).getTime();
  if (now.getTime() <= start) return 0;
  if (now.getTime() >= end) return 1;
  return (now.getTime() - start) / (end - start);
}
