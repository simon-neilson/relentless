import { useQuery } from '@tanstack/react-query';
import { api, data } from '../../api/client';
import type { RecapGoal, RecapMoment, RecapNext, WeekRecap } from '../../api/types';
import { change, inUnit, MISSING, whole } from '../../lib/format';

// Your week (FR-COACH-11, FR-WEB-16): the week's story, worked out on the server with no AI, and
// its words. The same wording as the phone's lib/features/recap/recap_data.dart and strings file.

/** A week's story: the week holding `start`, or the last one that has ended. */
export function useWeekRecap(start?: string | null) {
  return useQuery({
    queryKey: ['recap', 'week', start ?? 'last'],
    queryFn: async () =>
      data(await api.GET('/api/v1/recap/week', { params: { query: start ? { start } : {} } })),
    staleTime: 5 * 60_000,
  });
}

/** The weeks with a story, newest first. */
export function useRecapWeeks() {
  return useQuery({
    queryKey: ['recap', 'weeks'],
    queryFn: async () => data(await api.GET('/api/v1/recap/weeks')),
    staleTime: 5 * 60_000,
  });
}

/** Whether Today shows the Your week card now (FR-COACH-11). */
export function showsOnToday(recap: WeekRecap | undefined): boolean {
  return Boolean(recap?.onToday && recap.hasStory);
}

// en-GB, so June is Jun as on the phone.
const MONTH = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short' });
const DUE = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'long' });

function parse(text: string | null | undefined): Date | null {
  if (!text) return null;
  const [y, m, d] = text.split('-').map(Number);
  return y && m && d ? new Date(y, m - 1, d) : null;
}

/** A week's dates: "8–14 Jun", or "29 Jun – 5 Jul" across months. */
export function weekDates(start?: string | null, end?: string | null): string {
  const from = parse(start);
  const to = parse(end);
  if (!from || !to) return '';
  return from.getMonth() === to.getMonth()
    ? `${from.getDate()}–${MONTH.format(to)}`
    : `${MONTH.format(from)} – ${MONTH.format(to)}`;
}

/** A due date: "1 March". */
export function dueDate(due?: string | null): string {
  const day = parse(due);
  return day ? DUE.format(day) : '';
}

/** A weekday's first letter. */
export function weekdayLetter(date?: string | null): string {
  const day = parse(date);
  return day ? new Intl.DateTimeFormat('en-AU', { weekday: 'narrow' }).format(day) : '';
}

/** A length of time: "4 h 30 min" or "45 min". */
export function duration(minutes?: number | null): string {
  const total = Math.round(minutes ?? 0);
  return total < 60 ? `${total} min` : `${Math.floor(total / 60)} h ${total % 60} min`;
}

/** A goal's figure: whole for counts, one place for kg and the like. */
export function amount(value: number | null | undefined, unit?: string | null): string {
  if (value == null) return MISSING;
  return ['sessions', 'times', 'days', 'g', 'kcal', 'steps', 'workouts', 'min'].includes(unit ?? '')
    ? whole(value)
    : inUnit(value, unit);
}

function join(...parts: (string | null | undefined)[]): string {
  return parts.filter((p) => p != null && p !== '').join(' ');
}

/** A goal's target in words: "8,000 steps or more". */
export function targetText(
  comparator: string | null | undefined,
  target: number | null | undefined,
  high: number | null | undefined,
  unit: string,
): string {
  const a = amount(target, unit);
  switch (comparator) {
    case 'AT_MOST':
      return join(a, unit, 'or less');
    case 'BETWEEN':
      return join(`${a} to ${amount(high, unit)}`, unit);
    case 'EQUAL':
      return join(a, unit);
    default:
      return join(a, unit, 'or more');
  }
}

export type Tone = 'good' | 'soft' | 'muted';

/** A goal's week as a tone. Never the error colour (FR-COACH-11, "Never guilt"). */
export function tone(status: RecapGoal['status']): Tone {
  if (status === 'DONE' || status === 'ON_TRACK') return 'good';
  if (status === 'BEHIND' || status === 'OFF_TRACK') return 'soft';
  return 'muted';
}

/** A goal's week in a word. */
export function statusWord(status: RecapGoal['status']): string {
  switch (status) {
    case 'DONE':
      return 'Done';
    case 'ON_TRACK':
      return 'On track';
    case 'BEHIND':
    case 'OFF_TRACK':
      return 'Behind';
    case 'TOO_EARLY':
      return 'Too early to say';
    default:
      return 'No data';
  }
}

/** The week's verdict: "4 of 5 goals on track", or the days recorded without goals. */
export function verdict(recap: WeekRecap): string {
  const total = recap.goalsTotal ?? 0;
  if (total === 0) {
    const days = recap.daysWithData ?? 0;
    return `${days === 1 ? '1 day' : `${days} days`} with something recorded`;
  }
  return `${recap.goalsOnTrack ?? 0} of ${total === 1 ? '1 goal' : `${total} goals`} on track`;
}

