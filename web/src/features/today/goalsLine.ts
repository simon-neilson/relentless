// Today's line (FR-GOAL-13): how the day stands, in a sentence or two. The server works it out
// from goal progress, with no AI; this words it, as the phone does (app_en.arb, todayLine*).

import type { TodayLine, TodayLineItem } from '../../api/types';
import { oneDp, whole } from '../../lib/format';

/** Units counted in whole numbers; the rest show one decimal place, as on the phone. */
const WHOLE_UNITS = new Set(['sessions', 'times', 'days', 'g', 'kcal', 'steps', 'workouts', 'min']);

const STATUS: Record<string, string> = {
  DONE: 'Done',
  ON_TRACK: 'On track',
  BEHIND: 'Behind',
  OFF_TRACK: 'Off track',
  TO_GO: 'To go',
  TOO_EARLY: 'Too early',
  NO_DATA: 'No data',
  PAUSED: 'Paused',
};

const dueFormat = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'long' });

/** Counted units said in the singular for one: "1 session". */
const SINGULAR: Record<string, string> = {
  sessions: 'session',
  times: 'time',
  days: 'day',
  steps: 'step',
  workouts: 'workout',
};

function amountOf(item: TodayLineItem): string {
  const plural = item.unit ?? '';
  const amount = WHOLE_UNITS.has(plural) ? whole(item.amount) : oneDp(item.amount);
  const one = item.amount != null && Math.round(item.amount) === 1;
  const unit = one ? (SINGULAR[plural] ?? plural) : plural;
  return unit ? `${amount} ${unit}` : amount;
}

function dueOf(item: TodayLineItem): string {
  return item.due ? dueFormat.format(new Date(`${item.due}T00:00:00`)) : '';
}

/** One goal in the line, with what would put it right today. */
export function goalsLineItemText(item: TodayLineItem): string {
  const name = item.name ?? '';
  const amount = amountOf(item);
  switch (item.fix) {
    case 'SHORT_TODAY':
      return `${name}: ${amount} to go today.`;
    case 'OVER_TODAY':
      return `${name}: ${amount} over today.`;
    case 'SHORT_THIS_WEEK':
      return `${name}: ${amount} to go this week.`;
    case 'OVER_THIS_WEEK':
      return `${name}: ${amount} over this week.`;
    case 'SHORT_THIS_MONTH':
      return `${name}: ${amount} to go this month.`;
    case 'OVER_THIS_MONTH':
      return `${name}: ${amount} over this month.`;
    case 'UNDER_A_DAY_THIS_WEEK':
      return `${name}: ${amount} a day under this week.`;
    case 'OVER_A_DAY_THIS_WEEK':
      return `${name}: ${amount} a day over this week.`;
    case 'ABOVE_LINE':
      return `${name}: ${amount} above the line to ${dueOf(item)}.`;
    case 'BELOW_LINE':
      return `${name}: ${amount} below the line to ${dueOf(item)}.`;
    case 'ABOVE_TARGET':
      return `${name}: ${amount} above your target now.`;
    case 'BELOW_TARGET':
      return `${name}: ${amount} below your target now.`;
    case 'TICK_TODAY':
      return `${name}: not ticked yet today.`;
    case 'NO_DATA':
      return `${name}: no data yet.`;
    case 'TOO_EARLY':
      return `${name}: too soon to tell.`;
    default:
      return `${name}: ${STATUS[item.status ?? ''] ?? ''}.`;
  }
}

/**
 * The whole line, or null when there's nothing to add, such as with no goals, where the card
 * already offers to set them.
 */
export function goalsLineText(line: TodayLine | null | undefined): string | null {
  if (!line) return null;
  const missing = line.missing ? goalsLineItemText(line.missing) : null;
  const total = line.total ?? 0;
  const good = line.onTrack ?? 0;
  switch (line.kind) {
    case 'ATTENTION':
      return (line.items ?? []).map(goalsLineItemText).join(' ');
    case 'ON_TRACK': {
      const said =
        good === total
          ? total === 1
            ? 'Your goal is on track.'
            : `All ${total} goals on track.`
          : `${good} of ${total} goals on track.`;
      return missing ? `${said} ${missing}` : said;
    }
    case 'WAITING':
      return missing;
    default:
      return null;
  }
}

/** A piece of the styled line: words, a figure in bold, or the goal to watch. */
export interface LinePart {
  text: string;
  kind: 'words' | 'figure' | 'watch';
}

function itemParts(item: TodayLineItem, watch: boolean): LinePart[] {
  const text = goalsLineItemText(item);
  const parts: LinePart[] = [];
  const name = item.name ?? '';
  let rest = text;
  if (watch && name && rest.startsWith(name)) {
    parts.push({ text: name, kind: 'watch' });
    rest = rest.slice(name.length);
  }
  const amount = item.amount == null ? '' : amountOf(item);
  const at = amount ? rest.indexOf(amount) : -1;
  if (at < 0) {
    parts.push({ text: rest, kind: 'words' });
  } else {
    parts.push(
      { text: rest.slice(0, at), kind: 'words' },
      { text: amount, kind: 'figure' },
      { text: rest.slice(at + amount.length), kind: 'words' },
    );
  }
  return parts.filter((p) => p.text);
}

/**
 * Today's line in pieces for the goal hero (DESIGN.md §6 `GoalHero`): the same words as
 * `goalsLineText`, with each goal's figure marked to show in bold and the goal to watch, the first
 * one behind or off track, marked to show in its status colour. Null when there's nothing to say.
 */
export function goalsLineParts(line: TodayLine | null | undefined): LinePart[] | null {
  if (!line) return null;
  const total = line.total ?? 0;
  const good = line.onTrack ?? 0;
  const pieces: (string | TodayLineItem)[] = [];
  switch (line.kind) {
    case 'ATTENTION':
      pieces.push(...(line.items ?? []));
      break;
    case 'ON_TRACK':
      pieces.push(
        good === total
          ? total === 1
            ? 'Your goal is on track.'
            : `All ${total} goals on track.`
          : `${good} of ${total} goals on track.`,
      );
      if (line.missing) pieces.push(line.missing);
      break;
    case 'WAITING':
      if (line.missing) pieces.push(line.missing);
      break;
    default:
      break;
  }
  if (pieces.length === 0) return null;
  const watch = pieces.find(
    (p): p is TodayLineItem => typeof p !== 'string' && (p.status === 'BEHIND' || p.status === 'OFF_TRACK'),
  );
  const parts: LinePart[] = [];
  pieces.forEach((p, i) => {
    if (i > 0) parts.push({ text: ' ', kind: 'words' });
    if (typeof p === 'string') parts.push({ text: p, kind: 'words' });
    else parts.push(...itemParts(p, p === watch));
  });
  return parts;
}
