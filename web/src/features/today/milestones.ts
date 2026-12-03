import type { GoalProgress } from '../../api/types';
import { oneDp } from '../../lib/format';

type Milestone = NonNullable<NonNullable<GoalProgress['milestones']>['items']>[number];

/** The next milestone a goal is judged by, if one is still to reach (FR-GOAL-19). */
export function nextMilestone(goal: GoalProgress): Milestone | undefined {
  const m = goal.milestones;
  if (!m || m.next == null) return undefined;
  return m.items?.find((item) => item.number === m.next);
}

const DAY = new Intl.DateTimeFormat('en-AU', { day: 'numeric', month: 'short', timeZone: 'UTC' });

function day(text: string | undefined): string {
  return text ? DAY.format(new Date(`${text}T00:00:00Z`)) : '';
}

/**
 * A goal row's words with milestones (FR-GOAL-20): "Milestone 2 of 6 · 101.9 → 101.5 kg by 1 Mar".
 * Null for a goal without milestones.
 */
export function milestoneText(goal: GoalProgress): string | null {
  const m = goal.milestones;
  if (!m) return null;
  const next = nextMilestone(goal);
  if (!next) return 'Every milestone reached';
  const unit = goal.unit ?? '';
  const lead = `Milestone ${next.number} of ${m.count}`;
  const target = `${oneDp(next.value ?? 0)} ${unit}`.trim();
  const figure =
    goal.value == null
      ? `next ${target} by ${day(next.due)}`
      : `${oneDp(goal.value)} → ${target} by ${day(next.due)}`;
  return `${lead} · ${figure}`;
}

/** How many days a milestone reached stays marked on its row (FR-GOAL-20). */
export const MOMENT_DAYS = 3;

/**
 * The line above a goal's name when a milestone was reached on `date` or the days just before it
 * (FR-GOAL-20, FR-TRD-15): "Milestone 1 reached · 26 days early". Null otherwise.
 */
export function milestoneReachedText(goal: GoalProgress, date: string): string | null {
  const shown = Date.parse(`${date}T00:00:00Z`);
  const recent = (goal.milestones?.items ?? []).filter((m) => {
    if (m.state !== 'REACHED' || m.last || !m.reachedOn) return false;
    const days = (shown - Date.parse(`${m.reachedOn}T00:00:00Z`)) / 86_400_000;
    return days >= 0 && days < MOMENT_DAYS;
  });
  const m = recent.at(-1);
  if (!m) return null;
  const early = m.daysEarly ?? 0;
  const when =
    early < 0
      ? `${-early} ${-early === 1 ? 'day' : 'days'} after its date`
      : early === 0
        ? 'on the day'
        : `${early} ${early === 1 ? 'day' : 'days'} early`;
  return `Milestone ${m.number} reached · ${when}`;
}