/** The hero figure and the line under it on a goal's card. */
export function goalFigure(goal: RecapGoal): { hero: string; sub: string; line?: string } {
  const unit = goal.unit ?? '';
  const target = targetText(goal.comparator, goal.target, goal.targetHigh, unit);
  switch (goal.figure) {
    case 'DAYS_MET':
      return { hero: `${goal.daysMet ?? 0} of ${goal.daysJudged ?? 0}`, sub: `days at ${target}` };
    case 'DAYS_TICKED':
      return { hero: `${goal.daysMet ?? 0} of ${goal.daysJudged ?? 0}`, sub: 'days ticked' };
    case 'WEEK_TOTAL':
      return { hero: amount(goal.value, unit), sub: join(unit, `this week, for a goal of ${target}`) };
    case 'MONTH_SO_FAR':
      return {
        hero: amount(goal.value, unit),
        sub: join(unit, `this month so far, for a goal of ${target}`),
      };
    case 'CHANGE_BY_DATE':
    case 'CHANGE_ONGOING': {
      const line = goal.figure === 'CHANGE_BY_DATE' ? lineText(goal) : undefined;
      return {
        hero: goal.change == null ? MISSING : change(goal.change),
        sub: join(unit, 'this week'),
        line,
      };
    }
    default:
      return { hero: MISSING, sub: 'Nothing recorded for this goal this week' };
  }
}

function lineText(goal: RecapGoal): string | undefined {
  const ahead = goal.aheadOfLine;
  if (ahead == null) return undefined;
  const due = dueDate(goal.due);
  if (Math.abs(ahead) < 0.05) return `Right on the line to ${due}`;
  const a = join(amount(Math.abs(ahead), goal.unit), goal.unit);
  return ahead > 0 ? `${a} ahead of the line to ${due}` : `${a} from the line to ${due}`;
}

/** A goal's streak, from 3 of its own periods. */
export function streakText(goal: RecapGoal): string | null {
  const n = goal.streak ?? 0;
  if (n < 3) return null;
  return goal.cadence === 'WEEKLY' ? `${n} weeks in a row` : `${n} days in a row`;
}

/** A moment in a line. */
export function momentText(m: RecapMoment): string {
  const name = m.name ?? '';
  const value = join(amount(m.value, m.unit), m.unit);
  switch (m.kind) {
    case 'GOAL_REACHED':
      return `${name}: goal reached`;
    case 'MILESTONE_REACHED':
      return `${name}: milestone ${m.count ?? ''} reached, ${value}`;
    case 'NEW_LOW':
      return `${name}: a new low, ${value}`;
    case 'NEW_HIGH':
      return `${name}: a new high, ${value}`;
    case 'BEST_WEEK':
      return `${name}: your best week since you started, ${value}`;
    default:
      return m.cadence === 'WEEKLY'
        ? `${name}: ${m.count ?? 0} weeks in a row`
        : `${name}: ${m.count ?? 0} days in a row`;
  }
}

/** The Next week line. */
export function nextText(next: RecapNext | undefined): string {
  if (!next) return 'Keep it going';
  const name = next.name ?? '';
  const unit = next.unit ?? '';
  const a = join(amount(next.amount, unit), unit);
  const due = dueDate(next.due);
  switch (next.kind) {
    case 'WEEK_TARGET':
      return next.comparator === 'AT_MOST'
        ? `Staying under ${a} keeps ${name} on pace`
        : `${a} keeps ${name} on pace`;
    case 'MONTH_LEFT':
      return next.comparator === 'AT_MOST'
        ? `${a} left this month for ${name}`
        : `${a} more this month keeps ${name} on pace`;
    case 'EACH_DAY':
      return `${name}: ${targetText(next.comparator, next.amount, null, unit)} on most days`;
    case 'TICKS':
      return next.amount == null
        ? `Ticking ${name} on most days keeps it on pace`
        : `Ticking ${name} on ${whole(next.amount)} days keeps it on pace`;
    case 'BACK_TO_LINE':
      return `${a} brings ${name} back to the line for ${due}`;
    case 'KEEP_MOVING':
      return `Keep ${name} moving toward its target`;
    case 'NEXT_MILESTONE':
      return `Next for ${name}: ${a} by ${due}`;
    case 'SET_GOALS':
      return 'Set a goal or two, and next week’s story shows how they go';
    case 'NOTHING_JUDGED':
      return 'Your goals had nothing to go on this week. Next week’s data brings them back in.';
    default:
      return 'Keep it going';
  }
}

/** A figure against the person's own usual, said neutrally (FR-TRD-13). */
export function againstUsual(
  against: string | undefined,
  diff: number | null | undefined,
  unit?: string,
): string {
  const a = amount(diff == null ? null : Math.abs(diff), unit);
  switch (against) {
    case 'ABOVE':
      return `about ${a} more than usual`;
    case 'BELOW':
      return `about ${a} less than usual`;
    case 'WITHIN':
      return 'within your usual';
    default:
      return 'not enough data yet for your usual';
  }
}
